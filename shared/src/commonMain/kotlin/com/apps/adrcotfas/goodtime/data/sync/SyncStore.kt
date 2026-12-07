/**
 *     Goodtime Productivity
 *     Copyright (C) Adrian Cotfas
 *
 *     This program is free software: you can redistribute it and/or modify
 *     it under the terms of the GNU General Public License as published by
 *     the Free Software Foundation, either version 3 of the License, or
 *     (at your option) any later version.
 *
 *     This program is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *     GNU General Public License for more details.
 *
 *     You should have received a copy of the GNU General Public License
 *     along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package com.apps.adrcotfas.goodtime.data.sync

import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import com.apps.adrcotfas.goodtime.data.local.DatabaseHolder
import com.apps.adrcotfas.goodtime.data.local.ProductivityDatabase
import com.apps.adrcotfas.goodtime.data.model.Label

/**
 * Room-backed data exchange for already authenticated peers. Feed positions are per
 * database stream; entity revisions and references are independent of feed positions.
 */
class SyncStore internal constructor(private val database: () -> ProductivityDatabase) {
    constructor(holder: DatabaseHolder) : this({ holder.current })

    suspend fun streamId(): String = inWrite { it.state().streamId }

    suspend fun receivedThrough(peerStream: String): Long = inWrite { dao ->
        requireStream(peerStream, dao.state().streamId)
        dao.cursor(peerStream)?.received ?: 0
    }

    suspend fun changesFor(peerStream: String, limit: Int = PAGE_SIZE): SyncBatch = inWrite { dao ->
        val stream = dao.state().streamId
        requireStream(peerStream, stream)
        require(limit in 1..PAGE_SIZE)
        dao.projectChanges(dao.capturePending())
        val after = dao.cursor(peerStream)?.acknowledged ?: 0
        SyncBatch(stream, after, dao.entriesAfter(after, limit).map(SyncEntry::change))
    }

    // Record the peer's acknowledgement only after the receiver has committed the page.
    suspend fun acknowledge(peerStream: String, localStream: String, through: Long) = inWrite { dao ->
        val stream = dao.state().streamId
        requireStream(peerStream, stream)
        require(localStream == stream && through in 0..dao.lastSequence())
        val cursor = dao.cursor(peerStream) ?: SyncPeerCursor(peerStream)
        if (through > cursor.acknowledged) dao.saveCursor(cursor.copy(acknowledged = through))
    }

    suspend fun merge(batch: SyncBatch): SyncMergeResult = inWrite { dao ->
        requireStream(batch.streamId, dao.state().streamId)
        batch.validate()
        val cursor = dao.cursor(batch.streamId) ?: SyncPeerCursor(batch.streamId)
        require(batch.after <= cursor.received) { "The batch skips changes that have not been received" }

        val changed = dao.capturePending()
        var clock = dao.state().clock
        var applied = 0
        for (change in batch.changes) {
            if (change.sequence <= cursor.received) continue
            clock = maxOf(clock, change.revision)
            val previous = dao.entry(change.kind, change.syncId)
            if (change.supersedes(previous)) {
                dao.publish(change.entry())
                changed += change.kind to change.syncId
                applied += 1
            }
        }
        dao.saveState(dao.state().copy(clock = clock))
        dao.projectChanges(changed)
        val through = maxOf(cursor.received, batch.changes.lastOrNull()?.sequence ?: batch.after)
        if (through > cursor.received) dao.saveCursor(cursor.copy(received = through))
        SyncMergeResult(through, applied)
    }

    private suspend fun <R> inWrite(block: suspend (SyncDao) -> R): R {
        val db = database()
        val result = db.useWriterConnection { connection ->
            connection.immediateTransaction { block(db.syncDao()) }
        }
        db.invalidationTracker.refreshAsync()
        return result
    }

    private companion object {
        const val PAGE_SIZE = 256
        val RANDOM_ID = Regex("[0-9a-f]{32}")

        fun requireStream(peer: String, local: String) {
            require(peer != local && RANDOM_ID.matches(peer)) { "Invalid peer stream ID" }
        }

        fun SyncBatch.validate() {
            require(after >= 0 && changes.size <= PAGE_SIZE)
            var sequence = after
            for (change in changes) {
                require(change.sequence > sequence)
                sequence = change.sequence
                require(change.revision in 1 until Long.MAX_VALUE && RANDOM_ID.matches(change.author))
                require(validId(change.kind, change.syncId))
                when (val payload = change.payload) {
                    is SyncPayload.Profile -> require(change.kind == SyncKind.PROFILE)
                    is SyncPayload.Label -> {
                        require(change.kind == SyncKind.LABEL)
                        val isDefault = change.syncId == SyncSchema.DEFAULT_LABEL_ID
                        require((payload.name == Label.DEFAULT_LABEL_NAME) == isDefault)
                        require(!isDefault || !payload.isArchived)
                        require(payload.profileId == null || validId(SyncKind.PROFILE, payload.profileId))
                    }
                    is SyncPayload.Session -> {
                        require(change.kind == SyncKind.SESSION && validId(SyncKind.LABEL, payload.labelId))
                    }
                    null -> require(change.syncId != SyncSchema.DEFAULT_LABEL_ID)
                }
            }
        }

        fun validId(kind: SyncKind, id: String): Boolean = RANDOM_ID.matches(id) || when (kind) {
            SyncKind.LABEL -> id == SyncSchema.DEFAULT_LABEL_ID
            SyncKind.PROFILE -> id in SyncSchema.presetIds.values
            SyncKind.SESSION -> false
        }
    }
}

private fun SyncChange.supersedes(previous: SyncEntry?): Boolean = when {
    previous == null -> true
    previous.payload == null && payload != null -> false
    previous.payload != null && payload == null -> true
    revision != previous.revision -> revision > previous.revision
    else -> author > previous.author
}

private suspend fun SyncDao.capturePending(): MutableSet<Pair<SyncKind, String>> {
    ensureDefaultLabel()
    val state = state()
    var clock = state.clock
    val changed = mutableSetOf<Pair<SyncKind, String>>()
    do {
        val pending = pending(256)
        for (dirty in pending) {
            val previous = entry(dirty.kind, dirty.syncId)?.decodedPayload()
            val payload = capture(dirty, previous)
            if (payload != previous) {
                check(clock < Long.MAX_VALUE - 1) { "Sync revision counter exhausted" }
                val change = SyncChange(0, dirty.kind, dirty.syncId, ++clock, state.streamId, payload)
                publish(change.entry())
                changed += dirty.kind to dirty.syncId
            }
            clearPending(dirty.kind, dirty.syncId)
        }
    } while (pending.isNotEmpty())
    if (clock != state.clock) saveState(state.copy(clock = clock))
    return changed
}

private suspend fun SyncDao.projectChanges(changed: Set<Pair<SyncKind, String>>) {
    if (changed.isEmpty()) return
    val state = state()
    saveState(state.copy(applying = true))
    project(changed)
    saveState(state)
}

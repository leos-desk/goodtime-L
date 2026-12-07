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

import androidx.room.useWriterConnection
import com.apps.adrcotfas.goodtime.data.local.LocalSession
import com.apps.adrcotfas.goodtime.data.local.ProductivityDatabase
import com.apps.adrcotfas.goodtime.data.local.RoomDatabaseTest
import com.apps.adrcotfas.goodtime.data.local.getDatabaseDriver
import com.apps.adrcotfas.goodtime.data.local.getRoomDatabase
import com.apps.adrcotfas.goodtime.data.local.useRoom
import com.apps.adrcotfas.goodtime.data.model.Label
import com.apps.adrcotfas.goodtime.data.model.TimerProfile
import com.apps.adrcotfas.goodtime.data.model.toLocal
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SyncStoreTest : RoomDatabaseTest() {
    private fun database() = getRoomDatabase(getInMemoryDatabaseBuilder(), getDatabaseDriver())

    @Test
    fun sameLocalKeysAndNamesKeepDistinctIdentitiesAndRelationships() = runTest {
        database().useRoom { left ->
            database().useRoom { right ->
                val leftSync = SyncStore { left }
                val rightSync = SyncStore { right }
                val leftId = left.seed(42, "left", 37, archived = true)
                val rightId = right.seed(42, "right", 52, archived = false)
                assertNotEquals(leftId, rightId)
                exchange(leftSync, rightSync, pageSize = 1)
                exchange(rightSync, leftSync, pageSize = 1)
                exchange(leftSync, rightSync, pageSize = 1)
                val local = left.sessionsDao().selectAll().first().associateBy { it.notes }
                val remote = right.sessionsDao().selectAll().first().associateBy { it.notes }
                assertEquals(42L, local.getValue("left").id)
                assertEquals(42L, remote.getValue("right").id)
                assertEquals(local.mapValues { it.value.copy(id = 0) }, remote.mapValues { it.value.copy(id = 0) })
                assertEquals(leftId, remote.getValue("left").syncId)
                assertTrue(remote.getValue("left").isArchived)
                assertEquals(PAUSES, remote.getValue("left").timingJson)
                assertEquals(2, right.timerProfileDao().selectAll().first().count { it.name.startsWith("Custom") })
                val label = right.syncDao().labelByName(remote.getValue("left").labelName)!!
                assertEquals(37, right.syncDao().profileByName(label.timerProfileName!!)!!.workDuration)
            }
        }
    }

    @Test
    fun equalSessionFieldsDoNotOverrideDistinctGlobalIds() = runTest {
        database().useRoom { left ->
            database().useRoom { right ->
                val leftSync = SyncStore { left }
                val rightSync = SyncStore { right }
                val identical = LocalSession(42, 123_456_789L, 25, 4, Label.DEFAULT_LABEL_NAME, "same", true, false)
                leftSync.changesFor(rightSync.streamId())
                rightSync.changesFor(leftSync.streamId())
                left.sessionsDao().insert(identical)
                right.sessionsDao().insert(identical)
                val first = left.sessionsDao().selectAll().first().single().syncId!!
                val second = right.sessionsDao().selectAll().first().single().syncId!!
                assertNotEquals(first, second)
                exchange(leftSync, rightSync)
                exchange(rightSync, leftSync)
                assertEquals(setOf(first, second), left.sessionsDao().selectAll().first().map { it.syncId }.toSet())

                left.sessionsDao().delete(listOf(42))
                exchange(leftSync, rightSync)
                exchange(rightSync, leftSync)
                assertEquals(second, left.sessionsDao().selectAll().first().single().syncId)
                assertEquals(second, right.sessionsDao().selectAll().first().single().syncId)
            }
        }
    }

    @Test
    fun cascadesPreserveIdentityAndDeletingAParentKeepsHistory() = runTest {
        database().useRoom { left ->
            database().useRoom { right ->
                val leftSync = SyncStore { left }
                val rightSync = SyncStore { right }
                val sessionId = left.seed(42, "left", 34, archived = false)
                exchange(leftSync, rightSync)
                exchange(rightSync, leftSync)
                val labelId = left.syncDao().labelByName("Work")!!.syncId!!
                val profileId = left.syncDao().profileByName("Custom")!!.syncId!!
                val originalRemoteId = right.syncDao().session(sessionId)!!.id

                left.syncDao().renameProfile(profileId, "Flow")
                left.syncDao().renameLabel(labelId, "Research")
                left.labelsDao().updateIsArchived(true, "Research")
                val rename = leftSync.changesFor(rightSync.streamId())
                assertEquals(setOf(SyncKind.LABEL, SyncKind.PROFILE), rename.changes.map { it.kind }.toSet())
                exchange(leftSync, rightSync)
                val updated = right.syncDao().session(sessionId)!!
                assertEquals(originalRemoteId, updated.id)
                assertEquals("Research", updated.labelName)
                assertTrue(updated.isArchived)
                assertEquals("Flow", right.syncDao().label(labelId)?.timerProfileName)
                assertEquals("Flow", right.syncDao().profile(profileId)?.name)

                left.timerProfileDao().deleteByName("Flow")
                exchange(leftSync, rightSync)
                assertNull(right.syncDao().label(labelId)?.timerProfileName)
                left.labelsDao().deleteByName("Research")
                right.sessionsDao().insert(updated.copy(notes = "edited concurrently", syncId = null))
                exchange(leftSync, rightSync)
                exchange(rightSync, leftSync)
                val afterDelete = right.syncDao().session(sessionId)!!
                assertNull(right.syncDao().label(labelId))
                assertNull(right.syncDao().profile(profileId))
                assertEquals("edited concurrently", afterDelete.notes)
                assertEquals(Label.DEFAULT_LABEL_NAME, afterDelete.labelName)
                assertEquals(originalRemoteId, afterDelete.id)
                assertEquals(afterDelete.copy(id = 42), left.syncDao().session(sessionId))
            }
        }
    }

    @Test
    fun replayAndSimultaneousEditConvergeAndDeleteCannotResurrect() = runTest {
        database().useRoom { left ->
            database().useRoom { right ->
                val leftSync = SyncStore { left }
                val rightSync = SyncStore { right }
                val id = left.seed(42, "original", 41, archived = false)
                exchange(leftSync, rightSync)
                exchange(rightSync, leftSync)
                val leftRow = left.syncDao().session(id)!!
                val rightRow = right.syncDao().session(id)!!
                left.sessionsDao().insert(leftRow.copy(notes = "left edit", syncId = null))
                right.sessionsDao().insert(rightRow.copy(notes = "right edit", syncId = null))
                val leftPage = leftSync.changesFor(rightSync.streamId())
                val rightPage = rightSync.changesFor(leftSync.streamId())
                rightSync.merge(leftPage)
                leftSync.merge(rightPage)
                assertEquals(0, rightSync.merge(leftPage).applied)
                assertEquals(left.syncDao().session(id)?.notes, right.syncDao().session(id)?.notes)

                right.sessionsDao().insert(rightRow.copy(notes = "stale", syncId = null))
                val stale = rightSync.changesFor(leftSync.streamId())
                left.sessionsDao().delete(listOf(leftRow.id))
                exchange(leftSync, rightSync)
                leftSync.merge(stale)
                exchange(rightSync, leftSync)
                assertNull(right.syncDao().session(id))
                assertNull(left.syncDao().session(id))
                assertNull(left.syncDao().entry(SyncKind.SESSION, id)?.payload)
                assertNotNull(right.syncDao().entry(SyncKind.SESSION, id))
            }
        }
    }

    @Test
    fun outOfOrderDependencyBindsLaterAndMergeFailureRollsBackPageAndCursor() = runTest {
        database().useRoom { db ->
            val sync = SyncStore { db }
            val peer = "a".repeat(32)
            val label = "b".repeat(32)
            val first = "c".repeat(32)
            val second = "d".repeat(32)
            val session = SyncPayload.Session(123, 360, 80, label, "ok", false, PAUSES)
            val page = SyncBatch(
                peer, 0, listOf(
                    SyncChange(1, SyncKind.SESSION, first, 1, peer, session),
                    SyncChange(2, SyncKind.SESSION, second, 2, peer, session.copy(notes = "fail this write")),
                ),
            )
            db.useWriterConnection {
                it.usePrepared(
                    """
                    CREATE TRIGGER test_reject_session BEFORE INSERT ON localSession
                    WHEN NEW.notes = 'fail this write' BEGIN SELECT RAISE(ABORT, 'test rollback'); END
                    """.trimIndent(),
                ) { statement -> statement.step() }
            }
            assertFails { sync.merge(page) }
            assertEquals(0L, sync.receivedThrough(peer))
            assertNull(db.syncDao().entry(SyncKind.SESSION, first))
            assertNull(db.syncDao().session(first))

            db.useWriterConnection { it.usePrepared("DROP TRIGGER test_reject_session") { s -> s.step() } }
            assertFailsWith<IllegalArgumentException> { sync.merge(page.copy(after = 1, changes = page.changes.drop(1))) }
            assertEquals(SyncMergeResult(2, 2), sync.merge(page))
            assertEquals(Label.DEFAULT_LABEL_NAME, db.syncDao().session(first)?.labelName)
            val rules = SyncTimerRules(true, 25, true, 5, false, 15, 4, 3)
            val labelChange = SyncChange(3, SyncKind.LABEL, label, 3, peer, SyncPayload.Label("Late", 3, 14, true, null, rules, true))
            assertEquals(SyncMergeResult(3, 1), sync.merge(SyncBatch(peer, 2, listOf(labelChange))))
            assertEquals("Late", db.syncDao().session(first)?.labelName)
            assertTrue(db.syncDao().session(second)!!.isArchived)
            assertEquals(SyncMergeResult(3, 0), sync.merge(page))
        }
    }

    private suspend fun ProductivityDatabase.seed(id: Long, notes: String, duration: Int, archived: Boolean): String {
        timerProfileDao().insert(TimerProfile(name = "Custom", workDuration = duration).toLocal())
        labelsDao().insert(Label.defaultLabel().copy(timerProfile = TimerProfile(name = null)).toLocal())
        labelsDao().insert(
            Label(
                "Work", orderIndex = 19, useDefaultTimeProfile = false,
                timerProfile = TimerProfile(name = "Custom"), isArchived = archived,
            ).toLocal(),
        )
        sessionsDao().insert(LocalSession(id, 1_700_000_000_000L, 360, 80, "Work", notes, false, archived, PAUSES))
        return requireNotNull(sessionsDao().selectById(id).first().syncId)
    }

    private suspend fun exchange(source: SyncStore, target: SyncStore, pageSize: Int = 256) {
        val targetId = target.streamId()
        do {
            val page = source.changesFor(targetId, pageSize)
            if (page.changes.isEmpty()) return
            val merged = target.merge(page)
            source.acknowledge(targetId, page.streamId, merged.receivedThrough)
        } while (true)
    }

    private companion object {
        const val PAUSES = """{"segments":[{"startOffsetMs":5000,"endOffsetMs":10000}]}"""
    }
}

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
package com.apps.adrcotfas.goodtime.sync

import com.apps.adrcotfas.goodtime.data.sync.SyncBatch
import com.apps.adrcotfas.goodtime.data.sync.SyncStore
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.ProtocolException
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import javax.net.ssl.SSLSocket
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal enum class LanCommand { Pair, Ping, Sync, Remove }

@OptIn(ExperimentalSerializationApi::class)
@Serializable
internal sealed interface LanFrame {
    @Serializable @SerialName("request")
    data class Request(val command: LanCommand, val device: LanDevice, val port: Int, @EncodeDefault val version: Int = 1) : LanFrame
    @Serializable @SerialName("ready")
    data class Ready(val device: LanDevice, val port: Int, @EncodeDefault val version: Int = 1) : LanFrame
    @Serializable @SerialName("rejected")
    data class Rejected(val issue: LanIssue) : LanFrame
    @Serializable @SerialName("commit")
    data class Commit(val hash: String) : LanFrame
    @Serializable @SerialName("nonce")
    data class Nonce(val bytes: String) : LanFrame
    @Serializable @SerialName("approval")
    data class Approval(val accepted: Boolean) : LanFrame
    @Serializable @SerialName("stream")
    data class Stream(val id: String) : LanFrame
    @Serializable @SerialName("page")
    data class Page(val batch: SyncBatch) : LanFrame
    @Serializable @SerialName("ack")
    data class Ack(val sequence: Long) : LanFrame
    @Serializable @SerialName("done")
    data object Done : LanFrame
}

internal class RemoteIssue(val issue: LanIssue) : ProtocolException(issue.name)

internal class LanWire(socket: SSLSocket) {
    private val input = DataInputStream(BufferedInputStream(socket.inputStream))
    private val output = DataOutputStream(BufferedOutputStream(socket.outputStream))

    fun send(frame: LanFrame) = send(encode(frame))

    fun next(): LanFrame {
        val length = input.readInt()
        if (length !in 1..MAX_FRAME) throw ProtocolException("Invalid sync frame length")
        val bytes = ByteArray(length)
        input.readFully(bytes)
        return Json.decodeFromString<LanFrame>(bytes.decodeToString()).also {
            if (it is LanFrame.Rejected) throw RemoteIssue(it.issue)
        }
    }

    inline fun <reified T : LanFrame> receive(): T =
        next() as? T ?: throw ProtocolException("Expected ${T::class.simpleName}")

    private fun send(bytes: ByteArray) {
        if (bytes.size > MAX_FRAME) throw ProtocolException("Sync frame is too large")
        output.writeInt(bytes.size)
        output.write(bytes)
        output.flush()
    }

    fun sendPage(batch: SyncBatch): Long {
        var entries = batch.changes
        while (entries.isNotEmpty()) {
            val bytes = encode(LanFrame.Page(batch.copy(changes = entries)))
            if (bytes.size <= MAX_FRAME) {
                send(bytes)
                return entries.last().sequence
            }
            entries = entries.take(entries.size / 2)
        }
        throw ProtocolException("A history item exceeds the LAN frame limit")
    }

    private fun encode(frame: LanFrame): ByteArray = Json.encodeToString<LanFrame>(frame).encodeToByteArray()

    private companion object {
        const val MAX_FRAME = 8 * 1024 * 1024
    }
}

// Both public-key hashes and roles are part of the committed transcript. Each nonce
// stays hidden until both commitments arrive, including against an active relay.
internal class LanPairingCode(private val initiator: String, private val responder: String) {
    private val keys = initiator.hexBytes() + responder.hexBytes()

    fun commit(isInitiator: Boolean, nonce: ByteArray): ByteArray =
        sha256("Goodtime-L pair commit v1".encodeToByteArray(), keys, byteArrayOf(if (isInitiator) 1 else 2), nonce)

    fun code(first: ByteArray, second: ByteArray): String {
        val hash = sha256("Goodtime-L pair code v1".encodeToByteArray(), keys, first, second)
        return ((ByteBuffer.wrap(hash).int.toLong() and 0xffffffffL) % 1_000_000L).toString().padStart(6, '0')
    }
}

internal fun LanWire.pairingCode(initiator: Boolean, localId: String, remoteId: String): String {
    require(localId != remoteId)
    val transcript = if (initiator) LanPairingCode(localId, remoteId) else LanPairingCode(remoteId, localId)
    val localNonce = ByteArray(32).also(SecureRandom()::nextBytes)
    send(LanFrame.Commit(transcript.commit(initiator, localNonce).hex()))
    val commitment = receive<LanFrame.Commit>().hash.hexBytes()
    send(LanFrame.Nonce(localNonce.hex()))
    val remoteNonce = receive<LanFrame.Nonce>().bytes.hexBytes()
    if (!MessageDigest.isEqual(commitment, transcript.commit(!initiator, remoteNonce))) {
        throw RemoteIssue(LanIssue.Rejected)
    }
    return if (initiator) transcript.code(localNonce, remoteNonce) else transcript.code(remoteNonce, localNonce)
}

internal data class LanTransfer(val sent: Int, val received: Int)

internal suspend fun LanWire.exchange(store: SyncStore, initiator: Boolean): LanTransfer {
    val ours = store.streamId()
    send(LanFrame.Stream(ours))
    val theirs = receive<LanFrame.Stream>().id
    store.receivedThrough(theirs)
    return if (initiator) {
        LanTransfer(sendChanges(store, ours, theirs), receiveChanges(store, theirs))
    } else {
        val received = receiveChanges(store, theirs)
        LanTransfer(sendChanges(store, ours, theirs), received)
    }
}

private suspend fun LanWire.sendChanges(store: SyncStore, ours: String, theirs: String): Int {
    var sent = 0
    repeat(512) {
        val page = store.changesFor(theirs, limit = 48)
        if (page.streamId != ours) throw ProtocolException("The local database was restored during sync")
        if (page.changes.isEmpty()) {
            send(LanFrame.Done)
            return sent
        }
        val through = sendPage(page)
        if (receive<LanFrame.Ack>().sequence < through) throw ProtocolException("Incomplete sync acknowledgement")
        store.acknowledge(theirs, ours, through)
        sent += page.changes.indexOfFirst { it.sequence == through } + 1
    }
    send(LanFrame.Done)
    return sent
}

private suspend fun LanWire.receiveChanges(store: SyncStore, theirs: String): Int {
    var received = 0
    repeat(513) {
        when (val frame = next()) {
            LanFrame.Done -> return received
            is LanFrame.Page -> {
                if (frame.batch.streamId != theirs || frame.batch.changes.isEmpty()) {
                    throw ProtocolException("Unexpected sync stream")
                }
                val result = store.merge(frame.batch)
                send(LanFrame.Ack(result.receivedThrough))
                received += result.applied
            }
            else -> throw ProtocolException("Expected a sync page")
        }
    }
    throw ProtocolException("Too many sync pages")
}

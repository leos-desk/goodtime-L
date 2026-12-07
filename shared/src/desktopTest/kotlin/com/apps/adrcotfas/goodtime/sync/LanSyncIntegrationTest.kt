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

import com.apps.adrcotfas.goodtime.data.local.DatabaseHolder
import com.apps.adrcotfas.goodtime.data.local.LocalSession
import com.apps.adrcotfas.goodtime.data.local.desktopDatabaseBuilder
import com.apps.adrcotfas.goodtime.data.model.Label
import com.apps.adrcotfas.goodtime.data.model.TimerProfile
import com.apps.adrcotfas.goodtime.data.model.toLocal
import com.apps.adrcotfas.goodtime.data.sync.SyncStore
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout

class LanSyncIntegrationTest {
    @Test
    fun pairingSyncDisconnectConflictRestoreAndUnpairUseAuthenticatedSockets() = runBlocking {
        fixture { left, right ->
            left.seed("Windows offline")
            right.seed("Android offline")
            left.start()
            right.start()

            val pair = left.engine.pair(right.endpoint)
            val leftCode = await { left.state().prompt }
            val rightCode = await { right.state().prompt }
            assertEquals(leftCode.code, rightCode.code)
            assertEquals(6, leftCode.code.length)
            left.engine.confirmPair(leftCode.token, true)
            await { left.state().prompt?.takeIf { it.confirmed } }
            assertTrue(left.state().paired.isEmpty())
            assertTrue(right.state().paired.isEmpty())
            right.engine.confirmPair(rightCode.token, true)
            pair.join()
            await { right.state().paired.singleOrNull() }
            assertEquals(LanConnection.Connected, left.state().connection)
            assertEquals(LanConnection.Connected, right.state().connection)

            left.engine.syncNow()
            await { left.state().paired.firstOrNull()?.lastSync }
            val leftRows = left.sessions()
            val rightRows = right.sessions()
            assertEquals(setOf("Windows offline", "Android offline"), leftRows.map { it.notes }.toSet())
            assertEquals(leftRows.map { it.syncId }.toSet(), rightRows.map { it.syncId }.toSet())
            val id = assertNotNull(leftRows.find { it.notes == "Windows offline" }?.syncId)
            assertEquals("pause payload", rightRows.single { it.syncId == id }.timingJson)

            val completed = leftRows.single { it.syncId == id }
            val extendedEnd = completed.timestamp + 180_000
            val dao = left.holder.current.sessionsDao()
            dao.extendFinishedSession(completed.id, completed.timestamp, extendedEnd, 3)
            // Repeating the same completion action must neither add duration twice nor create another row.
            dao.extendFinishedSession(completed.id, completed.timestamp, extendedEnd, 3)
            left.engine.syncNow()
            val extended = await { right.sessions().singleOrNull { it.syncId == id && it.timestamp == extendedEnd } }
            assertEquals(completed.duration + 3, extended.duration)
            assertEquals(completed.notes, extended.notes)
            assertEquals(completed.timingJson, extended.timingJson)
            assertEquals(completed.interruptions, extended.interruptions)
            assertEquals(leftRows.size, right.sessions().size)

            val peer = left.state().paired.single().id
            left.engine.disconnect(peer).join()
            assertEquals(LanConnection.Disconnected, left.state().connection)
            left.edit(id, "Windows conflict")
            right.edit(id, "Android conflict")
            right.engine.syncNow()
            await { right.state().connection.takeIf { it == LanConnection.Disconnected } }
            assertEquals("Windows conflict", left.sessions().single { it.syncId == id }.notes)

            left.engine.reconnect(peer).join()
            await { left.state().connection.takeIf { it == LanConnection.Connected } }
            left.engine.syncNow()
            await {
                val a = left.sessions().single { it.syncId == id }.notes
                val b = right.sessions().single { it.syncId == id }.notes
                a.takeIf { a == b }
            }

            val oldStream = left.store.streamId()
            left.restoreSnapshot()
            val newStream = left.store.streamId()
            assertNotEquals(oldStream, newStream)
            right.seed("after Windows restore")
            left.engine.syncNow()
            await { left.sessions().find { it.notes == "after Windows restore" } }
            assertEquals(id, left.sessions().single { it.syncId == id }.syncId)

            // Simulate a peer that is unreachable and comes back on the same address.
            right.engine.setAvailable(false)
            left.engine.syncNow()
            await { left.state().connection.takeIf { it == LanConnection.Disconnected } }
            right.start()
            left.engine.reconnect(peer).join()
            await { left.state().connection.takeIf { it == LanConnection.Connected } }
            left.engine.remove(peer).join()
            await { right.state().connection.takeIf { it == LanConnection.Unpaired } }
            assertEquals(LanConnection.Unpaired, left.state().connection)
            assertEquals(3, right.sessions().size)
            assertEquals(3, left.sessions().size)
        }
    }

    @Test
    fun offlineUnpairRevokesTheRemotePinOnItsNextAuthenticatedContact() = runBlocking {
        fixture { left, right ->
            left.start()
            right.start()
            val pairing = left.engine.pair(right.endpoint)
            val leftCode = await { left.state().prompt }
            val rightCode = await { right.state().prompt }
            left.engine.confirmPair(leftCode.token, true)
            right.engine.confirmPair(rightCode.token, true)
            pairing.join()
            val leftPin = assertNotNull(left.state().paired.singleOrNull()).id
            val rightPin = assertNotNull(right.state().paired.singleOrNull()).id
            right.engine.setAvailable(false)
            left.engine.remove(leftPin).join()
            assertEquals(LanConnection.Unpaired, left.state().connection)
            assertEquals(1, right.state().paired.size)

            right.start()
            right.engine.reconnect(rightPin).join()
            assertEquals(
                LanConnection.Unpaired,
                await { right.state().connection.takeIf { it == LanConnection.Unpaired } },
            )
        }
    }

    @Test
    fun rejectedAndExpiredPairingsDoNotInstallPinsOrExchangeRows() = runBlocking {
        fixture(pairTimeoutMillis = 700) { left, right ->
            left.start()
            right.start()
            left.seed("never shared")
            val rejected = left.engine.pair(right.endpoint)
            val prompt = await { left.state().prompt }
            await { right.state().prompt }
            left.engine.confirmPair(prompt.token, false)
            rejected.join()
            await { right.state().pairIssue }
            assertEquals(LanIssue.Rejected, left.state().pairIssue)
            assertTrue(left.state().paired.isEmpty())
            assertTrue(right.state().paired.isEmpty())

            delay(3_050)
            val expired = left.engine.pair(right.endpoint)
            await { left.state().prompt }
            expired.join()
            assertEquals(LanIssue.Expired, left.state().pairIssue)
            assertTrue(left.state().paired.isEmpty())
            assertTrue(right.state().paired.isEmpty())
            assertTrue(right.sessions().isEmpty())
        }
    }

    @Test
    fun discoveryIdentityHintMustMatchTheCertificateBeforePairing() = runBlocking {
        fixture { left, right ->
            left.start()
            right.start()
            left.engine.pair(right.endpoint, "f".repeat(64)).join()
            assertEquals(LanIssue.IdentityChanged, left.state().pairIssue)
            assertEquals(null, right.state().prompt)
            assertTrue(left.state().paired.isEmpty())
        }
    }

    @Test
    fun incompatibleProtocolIsReportedBeforePairingOrExchangingRows() = runBlocking {
        fixture { left, right ->
            right.start()
            val (keys, certificate) = generateLanCertificate()
            LanTls(LanIdentity(certificate, keys.private)).connect(right.endpoint).use { socket ->
                val wire = LanWire(socket)
                wire.send(LanFrame.Request(LanCommand.Pair, left.state().localDevice, left.endpoint.port, GOODTIME_PROTOCOL + 1))
                val rejected = kotlin.test.assertFailsWith<RemoteIssue> { wire.next() }
                assertEquals(LanIssue.IncompatibleVersion, rejected.issue)
            }
            assertEquals(null, right.state().prompt)
            assertTrue(right.state().paired.isEmpty())
            assertTrue(right.sessions().isEmpty())
        }
    }

    private suspend fun fixture(
        pairTimeoutMillis: Long = 5_000,
        block: suspend (PeerFixture, PeerFixture) -> Unit,
    ) {
        val root = createTempDirectory("goodtime-w7-test-")
        val job = SupervisorJob()
        val background = CoroutineScope(job + Dispatchers.IO)
        val left = PeerFixture(root.resolve("left"), LanPlatform.Windows, background, openPort(), pairTimeoutMillis)
        val right = PeerFixture(root.resolve("right"), LanPlatform.Android, background, openPort(), pairTimeoutMillis)
        try {
            withTimeout(35_000) { block(left, right) }
        } finally {
            left.engine.close()
            right.engine.close()
            background.cancel()
            job.join()
            left.holder.current.close()
            right.holder.current.close()
            root.toFile().deleteRecursively()
        }
    }

    private class PeerFixture(
        private val path: Path,
        platform: LanPlatform,
        scope: CoroutineScope,
        port: Int,
        pairTimeoutMillis: Long,
    ) {
        val holder = DatabaseHolder(desktopDatabaseBuilder(path))
        val store = SyncStore(holder)
        val endpoint = LanEndpoint("127.0.0.1", port)
        val engine = LanSyncEngine(
            scope, store, TestLanPreferences(),
            identity = { generateLanCertificate().let { (pair, cert) -> LanIdentity(cert, pair.private) } },
            discovery = { error("Discovery is disabled for this loopback fixture") },
            device = LanDevice("W7 ${platform.name}", platform),
            port = port,
            pollMillis = 200,
            pairTimeoutMillis = pairTimeoutMillis,
        )

        fun state() = engine.state.value

        suspend fun start() {
            engine.allowPairing(true)
            engine.setAvailable(true)
            withTimeout(7_000) { engine.state.first { it.listening } }
        }

        suspend fun seed(note: String) {
            val db = holder.current
            db.labelsDao().insert(Label.defaultLabel().copy(timerProfile = TimerProfile(name = null)).toLocal())
            db.sessionsDao().insert(LocalSession(0, 1_700_000_000_000, 600, 17, Label.DEFAULT_LABEL_NAME,
                note, true, false, "pause payload"))
        }

        suspend fun sessions() = holder.current.sessionsDao().selectAll().first()

        suspend fun edit(id: String, note: String) {
            val row = sessions().single { it.syncId == id }
            holder.current.sessionsDao().insert(row.copy(notes = note))
        }

        fun restoreSnapshot() {
            holder.current.close()
            val backup = path.resolveSibling("test-backup.db")
            Files.copy(path, backup)
            Files.copy(backup, path, StandardCopyOption.REPLACE_EXISTING)
            holder.reopen()
        }
    }

    private class TestLanPreferences : LanPreferences {
        private val mutex = Mutex()
        private var state = SavedLanState(options = LanOptions(false, false, false))
        override suspend fun read() = mutex.withLock { state }
        override suspend fun change(update: (SavedLanState) -> SavedLanState) = mutex.withLock {
            update(state).also { state = it }
        }
    }

    private fun openPort() = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { it.localPort }

    private suspend fun <T : Any> await(value: suspend () -> T?): T = withTimeout(7_000) {
        var result = value()
        while (result == null) {
            delay(20)
            result = value()
        }
        result
    }
}

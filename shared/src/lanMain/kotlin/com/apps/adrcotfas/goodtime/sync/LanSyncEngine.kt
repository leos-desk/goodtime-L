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

import co.touchlab.kermit.Logger
import com.apps.adrcotfas.goodtime.data.sync.SyncStore
import java.net.BindException
import java.net.ConnectException
import java.net.ProtocolException
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLException
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext

class LanSyncEngine(
    parent: CoroutineScope,
    private val store: SyncStore,
    private val preferences: LanPreferences,
    private val identity: () -> LanIdentity,
    private val discovery: () -> LanDiscovery,
    device: LanDevice,
    private val port: Int = GOODTIME_SYNC_PORT,
    private val pollMillis: Long = 10_000,
    private val pairTimeoutMillis: Long = 60_000,
    private val log: Logger = Logger.withTag("LanSync"),
) : AutoCloseable {
    private val scope = CoroutineScope(parent.coroutineContext + SupervisorJob(parent.coroutineContext[Job]) + Dispatchers.IO)
    private val local = device.safe()
    private val mutableState = MutableStateFlow(LanViewState(local))
    val state = mutableState.asStateFlow()
    private val savedLock = Mutex()
    private val discoveryLock = Mutex()
    private val initialization = scope.async { publish(preferences.read()) }
    private val keys by lazy(identity)
    private val tls by lazy { LanTls(keys) }
    private val sockets = ConcurrentHashMap<SSLSocket, String>()
    private val requests = ConcurrentHashMap<String, Mutex>()
    private val heard = ConcurrentHashMap<String, Long>()
    private val activePair = AtomicBoolean()
    private val pairSequence = AtomicLong()
    private val nextIncoming = AtomicLong(Long.MIN_VALUE)
    private val incoming = Semaphore(8)
    @Volatile private var permission = false
    @Volatile private var pairingVisible = false
    @Volatile private var approval: Approval? = null
    @Volatile private var outgoingPair: Job? = null
    @Volatile private var pairingSocket: SSLSocket? = null
    @Volatile private var listener: SSLServerSocket? = null
    private var discoveryLease: LanDiscovery? = null
    private var advertisedPairing = false
    private val replyPort: Int get() = listener?.takeUnless { it.isClosed }?.localPort ?: port
    private var networkJob: Job? = null

    @Synchronized
    fun setAvailable(available: Boolean) {
        permission = available
        if (!available) {
            networkJob?.cancel()
            listener?.closeQuietly()
            sockets.keys.forEach { it.closeQuietly() }
            approval?.decision?.complete(false)
            heard.clear()
            mutableState.update { it.copy(nearby = emptyList(), operations = emptyMap(), listening = false, localPort = null) }
            scope.launch { refreshDiscovery() }
        } else if (networkJob?.isActive != true) {
            val previous = networkJob
            networkJob = scope.launch {
                previous?.join()
                initialization.await()
                if (permission) networkLoop()
            }
        }
    }

    fun allowPairing(visible: Boolean) {
        if (pairingVisible == visible) return
        pairingVisible = visible
        if (!visible && activePair.get()) cancelPair()
        scope.launch { refreshDiscovery() }
    }

    fun clearIssue() = update { it.copy(issue = null, pairIssue = null, action = null) }

    fun setOptions(transform: (LanOptions) -> LanOptions) = scope.launch {
        save { it.copy(options = transform(it.options)) }
        refreshDiscovery()
    }

    fun discoverAgain() = scope.launch { refreshDiscovery(restart = true) }

    fun pair(endpoint: LanEndpoint, advertisedId: String? = null) = scope.launch {
        if (!permission) {
            pairIssue(LanIssue.Permission)
            return@launch
        }
        if (!activePair.compareAndSet(false, true)) {
            pairIssue(LanIssue.Busy)
            return@launch
        }
        outgoingPair = coroutineContext[Job]
        update { it.copy(preparingPair = true, pairIssue = null, action = null) }
        try {
            withClient(endpoint, advertisedId) { socket, peerId, wire ->
                pairingSocket = socket
                wire.send(LanFrame.Request(LanCommand.Pair, local, replyPort, GOODTIME_PROTOCOL))
                val remote = wire.receive<LanFrame.Ready>()
                checkVersion(remote.version, remote.port)
                confirm(socket, wire, remote.device.safe(), endpoint, peerId, initiator = true)
                wire.receive<LanFrame.Done>()
                rememberPeer(PairedLanPeer(peerId, remote.device.safe(), endpoint))
            }
            state.value.paired.firstOrNull { it.endpoint == endpoint }?.let {
                if (state.value.options.autoSync) launchPeer(it.id, LanCommand.Sync, manual = false)
            }
        } catch (e: Exception) {
            failure(e, pairing = true)
        } finally {
            finishPair()
        }
    }

    fun confirmPair(token: Long, matches: Boolean) {
        approval?.takeIf { it.token == token }?.let {
            if (it.decision.complete(matches) && matches) {
                update { view -> view.copy(prompt = view.prompt?.copy(confirmed = true)) }
            }
        }
    }

    fun cancelPair() {
        approval?.decision?.complete(false)
        outgoingPair?.cancel()
        pairingSocket?.closeQuietly()
        update { it.copy(pairIssue = null) }
    }

    fun syncNow(peerId: String? = null) {
        state.value.paired.filter { !it.suspended && (peerId == null || it.id == peerId) }.forEach {
            launchPeer(it.id, LanCommand.Sync, manual = true)
        }
    }

    fun reconnect(peerId: String) = scope.launch {
        save { it.updatePeer(peerId) { peer -> peer.copy(suspended = false) } }
        launchPeer(peerId, if (state.value.options.autoSync) LanCommand.Sync else LanCommand.Ping, manual = true)
    }

    fun disconnect(peerId: String) = scope.launch {
        save { it.updatePeer(peerId) { peer -> peer.copy(suspended = true) } }
        closePeer(peerId)
        setOperation(peerId, LanOperation.Offline)
        record(LanEvent.Disconnected, peerId)
    }

    fun remove(peerId: String) = scope.launch {
        val peer = state.value.paired.find { it.id == peerId } ?: return@launch
        forget(peer)
        if (permission) {
            try {
                withPeer(peer) { _, _, wire ->
                    wire.send(LanFrame.Request(LanCommand.Remove, local, replyPort, GOODTIME_PROTOCOL))
                    wire.receive<LanFrame.Done>()
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                log.d { "Peer could not be notified about local unlink: ${e.javaClass.simpleName}" }
            }
        }
    }

    private suspend fun networkLoop() = supervisorScope {
        launch { acceptConnections() }
        launch {
            while (isActive) {
                for (peer in state.value.paired) {
                    val fresh = heard[peer.id]?.let { elapsed() - it <= pollMillis * 2 } == true
                    val display = state.value.operations[peer.id]
                    if (!fresh && display == LanOperation.Online) setOperation(peer.id, LanOperation.Offline)
                    if (!peer.suspended && (fresh || state.value.options.autoReconnect)) {
                        launchPeer(peer.id, if (state.value.options.autoSync) LanCommand.Sync else LanCommand.Ping, manual = false)
                    }
                }
                delay(pollMillis)
            }
        }
    }

    private suspend fun acceptConnections() = coroutineScope {
        while (isActive) {
            try {
                bindListener().use { server ->
                    listener = server
                    server.soTimeout = 1_000
                    update { it.copy(listening = true, localPort = server.localPort, issue = it.issue.takeUnless { issue -> issue == LanIssue.Listener }) }
                    launch { refreshDiscovery() }
                    while (isActive) {
                        val socket = try {
                            server.accept() as SSLSocket
                        } catch (_: SocketTimeoutException) {
                            continue
                        }
                        if (!socket.inetAddress.isLan() || !incoming.tryAcquire()) {
                            socket.closeQuietly()
                            continue
                        }
                        sockets[socket] = ""
                        launch {
                            try {
                                serve(socket)
                            } finally {
                                incoming.release()
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (permission && isActive) {
                    log.w { "LAN listener failed: ${e.javaClass.simpleName}" }
                    issue(LanIssue.Listener)
                }
            } finally {
                listener = null
                update { it.copy(listening = false, localPort = null) }
                withContext(NonCancellable) { refreshDiscovery() }
            }
            delay(pollMillis)
        }
    }

    private fun bindListener(): SSLServerSocket = try {
        tls.listen(port)
    } catch (error: BindException) {
        if (port != GOODTIME_SYNC_PORT) throw error
        tls.listen(0)
    }

    private suspend fun serve(socket: SSLSocket) {
        socket.use {
            try {
                if (!permission) return
                socket.soTimeout = 5_000
                socket.startHandshake()
                val peerId = socket.peerId()
                sockets[socket] = peerId
                if (peerId == keys.id) return
                val wire = LanWire(socket)
                val request = wire.receive<LanFrame.Request>()
                if (request.version != GOODTIME_PROTOCOL) {
                    wire.send(LanFrame.Rejected(LanIssue.IncompatibleVersion))
                    return
                }
                checkVersion(request.version, request.port)
                val endpoint = LanEndpoint(socket.inetAddress.hostAddress.orEmpty(), request.port)
                if (request.command == LanCommand.Pair) {
                    incomingPair(socket, wire, request.device.safe(), endpoint, peerId)
                    return
                }
                val peer = state.value.paired.find { current -> current.id == peerId }
                if (peer == null) {
                    wire.send(
                        if (request.command == LanCommand.Remove) LanFrame.Done
                        else LanFrame.Rejected(LanIssue.TrustRevoked),
                    )
                    return
                }
                if (peer.suspended && request.command != LanCommand.Remove) {
                    wire.send(LanFrame.Rejected(LanIssue.Rejected))
                    return
                }
                when (request.command) {
                    LanCommand.Ping, LanCommand.Sync -> {
                        wire.send(LanFrame.Ready(local, replyPort, GOODTIME_PROTOCOL))
                        connected(peer, peer.endpoint)
                        if (request.command == LanCommand.Sync) {
                            socket.soTimeout = 25_000
                            try {
                                synced(peerId, wire.exchange(store, initiator = false))
                            } catch (e: Exception) {
                                if (e is CancellationException) throw e
                                record(LanEvent.Failed, peerId)
                                throw e
                            }
                        }
                    }
                    LanCommand.Remove -> {
                        forget(peer, except = socket)
                        wire.send(LanFrame.Done)
                    }
                    LanCommand.Pair -> error("Already handled")
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                log.d { "LAN connection ended: ${e.javaClass.simpleName}" }
            } finally {
                sockets.remove(socket)
            }
        }
    }

    private suspend fun incomingPair(
        socket: SSLSocket,
        wire: LanWire,
        remote: LanDevice,
        endpoint: LanEndpoint,
        peerId: String,
    ) {
        val now = elapsed()
        val next = nextIncoming.get()
        if (!pairingVisible || now < next || !nextIncoming.compareAndSet(next, now + 3_000) ||
            !activePair.compareAndSet(false, true)
        ) {
            wire.send(LanFrame.Rejected(if (pairingVisible) LanIssue.Busy else LanIssue.Rejected))
            return
        }
        update { it.copy(preparingPair = true, pairIssue = null, action = null) }
        try {
            pairingSocket = socket
            wire.send(LanFrame.Ready(local, replyPort, GOODTIME_PROTOCOL))
            confirm(socket, wire, remote, endpoint, peerId, initiator = false)
            val knownEndpoint = state.value.paired.find { it.id == peerId }?.endpoint
            rememberPeer(PairedLanPeer(peerId, remote, knownEndpoint ?: endpoint))
            wire.send(LanFrame.Done)
        } catch (e: Exception) {
            failure(e, pairing = true)
        } finally {
            finishPair()
        }
    }

    private suspend fun confirm(
        socket: SSLSocket,
        wire: LanWire,
        remote: LanDevice,
        endpoint: LanEndpoint,
        peerId: String,
        initiator: Boolean,
    ) = coroutineScope {
        val code = wire.pairingCode(initiator, keys.id, peerId)
        socket.soTimeout = (pairTimeoutMillis + 4_000).toInt()
        val pending = Approval(pairSequence.incrementAndGet(), CompletableDeferred())
        approval = pending
        update { it.copy(prompt = PairingPrompt(pending.token, code, remote, endpoint), preparingPair = false) }
        val other = async { runCatching { wire.receive<LanFrame.Approval>().accepted }.getOrDefault(false) }
        val matches = withTimeoutOrNull(pairTimeoutMillis) {
            select {
                pending.decision.onAwait { it }
                other.onAwait { if (it) pending.decision.await() else false }
            }
        }
        try {
            wire.send(LanFrame.Approval(matches == true))
        } finally {
            if (matches != true) socket.closeQuietly()
        }
        if (matches == null) throw RemoteIssue(LanIssue.Expired)
        if (!matches || !other.await()) throw RemoteIssue(LanIssue.Rejected)
    }

    private fun finishPair() {
        approval = null
        outgoingPair = null
        pairingSocket = null
        update { it.copy(prompt = null, preparingPair = false) }
        activePair.set(false)
    }

    private fun launchPeer(peerId: String, command: LanCommand, manual: Boolean) {
        if (!permission) return
        val lock = requests.computeIfAbsent(peerId) { Mutex() }
        if (!manual && !lock.tryLock()) return
        scope.launch {
            if (manual) lock.lock()
            var exchanging = false
            var attemptedPeer: PairedLanPeer? = null
            try {
                if (!permission) return@launch
                val peer = state.value.paired.find { it.id == peerId && !it.suspended } ?: return@launch
                attemptedPeer = peer
                if (manual) update { it.copy(issue = null, action = null) }
                if (state.value.operations[peerId] !in setOf(LanOperation.Online, LanOperation.Syncing)) {
                    setOperation(peerId, LanOperation.Connecting)
                }
                withPeer(peer) { socket, endpoint, wire ->
                    wire.send(LanFrame.Request(command, local, replyPort, GOODTIME_PROTOCOL))
                    val ready = wire.receive<LanFrame.Ready>()
                    checkVersion(ready.version, ready.port)
                    connected(peer, endpoint)
                    if (command == LanCommand.Sync) {
                        exchanging = true
                        setOperation(peerId, LanOperation.Syncing)
                        socket.soTimeout = 25_000
                        synced(peerId, wire.exchange(store, initiator = true), manual)
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (e is RemoteIssue && e.issue == LanIssue.TrustRevoked) {
                    attemptedPeer?.let { forget(it, staleReply = true) }
                    return@launch
                }
                val lastSeen = heard[peerId]
                val stillOnline = lastSeen != null && elapsed() - lastSeen <= pollMillis * 2
                if (permission && state.value.paired.any { it.id == peerId && !it.suspended }) {
                    if (stillOnline) {
                        setOperation(peerId, LanOperation.Online)
                    } else {
                        if (lastSeen != null) heard.remove(peerId, lastSeen)
                        setOperation(peerId, LanOperation.Offline)
                    }
                    if (manual || exchanging || !stillOnline && lastSeen != null) {
                        if (command == LanCommand.Sync) record(LanEvent.Failed, peerId)
                        else record(LanEvent.Disconnected, peerId)
                        failure(e, pairing = false)
                    }
                }
            } finally {
                lock.unlock()
            }
        }
    }

    private suspend fun withPeer(
        peer: PairedLanPeer,
        block: suspend (SSLSocket, LanEndpoint, LanWire) -> Unit,
    ) {
        try {
            withClient(peer.endpoint, peer.id) { socket, _, wire -> block(socket, peer.endpoint, wire) }
        } catch (failure: Exception) {
            val fallback = endpointFor(peer)
            if (fallback == peer.endpoint || failure is CancellationException ||
                failure is RemoteIssue && failure.issue != LanIssue.IdentityChanged ||
                failure !is java.io.IOException
            ) throw failure
            withClient(fallback, peer.id) { socket, _, wire -> block(socket, fallback, wire) }
        }
    }

    private suspend fun <T> withClient(
        endpoint: LanEndpoint,
        expected: String?,
        block: suspend (SSLSocket, String, LanWire) -> T,
    ): T = tls.connect(endpoint).use { socket ->
        sockets[socket] = expected.orEmpty()
        try {
            if (!permission) throw RemoteIssue(LanIssue.Permission)
            socket.startHandshake()
            val actual = socket.peerId()
            if (actual == keys.id || (expected != null && actual != expected)) throw RemoteIssue(LanIssue.IdentityChanged)
            sockets[socket] = actual
            block(socket, actual, LanWire(socket))
        } finally {
            sockets.remove(socket)
        }
    }

    private suspend fun refreshDiscovery(restart: Boolean = false) = discoveryLock.withLock {
        val server = listener
        val shouldRun = permission && state.value.options.discovery && server != null && !server.isClosed
        if (!shouldRun || restart || discoveryLease != null && advertisedPairing != pairingVisible) {
            discoveryLease?.let { runCatching { it.close() } }
            discoveryLease = null
            update { it.copy(nearby = emptyList()) }
        }
        if (shouldRun && discoveryLease == null) {
            val lease = discovery()
            try {
                advertisedPairing = pairingVisible
                lease.start(checkNotNull(server).localPort, keys.id, local, advertisedPairing, found = { peer ->
                    if (peer.id != keys.id) update { view ->
                        view.copy(nearby = (view.nearby.filterNot { it.endpoint == peer.endpoint } + peer).takeLast(32))
                    }
                }, lost = { endpoint ->
                    update { view -> view.copy(nearby = view.nearby.filterNot { it.endpoint == endpoint }) }
                }, failed = { issue(LanIssue.Discovery) })
                discoveryLease = lease
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                runCatching { lease.close() }
                issue(LanIssue.Discovery)
            }
        }
    }

    private fun endpointFor(peer: PairedLanPeer): LanEndpoint =
        state.value.nearby.firstOrNull { it.id == peer.id && it.endpoint.ip == peer.endpoint.ip }?.endpoint
            ?: state.value.nearby.firstOrNull { it.id == peer.id }?.endpoint
            ?: peer.endpoint

    private suspend fun rememberPeer(peer: PairedLanPeer) {
        save { saved ->
            val previous = saved.peers.find { it.id == peer.id }
            val pairedAt = maxOf(System.currentTimeMillis(), (previous?.pairedAt ?: 0) + 1)
            saved.copy(
                peers = saved.peers.filterNot { it.id == peer.id } + peer.copy(lastSync = previous?.lastSync, pairedAt = pairedAt),
                log = saved.withEvent(LanEvent.Paired, peer.device.name),
            )
        }
        heard[peer.id] = elapsed()
        setOperation(peer.id, LanOperation.Online)
        update { it.copy(action = LanEvent.Paired, issue = null, pairIssue = null) }
    }

    private suspend fun connected(peer: PairedLanPeer, endpoint: LanEndpoint) {
        if (state.value.paired.none { it.id == peer.id && !it.suspended }) throw RemoteIssue(LanIssue.Rejected)
        val first = heard.put(peer.id, elapsed()) == null
        if (first || peer.endpoint != endpoint) save { saved ->
            saved.updatePeer(peer.id) { it.copy(endpoint = endpoint) }.let {
                if (first) it.copy(log = it.withEvent(LanEvent.Connected, peer.device.name)) else it
            }
        }
        setOperation(peer.id, LanOperation.Online)
    }

    private suspend fun synced(peerId: String, transfer: LanTransfer, manual: Boolean = false) {
        val peer = state.value.paired.find { it.id == peerId && !it.suspended } ?: return
        heard[peerId] = elapsed()
        if (manual || transfer.sent != 0 || transfer.received != 0 || peer.lastSync == null) {
            save {
                it.updatePeer(peerId) { peer -> peer.copy(lastSync = System.currentTimeMillis()) }
                    .copy(log = it.withEvent(LanEvent.Synced, peer.device.name, transfer))
            }
        }
        setOperation(peerId, LanOperation.Online)
        update { it.copy(action = LanEvent.Synced, issue = null) }
    }

    private suspend fun forget(peer: PairedLanPeer, except: SSLSocket? = null, staleReply: Boolean = false) {
        initialization.await()
        savedLock.withLock {
            val current = state.value.paired.find { it.id == peer.id } ?: return
            // A delayed response from a previous pairing must not revoke a fresh approval.
            if (staleReply && current.pairedAt != peer.pairedAt) return
            publish(preferences.change {
                it.copy(peers = it.peers.filterNot { candidate -> candidate.id == peer.id },
                    log = it.withEvent(LanEvent.Removed, peer.device.name))
            })
            closePeer(peer.id, except)
            update { it.copy(operations = it.operations - peer.id, action = LanEvent.Removed, issue = null) }
        }
    }

    private fun closePeer(peerId: String, except: SSLSocket? = null) {
        heard.remove(peerId)
        sockets.entries.filter { it.value == peerId && it.key !== except }.forEach { it.key.closeQuietly() }
    }

    private suspend fun record(event: LanEvent, peerId: String) {
        val name = state.value.paired.firstOrNull { it.id == peerId }?.device?.name ?: return
        save { it.copy(log = it.withEvent(event, name)) }
        update { it.copy(action = event) }
    }

    private fun SavedLanState.withEvent(event: LanEvent, name: String, transfer: LanTransfer = LanTransfer(0, 0)) =
        (listOf(LanLogEntry(event, name, System.currentTimeMillis(), transfer.sent, transfer.received)) + log).take(15)

    private fun SavedLanState.updatePeer(id: String, update: (PairedLanPeer) -> PairedLanPeer) =
        copy(peers = peers.map { if (it.id == id) update(it) else it })

    private suspend fun save(transform: (SavedLanState) -> SavedLanState) {
        initialization.await()
        savedLock.withLock { publish(preferences.change(transform)) }
    }

    private fun publish(saved: SavedLanState) = update { it.copy(options = saved.options, paired = saved.peers, log = saved.log) }

    private fun setOperation(id: String, operation: LanOperation) =
        update { if (it.paired.any { peer -> peer.id == id }) it.copy(operations = it.operations + (id to operation)) else it }

    private fun failure(exception: Exception, pairing: Boolean) {
        if (exception is CancellationException) throw exception
        val issue = when (exception) {
            is RemoteIssue -> exception.issue
            is SecurityException -> LanIssue.Permission
            is ConnectException -> LanIssue.Unreachable
            is SocketTimeoutException -> if (pairing) LanIssue.Expired else LanIssue.Unreachable
            is SSLException -> LanIssue.IdentityChanged
            else -> if (pairing) LanIssue.Unreachable else LanIssue.SyncFailed
        }
        log.d { "LAN operation failed (${exception.javaClass.simpleName}): $issue" }
        if (pairing) pairIssue(issue) else issue(issue)
    }

    private fun pairIssue(issue: LanIssue) = update { it.copy(pairIssue = issue) }
    private fun issue(issue: LanIssue) = update { it.copy(issue = issue) }
    private fun update(transform: (LanViewState) -> LanViewState) = mutableState.update(transform)
    override fun close() {
        setAvailable(false)
        scope.launch {
            refreshDiscovery()
            scope.cancel()
        }
    }

    private data class Approval(val token: Long, val decision: CompletableDeferred<Boolean>)
}

private fun elapsed() = System.nanoTime() / 1_000_000
private fun AutoCloseable.closeQuietly() { runCatching { close() } }
private fun checkVersion(version: Int, port: Int) {
    if (version != GOODTIME_PROTOCOL) throw RemoteIssue(LanIssue.IncompatibleVersion)
    if (port !in 1..65535) throw ProtocolException("Invalid LAN sync port")
}

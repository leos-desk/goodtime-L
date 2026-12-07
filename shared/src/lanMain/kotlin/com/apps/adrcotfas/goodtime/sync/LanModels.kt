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

import java.net.Inet4Address
import java.net.InetAddress
import kotlinx.serialization.Serializable

const val GOODTIME_SYNC_PORT = 49572
internal const val GOODTIME_SERVICE = "_goodtime-l._tcp"
internal const val GOODTIME_PROTOCOL = 1

@Serializable
data class LanEndpoint(val ip: String, val port: Int = GOODTIME_SYNC_PORT) {
    override fun toString() = if (port == GOODTIME_SYNC_PORT) ip else "$ip:$port"

    companion object {
        fun parse(input: String): LanEndpoint? {
            val portSeparator = input.trim().split(':', limit = 2)
            val address = portSeparator.first().split('.')
            if (address.size != 4) return null
            val octets = address.map { it.takeIf { part -> part.length in 1..3 && part.all(Char::isDigit) }?.toIntOrNull() }
            if (octets.any { it == null || it !in 0..255 }) return null
            val bytes = octets.map { requireNotNull(it).toByte() }.toByteArray()
            val ip = InetAddress.getByAddress(bytes)
            val port = portSeparator.getOrNull(1)?.toIntOrNull() ?: if (portSeparator.size == 1) GOODTIME_SYNC_PORT else return null
            return if (ip.isLan() && port in 1..65535) LanEndpoint(requireNotNull(ip.hostAddress), port) else null
        }
    }
}

internal fun InetAddress.isLan() =
    this is Inet4Address && (isSiteLocalAddress || isLinkLocalAddress || isLoopbackAddress)

internal fun LanEndpoint.address(): Inet4Address {
    require(LanEndpoint.parse("$ip:$port") == this)
    return InetAddress.getByAddress(ip.split('.').map { it.toInt().toByte() }.toByteArray()) as Inet4Address
}

@Serializable
enum class LanPlatform { Windows, Android }

@Serializable
data class LanDevice(val name: String, val platform: LanPlatform) {
    internal fun safe() = copy(
        name = name.filterNot { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }
            .trim().take(40).ifEmpty { platform.name },
    )
}

data class LanAdvertisement(
    val id: String,
    val device: LanDevice,
    val endpoint: LanEndpoint,
    val acceptsPairing: Boolean = true,
)

internal fun discoveredDevice(
    id: String?,
    name: String?,
    platform: String?,
    version: String?,
    ip: String?,
    port: Int,
    pairing: String?,
): LanAdvertisement? {
    if (id == null || !isDeviceId(id) || version != GOODTIME_PROTOCOL.toString() || ip == null) return null
    val type = LanPlatform.entries.firstOrNull { it.name == platform } ?: return null
    val endpoint = LanEndpoint.parse("$ip:$port") ?: return null
    return LanAdvertisement(id, LanDevice(name.orEmpty(), type).safe(), endpoint, pairing != "0")
}

interface LanDiscovery : AutoCloseable {
    fun start(
        port: Int,
        id: String,
        device: LanDevice,
        acceptsPairing: Boolean,
        found: (LanAdvertisement) -> Unit,
        lost: (LanEndpoint) -> Unit,
        failed: () -> Unit,
    )
}

@Serializable
data class PairedLanPeer(
    val id: String,
    val device: LanDevice,
    val endpoint: LanEndpoint,
    val lastSync: Long? = null,
    val suspended: Boolean = false,
    val pairedAt: Long = 0,
)

@Serializable
data class LanOptions(
    val autoSync: Boolean = true,
    val autoReconnect: Boolean = true,
    val discovery: Boolean = true,
)

@Serializable
enum class LanEvent { Paired, Connected, Synced, Disconnected, Removed, Failed }

@Serializable
data class LanLogEntry(
    val event: LanEvent,
    val name: String,
    val at: Long,
    val sent: Int = 0,
    val received: Int = 0,
)

enum class LanConnection { Unpaired, Disconnected, Connecting, Connected }
enum class LanIssue { Unreachable, Permission, Busy, Rejected, Expired, IdentityChanged, TrustRevoked, SyncFailed, Listener, Discovery, IncompatibleVersion }
enum class LanOperation { Connecting, Online, Syncing, Offline }
data class PairingPrompt(val token: Long, val code: String, val device: LanDevice, val endpoint: LanEndpoint, val confirmed: Boolean = false)

data class LanViewState(
    val localDevice: LanDevice,
    val options: LanOptions = LanOptions(),
    val paired: List<PairedLanPeer> = emptyList(),
    val nearby: List<LanAdvertisement> = emptyList(),
    val log: List<LanLogEntry> = emptyList(),
    val operations: Map<String, LanOperation> = emptyMap(),
    val prompt: PairingPrompt? = null,
    val preparingPair: Boolean = false,
    val listening: Boolean = false,
    val localPort: Int? = null,
    val issue: LanIssue? = null,
    val pairIssue: LanIssue? = null,
    val action: LanEvent? = null,
) {
    val pairableDevices: List<LanAdvertisement>
        get() = nearby.filter { candidate -> candidate.acceptsPairing && paired.none { it.id == candidate.id } }
            .distinctBy { it.id }

    val connection: LanConnection
        get() = when {
            paired.isEmpty() -> LanConnection.Unpaired
            paired.any { operations[it.id] in setOf(LanOperation.Online, LanOperation.Syncing) } -> LanConnection.Connected
            paired.any { operations[it.id] == LanOperation.Connecting } -> LanConnection.Connecting
            else -> LanConnection.Disconnected
        }
}

internal fun isDeviceId(value: String) = value.length == 64 && value.all { it in '0'..'9' || it in 'a'..'f' }

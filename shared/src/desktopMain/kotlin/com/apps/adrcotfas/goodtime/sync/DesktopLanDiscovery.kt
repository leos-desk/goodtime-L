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
import java.net.NetworkInterface
import java.util.concurrent.ConcurrentHashMap
import javax.jmdns.JmDNS
import javax.jmdns.ServiceEvent
import javax.jmdns.ServiceInfo
import javax.jmdns.ServiceListener

internal class DesktopLanDiscovery : LanDiscovery {
    private val dns = mutableListOf<JmDNS>()
    private val neighbors = ConcurrentHashMap<Pair<JmDNS, String>, Set<LanEndpoint>>()

    override fun start(
        port: Int,
        id: String,
        device: LanDevice,
        acceptsPairing: Boolean,
        found: (LanAdvertisement) -> Unit,
        lost: (LanEndpoint) -> Unit,
        failed: () -> Unit,
    ) {
        val adapters = NetworkInterface.getNetworkInterfaces().toList().filter {
            it.isUp && !it.isLoopback && it.supportsMulticast()
        }
        val addresses = adapters.flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>()
            .filter { it.isLan() && !it.isLinkLocalAddress }.distinct()
        for (address in addresses) {
            val provider = runCatching { JmDNS.create(address) }.getOrNull() ?: continue
            try {
                val type = "$GOODTIME_SERVICE.local."
                provider.addServiceListener(type, object : ServiceListener {
                    override fun serviceAdded(event: ServiceEvent) {
                        event.dns.requestServiceInfo(event.type, event.name, true)
                    }

                    override fun serviceResolved(event: ServiceEvent) {
                        val info = event.info
                        val entries = info.inet4Addresses.mapNotNull { ip ->
                            discoveredDevice(
                                info.getPropertyString("id"), info.getPropertyString("n"), info.getPropertyString("p"),
                                info.getPropertyString("v"), ip.hostAddress, info.port, info.getPropertyString("pair"),
                            )
                        }
                        val key = provider to event.name
                        val endpoints = entries.mapTo(mutableSetOf()) { it.endpoint }
                        val before = neighbors.put(key, endpoints).orEmpty()
                        (before - endpoints).filterNot { old -> neighbors.values.any { old in it } }.forEach(lost)
                        entries.forEach(found)
                    }

                    override fun serviceRemoved(event: ServiceEvent) {
                        neighbors.remove(provider to event.name).orEmpty()
                            .filterNot { old -> neighbors.values.any { old in it } }.forEach(lost)
                    }
                })
                provider.registerService(
                    ServiceInfo.create(type, "Goodtime-${id.take(12)}", port, 0, 0,
                        mapOf("id" to id, "n" to device.name, "p" to device.platform.name, "v" to GOODTIME_PROTOCOL.toString(),
                            "pair" to if (acceptsPairing) "1" else "0")),
                )
                dns += provider
            } catch (_: Exception) {
                runCatching { provider.close() }
            }
        }
        if (dns.isEmpty() && addresses.isNotEmpty()) failed()
    }

    override fun close() {
        dns.forEach { runCatching { it.close() } }
        dns.clear()
        neighbors.clear()
    }
}

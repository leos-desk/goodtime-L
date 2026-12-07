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

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import java.util.ArrayDeque

@Suppress("DEPRECATION")
internal class AndroidLanDiscovery(context: Context) : LanDiscovery {
    private val nsd = context.getSystemService(NsdManager::class.java)
    private val multicast = context.getSystemService(WifiManager::class.java)
        ?.createMulticastLock("Goodtime-L DNS-SD")?.apply { setReferenceCounted(false) }
    private val queue = ArrayDeque<NsdServiceInfo>()
    private val present = mutableSetOf<String>()
    private val neighbors = mutableMapOf<String, LanEndpoint>()
    private var scanning: NsdManager.DiscoveryListener? = null
    private var registration: NsdManager.RegistrationListener? = null
    private var resolving = false

    @Synchronized
    override fun start(
        port: Int,
        id: String,
        device: LanDevice,
        acceptsPairing: Boolean,
        found: (LanAdvertisement) -> Unit,
        lost: (LanEndpoint) -> Unit,
        failed: () -> Unit,
    ) {
        val manager = requireNotNull(nsd)
        multicast?.acquire()
        val service = NsdServiceInfo().apply {
            serviceName = "Goodtime-${id.take(12)}"
            serviceType = GOODTIME_SERVICE
            this.port = port
            setAttribute("id", id)
            setAttribute("n", device.name)
            setAttribute("p", device.platform.name)
            setAttribute("v", GOODTIME_PROTOCOL.toString())
            setAttribute("pair", if (acceptsPairing) "1" else "0")
        }
        registration = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = Unit
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(info: NsdServiceInfo, error: Int) = failed()
            override fun onUnregistrationFailed(info: NsdServiceInfo, error: Int) = Unit
        }.also { manager.registerService(service, NsdManager.PROTOCOL_DNS_SD, it) }

        scanning = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, error: Int) = failed()
            override fun onStopDiscoveryFailed(serviceType: String, error: Int) = Unit
            override fun onServiceFound(info: NsdServiceInfo) = synchronized(this@AndroidLanDiscovery) {
                if (scanning != null && info.serviceName != service.serviceName && present.add(info.serviceName)) {
                    queue.add(info)
                    resolveNext(found)
                }
            }
            override fun onServiceLost(info: NsdServiceInfo) = synchronized(this@AndroidLanDiscovery) {
                present.remove(info.serviceName)
                neighbors.remove(info.serviceName)?.let(lost)
                Unit
            }
        }.also { manager.discoverServices(GOODTIME_SERVICE, NsdManager.PROTOCOL_DNS_SD, it) }
    }

    private fun resolveNext(found: (LanAdvertisement) -> Unit) {
        if (resolving || scanning == null) return
        val info = queue.pollFirst() ?: return
        resolving = true
        nsd?.resolveService(info, object : NsdManager.ResolveListener {
            override fun onResolveFailed(info: NsdServiceInfo, error: Int) = synchronized(this@AndroidLanDiscovery) {
                resolving = false
                resolveNext(found)
            }

            override fun onServiceResolved(info: NsdServiceInfo) = synchronized(this@AndroidLanDiscovery) {
                if (scanning != null && info.serviceName in present) {
                    fun attr(key: String) = info.attributes[key]?.decodeToString()
                    discoveredDevice(attr("id"), attr("n"), attr("p"), attr("v"), info.host?.hostAddress, info.port, attr("pair"))
                        ?.let { peer ->
                            neighbors[info.serviceName] = peer.endpoint
                            found(peer)
                        }
                }
                resolving = false
                resolveNext(found)
            }
        })
    }

    @Synchronized
    override fun close() {
        val scan = scanning
        scanning = null
        if (scan != null) runCatching { nsd?.stopServiceDiscovery(scan) }
        registration?.let { runCatching { nsd?.unregisterService(it) } }
        registration = null
        if (multicast?.isHeld == true) multicast.release()
        neighbors.clear()
        present.clear()
        queue.clear()
    }
}

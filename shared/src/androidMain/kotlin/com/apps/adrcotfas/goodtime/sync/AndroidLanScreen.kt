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
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.apps.adrcotfas.goodtime.DeviceSyncEntry
import com.apps.adrcotfas.goodtime.R
import java.net.Inet4Address
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay

fun androidDeviceSyncEntry(engine: LanSyncEngine, onAvailability: (Boolean) -> Unit): DeviceSyncEntry = DeviceSyncEntry(
    title = { stringResource(R.string.lan_title) },
    content = { back -> AndroidLanScreen(engine, onAvailability, back) },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AndroidLanScreen(engine: LanSyncEngine, onAvailability: (Boolean) -> Unit, back: () -> Unit) {
    val context = LocalContext.current
    val state by engine.state.collectAsStateWithLifecycle()
    var permission by remember { mutableStateOf(context.hasLanAccess()) }
    val localAddress by produceState<LanEndpoint?>(null, context, permission, state.localPort) {
        val port = state.localPort
        if (permission && port != null) {
            while (true) {
                value = localEndpoint(context, port)
                delay(5_000)
            }
        } else {
            value = null
        }
    }
    val permissionRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permission = it
        onAvailability(it)
    }
    var manual by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf<PairedLanPeer?>(null) }
    DisposableEffect(engine) {
        onAvailability(permission)
        engine.allowPairing(true)
        onDispose { engine.allowPairing(false) }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.lan_title)) },
                navigationIcon = {
                    IconButton(onClick = back) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.lan_back))
                    }
                },
            )
        },
    ) { insets ->
        Column(
            Modifier.padding(insets).fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!permission) {
                Text(stringResource(R.string.lan_permission_explanation))
                Button(onClick = { permissionRequest.launch(LOCAL_NETWORK_PERMISSION) }) {
                    Text(stringResource(R.string.lan_permission))
                }
            }
            localAddress?.let { address ->
                Text(stringResource(R.string.lan_local_address, address.toString()), style = MaterialTheme.typography.bodyMedium)
            }
            Text(stringResource(R.string.lan_paired), style = MaterialTheme.typography.titleMedium)
            if (state.paired.isEmpty()) Text(stringResource(R.string.lan_no_peers))
            for (peer in state.paired) {
                val operation = state.operations[peer.id]
                val online = operation == LanOperation.Online || operation == LanOperation.Syncing
                Text(peer.device.name, style = MaterialTheme.typography.titleSmall)
                Text(
                    when (operation) {
                        LanOperation.Online -> stringResource(R.string.lan_online)
                        LanOperation.Syncing -> stringResource(R.string.lan_syncing)
                        LanOperation.Connecting -> stringResource(R.string.lan_connecting)
                        else -> stringResource(R.string.lan_offline)
                    },
                )
                peer.lastSync?.let {
                    Text(
                        stringResource(R.string.lan_last_sync, DateFormat.getDateTimeInstance().format(Date(it))),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        if (online) engine.syncNow(peer.id) else engine.reconnect(peer.id)
                    }, enabled = permission && operation != LanOperation.Syncing && operation != LanOperation.Connecting) {
                        Text(stringResource(if (online) R.string.lan_sync_now else R.string.lan_reconnect))
                    }
                    if (online) {
                        TextButton(onClick = { engine.disconnect(peer.id) }) { Text(stringResource(R.string.lan_disconnect)) }
                    }
                    TextButton(onClick = { remove = peer }) { Text(stringResource(R.string.lan_remove)) }
                }
                HorizontalDivider()
            }
            (state.pairIssue ?: state.issue)?.let { Text(stringResource(it.message()), color = MaterialTheme.colorScheme.error) }
            if (state.preparingPair) Text(stringResource(R.string.lan_connecting))
            Text(stringResource(R.string.lan_discovery_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.lan_pair_instructions))
            if (permission) {
                for (peer in state.pairableDevices) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(peer.device.name)
                            Text(peer.endpoint.toString(), style = MaterialTheme.typography.bodySmall)
                        }
                        Button(onClick = { engine.pair(peer.endpoint, peer.id) }, enabled = !state.preparingPair) {
                            Text(stringResource(R.string.lan_pair))
                        }
                    }
                }
                Row {
                    TextButton(onClick = { manual = true }) { Text(stringResource(R.string.lan_manual)) }
                    TextButton(onClick = { engine.discoverAgain() }, enabled = state.options.discovery) {
                        Text(stringResource(R.string.lan_refresh))
                    }
                }
            }
            HorizontalDivider()
            LanToggle(stringResource(R.string.lan_auto_sync), state.options.autoSync) {
                engine.setOptions { options -> options.copy(autoSync = it) }
            }
            LanToggle(stringResource(R.string.lan_auto_reconnect), state.options.autoReconnect) {
                engine.setOptions { options -> options.copy(autoReconnect = it) }
            }
            LanToggle(stringResource(R.string.lan_allow_discovery), state.options.discovery) {
                engine.setOptions { options -> options.copy(discovery = it) }
            }
        }
    }

    if (manual) AndroidManualPair(
        dismiss = { manual = false },
        pair = { endpoint ->
            manual = false
            engine.pair(endpoint)
        },
    )
    state.prompt?.let { prompt -> AndroidPairingPrompt(prompt, engine::confirmPair) }
    remove?.let { peer ->
        AlertDialog(
            onDismissRequest = { remove = null },
            title = { Text(stringResource(R.string.lan_remove)) },
            text = { Text(stringResource(R.string.lan_remove_confirm, peer.device.name)) },
            confirmButton = {
                TextButton(onClick = {
                    remove = null
                    engine.remove(peer.id)
                }) { Text(stringResource(R.string.lan_remove)) }
            },
            dismissButton = {
                TextButton(onClick = { remove = null }) { Text(stringResource(R.string.lan_cancel)) }
            },
        )
    }
}

@Composable
private fun LanToggle(title: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = change)
    }
}

@Composable
private fun AndroidManualPair(dismiss: () -> Unit, pair: (LanEndpoint) -> Unit) {
    var address by remember { mutableStateOf("") }
    val endpoint = LanEndpoint.parse(address)
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.lan_manual)) },
        text = {
            OutlinedTextField(
                value = address, onValueChange = { address = it },
                label = { Text(stringResource(R.string.lan_ip_address)) },
                placeholder = { Text("192.168.1.100") },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(enabled = endpoint != null, onClick = { endpoint?.let(pair) }) {
                Text(stringResource(R.string.lan_pair))
            }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.lan_cancel)) } },
    )
}

@Composable
private fun AndroidPairingPrompt(prompt: PairingPrompt, confirm: (Long, Boolean) -> Unit) {
    var matches by remember(prompt.token) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!prompt.confirmed) confirm(prompt.token, false) },
        title = { Text(stringResource(R.string.lan_compare_code)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(prompt.device.name)
                Text(prompt.code.chunked(3).joinToString(" "), style = MaterialTheme.typography.headlineLarge)
                if (prompt.confirmed) {
                    Text(stringResource(R.string.lan_waiting_peer))
                } else {
                    Row(
                        Modifier.fillMaxWidth().toggleable(matches, role = Role.Checkbox) { matches = it },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(matches, onCheckedChange = null)
                        Text(stringResource(R.string.lan_codes_match), Modifier.padding(start = 8.dp))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { confirm(prompt.token, true) }, enabled = matches && !prompt.confirmed) {
                Text(stringResource(R.string.lan_confirm))
            }
        },
        dismissButton = {
            if (!prompt.confirmed) {
                TextButton(onClick = { confirm(prompt.token, false) }) { Text(stringResource(R.string.lan_cancel)) }
            }
        },
    )
}

private fun LanIssue.message(): Int = when (this) {
    LanIssue.Permission -> R.string.lan_permission_explanation
    LanIssue.Busy -> R.string.lan_busy
    LanIssue.Rejected -> R.string.lan_rejected
    LanIssue.Expired -> R.string.lan_expired
    LanIssue.IdentityChanged -> R.string.lan_identity_changed
    LanIssue.TrustRevoked -> R.string.lan_trust_revoked
    LanIssue.SyncFailed -> R.string.lan_failed
    LanIssue.IncompatibleVersion -> R.string.lan_incompatible_version
    LanIssue.Discovery -> R.string.lan_discovery_failed
    LanIssue.Unreachable, LanIssue.Listener -> R.string.lan_unreachable
}


@Suppress("DEPRECATION")
private fun localEndpoint(context: Context, port: Int): LanEndpoint? {
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return null
    return (listOfNotNull(manager.activeNetwork) + manager.allNetworks).distinct().firstNotNullOfOrNull { network ->
        val capabilities = manager.getNetworkCapabilities(network) ?: return@firstNotNullOfOrNull null
        if (!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        ) return@firstNotNullOfOrNull null
        manager.getLinkProperties(network)?.linkAddresses?.asSequence()?.map { it.address }
            ?.filterIsInstance<Inet4Address>()?.firstOrNull { it.isLan() && !it.isLoopbackAddress }
            ?.hostAddress?.let { LanEndpoint(it, port) }
    }
}

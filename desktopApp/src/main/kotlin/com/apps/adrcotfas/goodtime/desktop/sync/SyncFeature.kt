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
package com.apps.adrcotfas.goodtime.desktop.sync

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.defaultScrollbarStyle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.apps.adrcotfas.goodtime.desktop.desktopText
import com.apps.adrcotfas.goodtime.desktop.DesktopSyncConnection
import com.apps.adrcotfas.goodtime.desktop.DesktopSyncStatus
import com.apps.adrcotfas.goodtime.desktop.DesktopWindowScope
import com.apps.adrcotfas.goodtime.desktop.LocalDesktopPalette
import com.apps.adrcotfas.goodtime.desktop.LocalDesktopRailWidth
import com.apps.adrcotfas.goodtime.di.IO_SCOPE
import com.apps.adrcotfas.goodtime.sync.LanConnection
import com.apps.adrcotfas.goodtime.sync.LanEvent
import com.apps.adrcotfas.goodtime.sync.LanEndpoint
import com.apps.adrcotfas.goodtime.sync.LanIssue
import com.apps.adrcotfas.goodtime.sync.LanLogEntry
import com.apps.adrcotfas.goodtime.sync.LanOperation
import com.apps.adrcotfas.goodtime.sync.LanPlatform
import com.apps.adrcotfas.goodtime.sync.LanSyncEngine
import com.apps.adrcotfas.goodtime.sync.LanViewState
import com.apps.adrcotfas.goodtime.sync.desktopLanModule
import java.net.Inet4Address
import java.net.NetworkInterface
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.koin.core.qualifier.named
import org.koin.dsl.module

internal val desktopSyncModule = module {
    includes(desktopLanModule)
    single<DesktopSyncConnection> {
        val engine = get<LanSyncEngine>()
        object : DesktopSyncConnection {
            override val status = engine.state.map { view ->
                when (view.connection) {
                    LanConnection.Unpaired -> DesktopSyncStatus.Unpaired
                    LanConnection.Disconnected -> DesktopSyncStatus.Disconnected
                    LanConnection.Connecting -> DesktopSyncStatus.Connecting
                    LanConnection.Connected -> DesktopSyncStatus.Connected
                }
            }.stateIn(get(named(IO_SCOPE)), SharingStarted.Eagerly, DesktopSyncStatus.Unpaired)
        }
    }
}

@Composable
internal fun SyncFeature(scope: DesktopWindowScope) {
    val engine = remember(scope) { scope.app.services.koin.get<LanSyncEngine>() }
    val state by engine.state.collectAsState()
    val palette = LocalDesktopPalette.current
    val scroll = rememberScrollState()
    var localIp by remember { mutableStateOf<String?>(null) }
    var dialog by remember { mutableStateOf<SyncDialog?>(null) }
    var peerDialog by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    DisposableEffect(engine) {
        engine.allowPairing(true)
        onDispose { engine.allowPairing(false) }
    }
    LaunchedEffect(state.listening) {
        do {
            localIp = if (state.listening) withContext(Dispatchers.IO) { currentLanAddress() } else null
            delay(5_000)
        } while (isActive)
    }
    val prompt = state.prompt
    LaunchedEffect(prompt?.token, state.action, state.issue) {
        if (prompt == null && state.action == LanEvent.Paired) dialog = null
    }

    SyncTypography {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val windowWidth = maxWidth + LocalDesktopRailWidth.current
            val compact = windowWidth <= 950.dp
            val stacked = windowWidth <= 760.dp
            val pageSide = if (compact) 24.dp else 40.dp
            val columnSide = if (compact) 18.dp else 28.dp

            Column(
                Modifier.fillMaxSize().verticalScroll(scroll).padding(end = 10.dp)
                    .padding(start = pageSide, end = pageSide, top = if (compact) 23.dp else 32.dp,
                        bottom = if (compact) 18.dp else 24.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SyncText(desktopText("设备同步"), 26, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    SyncButton(desktopText("＋ 添加设备"), solid = true, onClick = {
                        engine.clearIssue()
                        if (state.options.discovery) engine.discoverAgain()
                        dialog = SyncDialog.Discovery
                    })
                }
                Spacer(Modifier.height(20.dp))
                LocalDevice(localIp?.let { ip -> state.localPort?.let { LanEndpoint(ip, it).toString() } }, state.paired.any { state.operations[it.id].isOnline() })
                Spacer(Modifier.height(25.dp))
                if (stacked) {
                    PeerColumn(state, engine, openPeer = { peerDialog = it to false })
                    Spacer(Modifier.height(18.dp))
                    SyncDivider()
                    Spacer(Modifier.height(20.dp))
                    DetailsColumn(state)
                } else {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                        Column(Modifier.weight(1.25f).padding(end = columnSide)) {
                            PeerColumn(state, engine, openPeer = { peerDialog = it to false })
                        }
                        Box(Modifier.width(1.dp).fillMaxHeight().background(palette.divider))
                        Column(Modifier.weight(1f).padding(start = columnSide)) { DetailsColumn(state) }
                    }
                }
                Spacer(Modifier.height(20.dp))
                SyncDivider()
                Row(
                    Modifier.padding(top = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SyncIcon(SyncGlyph.Lock, 14.dp)
                    SyncText(desktopText("数据仅保存在已配对设备，无须账号或云服务。"), 11, syncSoft)
                }
            }
            if (scroll.maxValue > 0) {
                VerticalScrollbar(
                    adapter = rememberScrollbarAdapter(scroll),
                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(8.dp),
                    style = defaultScrollbarStyle().copy(
                        thickness = 6.dp, unhoverColor = palette.divider, hoverColor = palette.border,
                    ),
                )
            }
            val selected = peerDialog?.let { (id, _) -> state.paired.firstOrNull { it.id == id } }
            when {
                prompt != null -> VerifySyncDialog(
                    prompt, onBack = {
                        engine.cancelPair()
                        dialog = SyncDialog.Discovery
                    }, onConfirm = { engine.confirmPair(prompt.token, true) },
                )
                selected != null -> ManageSyncDialog(
                    peer = selected,
                    operation = state.operations[selected.id],
                    confirmingRemoval = peerDialog?.second == true,
                    onDismiss = { peerDialog = null },
                    onRemove = {
                        if (peerDialog?.second == true) {
                            peerDialog = null
                            engine.remove(selected.id)
                        } else {
                            peerDialog = selected.id to true
                        }
                    },
                    onConnection = {
                        if (state.operations[selected.id].isOnline()) engine.disconnect(selected.id) else engine.reconnect(selected.id)
                        peerDialog = null
                    },
                )
                dialog != null -> AddSyncDialog(
                    step = requireNotNull(dialog),
                    state = state,
                    engine = engine,
                    onStep = {
                        engine.clearIssue()
                        dialog = it
                    },
                    onDismiss = {
                        engine.cancelPair()
                        dialog = null
                    },
                )
            }
        }
    }
}

@Composable
private fun LocalDevice(ip: String?, connectedPeer: Boolean) {
    val connected = ip != null || connectedPeer
    Column {
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            DeviceIcon(LanPlatform.Windows, large = true)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SyncText(desktopText("Windows 电脑"), 14, weight = FontWeight.SemiBold)
                    SyncText(desktopText("本机"), 11, syncSoft, modifier = Modifier.padding(start = 6.dp))
                }
                SyncText(desktopText("局域网同步") + (ip?.let { " · $it" } ?: ""), 11, syncSoft, modifier = Modifier.padding(top = 5.dp))
            }
            SyncStatus(if (connected) desktopText("局域网已连接") else desktopText("局域网未连接"), connected)
        }
        SyncDivider()
    }
}

@Composable
private fun PeerColumn(state: LanViewState, engine: LanSyncEngine, openPeer: (String) -> Unit) {
    val online = state.paired.count { state.operations[it.id].isOnline() }
    val syncing = state.operations.values.any { it == LanOperation.Syncing }
    SyncHeading(desktopText("已配对设备"), desktopText("{0} 台 · {1} 台在线", state.paired.size, online), trailingSize = 13)
    Spacer(Modifier.height(9.dp))
    if (state.paired.isEmpty()) EmptySyncRow(desktopText("暂无已配对设备"))
    for (peer in state.paired) {
        val operation = state.operations[peer.id]
        val last = peer.lastSync?.let { desktopText("上次同步 {0}", historyTime(it, includeDate = true)) } ?: desktopText("尚未同步")
        PeerSyncRow(peer.device.name, "${peer.device.platform} · $last", peer.device.platform) {
            SyncStatus(operation.label(), operation.isOnline())
            SyncButton("···", { openPeer(peer.id) }, outlined = false, caption = desktopText("管理 {0}", peer.device.name),
                height = 28.dp, horizontal = 7.dp, textSize = 20)
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        SyncButton(if (syncing) desktopText("同步中…") else desktopText("立即同步"), { engine.syncNow() }, enabled = online != 0 && !syncing)
        val message = when {
            state.pairIssue != null -> state.pairIssue.text()
            state.issue != null -> state.issue.text()
            syncing -> desktopText("正在交换变更…")
            state.action == LanEvent.Paired -> desktopText("配对成功")
            state.action == LanEvent.Synced -> desktopText("已同步至最新状态")
            state.action == LanEvent.Disconnected -> desktopText("设备已断开，离线记录仍保留")
            state.action == LanEvent.Removed -> desktopText("已解除配对")
            else -> null
        }
        if (message != null) SyncText(message, 11, syncSoft, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
    Spacer(Modifier.height(26.dp))
    SyncHeading(desktopText("同步设置"))
    Spacer(Modifier.height(9.dp))
    SyncSetting(desktopText("自动同步"), desktopText("设备在线且已连接时自动合并变更"), state.options.autoSync) { enabled ->
        engine.setOptions { it.copy(autoSync = enabled) }
    }
    SyncSetting(desktopText("自动重新连接"), desktopText("重新进入同一局域网时恢复连接"), state.options.autoReconnect) { enabled ->
        engine.setOptions { it.copy(autoReconnect = enabled) }
    }
    SyncSetting(desktopText("局域网发现"), desktopText("允许附近设备发起配对"), state.options.discovery) { enabled ->
        engine.setOptions { it.copy(discovery = enabled) }
    }
}

@Composable
private fun DetailsColumn(state: LanViewState) {
    SyncHeading(desktopText("同步范围"), desktopText("双向"))
    Column(
        Modifier.padding(top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        for ((name, details) in listOf(
            desktopText("专注与休息记录") to desktopText("含暂停时段、备注及修改、删除"),
            desktopText("标签") to desktopText("名称、颜色、排序及归档状态"),
            desktopText("计时方案") to desktopText("自定义规则及默认方案"),
        )) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SyncIcon(SyncGlyph.Check, 16.dp, Modifier.padding(top = 1.dp))
                Column {
                    SyncText(name, 12)
                    SyncText(details, 11, syncSoft, modifier = Modifier.padding(top = 3.dp))
                }
            }
        }
    }
    SyncDivider()
    Spacer(Modifier.height(19.dp))
    SyncHeading(desktopText("同步记录"))
    Spacer(Modifier.height(9.dp))
    if (state.log.isEmpty()) EmptySyncRow(desktopText("暂无同步记录"))
    for (entry in state.log.take(3)) LogRow(entry)
}

@Composable
private fun LogRow(entry: LanLogEntry) {
    val palette = LocalDesktopPalette.current
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SyncText(if (entry.event == LanEvent.Synced) "✓" else "·", 13, palette.primary)
                SyncText(entry.event.title(), 12)
            }
            val description = if (entry.event == LanEvent.Synced) {
                desktopText("{0} · 接收 {1} 条，发送 {2} 条", entry.name, entry.received, entry.sent)
            } else entry.name
            SyncText(description, 11, syncSoft, modifier = Modifier.padding(top = 4.dp))
        }
        SyncText(historyTime(entry.at), 11, syncSoft)
    }
    SyncDivider()
}

@Composable
internal fun PeerSyncRow(
    title: String,
    subtitle: String,
    platform: LanPlatform,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            DeviceIcon(platform)
            Column(Modifier.weight(1f)) {
                SyncText(title, 14, weight = FontWeight.SemiBold, lines = 1)
                SyncText(subtitle, 11, syncSoft, modifier = Modifier.padding(top = 5.dp))
            }
            trailing()
        }
        SyncDivider()
    }
}

@Composable
private fun DeviceIcon(platform: LanPlatform, large: Boolean = false) {
    Box(
        Modifier.size(if (large) 42.dp else 35.dp)
            .background(LocalDesktopPalette.current.raisedPanel, RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center,
    ) {
        SyncIcon(if (platform == LanPlatform.Android) SyncGlyph.Phone else SyncGlyph.Computer, if (large) 24.dp else 20.dp)
    }
}

@Composable
internal fun EmptySyncRow(text: String) {
    Column {
        Box(Modifier.fillMaxWidth().heightIn(min = 69.dp), contentAlignment = Alignment.Center) {
            SyncText(text, 13, syncSoft)
        }
        SyncDivider()
    }
}

internal fun LanOperation?.isOnline() = this == LanOperation.Online || this == LanOperation.Syncing

internal fun LanOperation?.label() = when (this) {
    LanOperation.Syncing -> desktopText("同步中")
    LanOperation.Online -> desktopText("已连接")
    LanOperation.Connecting -> desktopText("正在连接")
    else -> desktopText("离线")
}

internal fun LanIssue?.text() = when (this) {
    LanIssue.Busy -> desktopText("设备正忙，请稍后重试。")
    LanIssue.Rejected -> desktopText("配对或连接未获确认。")
    LanIssue.Expired -> desktopText("配对码已失效，请重新配对。")
    LanIssue.IdentityChanged -> desktopText("设备身份校验失败，请核对设备后重新配对。")
    LanIssue.Discovery -> desktopText("查找附近设备失败，可手动连接。")
    LanIssue.Listener -> desktopText("无法监听局域网，请检查端口是否被占用。")
    LanIssue.Permission -> desktopText("当前无法访问局域网。")
    LanIssue.Unreachable -> desktopText("无法连接设备，请检查局域网和 IP 地址。")
    LanIssue.TrustRevoked -> desktopText("另一台设备已解除配对。")
    LanIssue.SyncFailed -> desktopText("同步失败，设备已有记录已保留。")
    LanIssue.IncompatibleVersion -> desktopText("设备的局域网同步版本不兼容，请更新两端应用。")
    null -> ""
}

private fun LanEvent.title() = when (this) {
    LanEvent.Paired -> desktopText("设备已配对")
    LanEvent.Connected -> desktopText("设备已连接")
    LanEvent.Synced -> desktopText("同步完成")
    LanEvent.Disconnected -> desktopText("设备已断开")
    LanEvent.Removed -> desktopText("已解除配对")
    LanEvent.Failed -> desktopText("同步失败")
}

private fun historyTime(at: Long, includeDate: Boolean = false): String {
    val value = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
    return when {
        !includeDate -> value.format(DateTimeFormatter.ofPattern("HH:mm"))
        value.toLocalDate() == LocalDate.now() -> value.format(DateTimeFormatter.ofPattern(desktopText("'今天' HH:mm")))
        else -> value.format(DateTimeFormatter.ofPattern("M/d HH:mm"))
    }
}

private fun currentLanAddress(): String? = runCatching {
    NetworkInterface.getNetworkInterfaces().toList()
        .filter { it.isUp && !it.isLoopback && !it.isVirtual }
        .flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>()
        .firstOrNull { it.isSiteLocalAddress }?.hostAddress
}.getOrNull()

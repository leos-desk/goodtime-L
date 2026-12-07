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

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.apps.adrcotfas.goodtime.desktop.LocalDesktopPalette
import com.apps.adrcotfas.goodtime.sync.LanEndpoint
import com.apps.adrcotfas.goodtime.sync.LanIssue
import com.apps.adrcotfas.goodtime.sync.LanOperation
import com.apps.adrcotfas.goodtime.sync.LanSyncEngine
import com.apps.adrcotfas.goodtime.sync.LanViewState
import com.apps.adrcotfas.goodtime.sync.PairedLanPeer
import com.apps.adrcotfas.goodtime.sync.PairingPrompt
import com.apps.adrcotfas.goodtime.ui.bodyFontFamily
import com.apps.adrcotfas.goodtime.ui.timerFontRobotoMap
import kotlinx.coroutines.delay

internal enum class SyncDialog { Discovery, Manual }

@Composable
internal fun AddSyncDialog(
    step: SyncDialog,
    state: LanViewState,
    engine: LanSyncEngine,
    onStep: (SyncDialog) -> Unit,
    onDismiss: () -> Unit,
) {
    if (step == SyncDialog.Discovery) {
        var searching by remember { mutableStateOf(state.options.discovery) }
        var scan by remember { mutableStateOf(0) }
        LaunchedEffect(scan, state.options.discovery) {
            searching = state.options.discovery
            delay(2_000)
            searching = false
        }
        val discovered = state.pairableDevices
        SyncDialogSurface("添加设备", onDismiss) {
            SyncText("在 Android 的设置中打开设备同步，并将两端接入同一局域网。", 12, syncSoft)
            Spacer(Modifier.height(16.dp))
            SyncDivider()
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val status = when {
                    state.preparingPair -> "正在连接设备…"
                    !state.options.discovery -> "局域网发现已关闭"
                    discovered.isNotEmpty() -> "发现 ${discovered.size} 台可配对设备"
                    searching -> "正在查找附近设备…"
                    else -> "未发现新的设备"
                }
                SyncText(status, 12, syncSoft, modifier = Modifier.weight(1f))
                SyncButton("重新查找", {
                    scan++
                    engine.discoverAgain()
                }, enabled = state.options.discovery && !state.preparingPair, height = 32.dp,
                    horizontal = 10.dp, textSize = 11, accent = true)
            }
            SyncDivider()
            if (discovered.isEmpty() && !searching) EmptySyncRow("暂无其他可配对设备")
            for (peer in discovered) {
                PeerSyncRow(peer.device.name, peer.endpoint.toString(), peer.device.platform) {
                    SyncButton("配对", { engine.pair(peer.endpoint, peer.id) }, solid = true, enabled = !state.preparingPair)
                }
            }
            val discoveryIssue = state.pairIssue ?: state.issue.takeIf { it == LanIssue.Discovery }
            if (discoveryIssue != null) {
                SyncText(discoveryIssue.text(), 11, LocalDesktopPalette.current.error, modifier = Modifier.padding(top = 8.dp))
            }
            SyncButton("无法找到设备？手动输入 IP 地址", { onStep(SyncDialog.Manual) }, outlined = false,
                horizontal = 0.dp, height = 30.dp, textSize = 12, accent = true)
            DialogActions {
                SyncButton("取消", onDismiss)
            }
        }
    } else {
        var address by remember { mutableStateOf("") }
        var validation by remember { mutableStateOf<String?>(null) }
        var focused by remember { mutableStateOf(false) }
        val palette = LocalDesktopPalette.current
        val submit = {
            val endpoint = LanEndpoint.parse(address)
            if (endpoint == null || state.paired.any { it.endpoint == endpoint }) {
                validation = "请输入有效且尚未配对的设备 IPv4 地址。"
            } else if (!state.preparingPair) {
                validation = null
                engine.pair(endpoint)
            }
        }
        SyncDialogSurface("手动连接", onDismiss) {
            SyncText("输入另一台设备同步页面显示的局域网 IP 地址。", 12, syncSoft)
            Spacer(Modifier.height(16.dp))
            SyncText("设备 IP 地址", 12)
            Spacer(Modifier.height(6.dp))
            BasicTextField(
                address,
                onValueChange = {
                    address = it.take(64)
                    validation = null
                    engine.clearIssue()
                },
                enabled = !state.preparingPair,
                modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
                    .onPreviewKeyEvent {
                        if (it.key == Key.Enter && it.type == KeyEventType.KeyDown) {
                            submit()
                            true
                        } else false
                    }
                    .semantics { contentDescription = "设备 IP 地址" },
                textStyle = TextStyle(color = palette.ink, fontFamily = bodyFontFamily(), fontSize = 13.sp),
                cursorBrush = SolidColor(palette.primary),
                singleLine = true,
                decorationBox = { field ->
                    Box(
                        Modifier.heightIn(min = 34.dp).clip(syncRadius).background(palette.panel)
                            .border(if (focused) 2.dp else 1.dp, if (focused) palette.primary else palette.border, syncRadius)
                            .padding(horizontal = 11.dp, vertical = 7.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (address.isEmpty()) SyncText("192.168.1.108", 13, syncSoft)
                        field()
                    }
                },
            )
            Spacer(Modifier.height(28.dp))
            val status = validation ?: state.pairIssue?.text() ?: if (state.preparingPair) "正在连接设备…" else ""
            Box(Modifier.heightIn(min = 15.dp)) {
                SyncText(status, 11, if (state.preparingPair) syncSoft else palette.error)
            }
            Spacer(Modifier.height(14.dp))
            DialogActions {
                SyncButton("返回", {
                    engine.cancelPair()
                    onStep(SyncDialog.Discovery)
                }, height = 35.dp, labelColor = palette.sub)
                SyncButton(
                    "连接", submit, enabled = !state.preparingPair, height = 35.dp,
                    containerColor = Color(0xFFCCCCCC), labelColor = palette.sub,
                )
            }
        }
    }
}

@Composable
internal fun VerifySyncDialog(prompt: PairingPrompt, onBack: () -> Unit, onConfirm: () -> Unit) {
    var verified by remember(prompt.token) { mutableStateOf(false) }
    val palette = LocalDesktopPalette.current
    SyncDialogSurface("确认配对", onBack) {
        PeerSyncRow(prompt.device.name, prompt.endpoint.toString(), prompt.device.platform)
        Spacer(Modifier.height(15.dp))
        SyncText("请确认两台设备上显示的配对码一致。", 12, syncSoft)
        Spacer(Modifier.height(16.dp))
        Box(
            Modifier.fillMaxWidth().heightIn(min = 88.dp)
                .background(palette.raisedPanel, RoundedCornerShape(8.dp))
                .border(1.dp, palette.divider, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                prompt.code.chunked(3).joinToString(" "), color = palette.ink,
                fontFamily = timerFontRobotoMap()[300], fontSize = 40.sp, letterSpacing = 4.8.sp,
            )
        }
        Spacer(Modifier.height(18.dp))
        if (prompt.confirmed) {
            SyncText("等待另一台设备确认…", 12, syncSoft)
        } else {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 22.dp).toggleable(
                    value = verified, role = Role.Checkbox, onValueChange = { verified = it },
                ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Box(
                    Modifier.width(17.dp).height(17.dp)
                        .background(if (verified) palette.primary else palette.panel, RoundedCornerShape(3.dp))
                        .border(1.dp, if (verified) palette.primary else palette.border, RoundedCornerShape(3.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (verified) SyncText("✓", 13, palette.onPrimary, FontWeight.Bold)
                }
                SyncText("两台设备上的配对码一致")
            }
        }
        DialogActions {
            SyncButton(if (prompt.confirmed) "取消" else "返回", onBack)
            SyncButton("确认配对", onConfirm, solid = true, enabled = verified && !prompt.confirmed)
        }
    }
}

@Composable
internal fun ManageSyncDialog(
    peer: PairedLanPeer,
    operation: LanOperation?,
    confirmingRemoval: Boolean,
    onDismiss: () -> Unit,
    onRemove: () -> Unit,
    onConnection: () -> Unit,
) {
    if (confirmingRemoval) {
        SyncDialogSurface("解除配对", onDismiss) {
            SyncText("解除与「${peer.device.name}」的配对？两台设备已有记录均保留，之后可重新配对。", 12, syncSoft)
            DialogActions {
                SyncButton("取消", onDismiss)
                SyncButton("解除配对", onRemove, danger = true)
            }
        }
    } else {
        SyncDialogSurface(peer.device.name, onDismiss) {
            SyncText("${peer.device.platform} · ${peer.endpoint} · ${operation.label()}", 12, syncSoft)
            Spacer(Modifier.height(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SyncButton(
                    if (operation.isOnline()) "断开连接" else "重新连接",
                    onConnection, Modifier.fillMaxWidth(), enabled = operation != LanOperation.Connecting,
                    outlined = false, horizontal = 12.dp, height = 42.dp, alignment = Alignment.CenterStart,
                )
                SyncButton(
                    "解除配对", onRemove, Modifier.fillMaxWidth(), outlined = false, danger = true,
                    horizontal = 12.dp, height = 42.dp, alignment = Alignment.CenterStart,
                )
            }
        }
    }
}

@Composable
private fun SyncDialogSurface(title: String, dismiss: () -> Unit, content: @Composable () -> Unit) {
    val palette = LocalDesktopPalette.current
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        SyncTypography {
            val shape = RoundedCornerShape(12.dp)
            val surface = if (palette.background == Color.Black) palette.panel else palette.background
            Column(
                Modifier.widthIn(max = 456.dp).width(456.dp).heightIn(max = 520.dp)
                    .shadow(20.dp, shape).clip(shape).background(surface).border(1.dp, palette.border, shape)
                    .verticalScroll(rememberScrollState()).padding(27.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SyncText(title, 20, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f), lines = 1)
                    SyncButton("×", dismiss, outlined = false, caption = "关闭", height = 30.dp, horizontal = 7.dp, textSize = 20)
                }
                Spacer(Modifier.height(16.dp))
                content()
            }
        }
    }
}

@Composable
private fun DialogActions(content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

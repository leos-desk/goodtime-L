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

package com.apps.adrcotfas.goodtime.desktop.focus

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import com.apps.adrcotfas.goodtime.desktop.desktopText
import com.apps.adrcotfas.goodtime.desktop.LabelPickerOption
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import com.apps.adrcotfas.goodtime.main.PauseDurationText
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import com.apps.adrcotfas.goodtime.bl.DomainTimerData
import com.apps.adrcotfas.goodtime.bl.TimerState
import com.apps.adrcotfas.goodtime.bl.TimerType
import com.apps.adrcotfas.goodtime.bl.isBreak
import com.apps.adrcotfas.goodtime.bl.isRunning
import com.apps.adrcotfas.goodtime.data.model.Label
import com.apps.adrcotfas.goodtime.data.settings.AppSettings
import com.apps.adrcotfas.goodtime.data.settings.UltraMiniTone
import com.apps.adrcotfas.goodtime.desktop.DesktopAppScope
import com.apps.adrcotfas.goodtime.desktop.DesktopWindowScope
import com.apps.adrcotfas.goodtime.desktop.LabelPickerPlacement
import com.apps.adrcotfas.goodtime.desktop.LocalDesktopPalette
import com.apps.adrcotfas.goodtime.desktop.desktopDefaults
import com.apps.adrcotfas.goodtime.ui.getLabelColor
import java.awt.Cursor
import java.awt.MouseInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal data class FocusTimerActions(
    val data: DomainTimerData,
    val ready: Boolean,
    val toggle: () -> Unit,
) {
    val canToggle get() = ready && (!data.runtime.state.isRunning || data.canPause())
    val toggleLabel get() = focusToggleLabel(data.runtime.state, data.runtime.type.isBreak)
    val toggleIcon get() = if (data.runtime.state.isRunning) FocusSymbol.Pause else FocusSymbol.Play
}

@Composable
internal fun focusTimerActions(app: DesktopAppScope): FocusTimerActions {
    val timer = app.services.timer
    val data by timer.timerData.collectAsState()
    val ready by produceState(false, timer) {
        timer.awaitReady()
        value = true
    }
    return FocusTimerActions(
        data, ready,
        { toggleFocusTimer(timer, app.services.timeProvider) },
    )
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun CompactFocusWindow(scope: DesktopWindowScope, windows: FocusWindows) {
    val app = scope.app
    val peer = scope.nativeWindow
    val palette = LocalDesktopPalette.current
    val settings by app.services.settings.settings.collectAsState(desktopDefaults)
    val actions = focusTimerActions(app)
    val data = actions.data
    val coroutine = rememberCoroutineScope()
    val ultra = windows.mode == FocusWindowMode.Ultra
    val transparent = windows.transparentUltra
    val baseColor = if (ultra) {
        if (transparent) Color.Transparent else Color(0xFF111111)
    } else {
        palette.focusBackground
    }
    val fade by animateFloatAsState(if (data.runtime.state == TimerState.PAUSED) 0.54f else 1f, tween(180))
    var hovering by remember { mutableStateOf(false) }
    var hasFocus by remember { mutableStateOf(false) }
    var digitBounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    val onToggle by rememberUpdatedState({ if (actions.canToggle) actions.toggle() })
    fun pointerWithinWindow(): Boolean =
        MouseInfo.getPointerInfo()?.location?.let(peer.bounds::contains) == true

    LaunchedEffect(windows.nativeBounds, ultra) {
        if (!ultra && hovering && !pointerWithinWindow()) hovering = false
    }

    BoxWithConstraints(
        Modifier.fillMaxSize()
            .background(baseColor)
            .onFocusChanged { hasFocus = it.hasFocus }
            .focusGroup()
            .onPointerEvent(PointerEventType.Enter) {
                if (!hovering) hovering = ultra || pointerWithinWindow()
                if (ultra) windows.ultraHovered = true
            }
            .onPointerEvent(PointerEventType.Move) {
                if (!hovering) hovering = ultra || pointerWithinWindow()
                if (ultra) windows.ultraHovered = true
            }
            .onPointerEvent(PointerEventType.Exit) {
                hovering = false
                windows.ultraHovered = false
            }
            .pointerInput(windows, peer) {
                var lastBackgroundTap = 0L
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (!currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
                    val origin = windows.nativeBounds ?: return@awaitEachGesture
                    val isUltra = windows.mode == FocusWindowMode.Ultra
                    val digit = digitBounds.contains(down.position)
                    val start = Offset(peer.x + down.position.x.toDp().value, peer.y + down.position.y.toDp().value)
                    var moved = false
                    var released = false
                    var endTime = down.uptimeMillis
                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.isConsumed) break
                        val point = Offset(peer.x + change.position.x.toDp().value, peer.y + change.position.y.toDp().value)
                        val delta = point - start
                        if (!moved && delta.getDistance() >= 3f) {
                            moved = true
                            lastBackgroundTap = 0L
                        }
                        if (moved) {
                            windows.moveCompact(origin.x + delta.x, origin.y + delta.y)
                            change.consume()
                        }
                        released = !change.pressed
                        endTime = change.uptimeMillis
                    } while (!released)
                    if (released && !moved) {
                        if (isUltra && digit) {
                            onToggle()
                        } else if (endTime - lastBackgroundTap in 1..350) {
                            windows.changeMode(FocusWindowMode.Standard)
                            lastBackgroundTap = 0L
                        } else {
                            lastBackgroundTap = endTime
                        }
                    }
                }
            },
    ) {
        val availableWindowWidth = maxWidth.value
        if (ultra) {
            val paused = data.runtime.state == TimerState.PAUSED
            val darkDigits = transparent && windows.preferences.ultraMiniTone == UltraMiniTone.DarkDigits
            val digitColor = if (transparent && data.isDefaultLabel() && !data.runtime.type.isBreak) {
                if (darkDigits) Color(0xFF262727) else Color(0xFFE6E7E6)
            } else {
                focusTimerColor(data)
            }
            val digitHeight = maxHeight.value - if (paused) 20f else 8f
            val size = minOf(72f, digitHeight / 1.12f, (maxWidth.value - 10f) / 2.1f).coerceAtLeast(8f)
            val density = LocalDensity.current
            val glyphShadow = if (transparent) {
                with(density) { Shadow(if (darkDigits) Color.White.copy(alpha = 0.33f) else Color.Black.copy(alpha = 0.4f), Offset(0f, 1.dp.toPx()), 3.dp.toPx()) }
            } else {
                null
            }
            Box(Modifier.align(Alignment.Center).offset(y = if (paused) (-6).dp else 0.dp)) {
                TimerDigits(
                    app.services.timeProvider, data, settings.timerStyle, size, availableWindowWidth - 12f,
                    digitColor.copy(alpha = fade),
                    Modifier.onGloballyPositioned { digitBounds = it.boundsInRoot() }
                        .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)))
                        .semantics {
                            role = Role.Button
                            contentDescription = actions.toggleLabel
                            onClick { onToggle(); true }
                        }
                        .onKeyEvent {
                            if (it.type == KeyEventType.KeyUp && (it.key == Key.Enter || it.key == Key.Spacebar)) {
                                onToggle()
                                true
                            } else {
                                false
                            }
                        }.focusable(),
                    displaysContent = app.windowState.displaysContent,
                    lineHeight = 1.12f,
                    shadow = glyphShadow,
                )
            }
            if (paused) {
                val pauseMillis = desktopPauseMillis(data.runtime, app.services.timeProvider, app.windowState.displaysContent)
                PauseDurationText(
                    { pauseMillis.value },
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp),
                    compact = true,
                    fontSize = 10.sp,
                    color = if (transparent) {
                        if (darkDigits) Color(0xFF262727) else Color(0xFFE6E7E6)
                    } else MaterialTheme.colorScheme.onSurfaceVariant,
                    shadow = glyphShadow,
                )
            }
        } else {
            val timerWidth = maxWidth - 32.dp
            val wantedSize = timerWidth.value * 0.24f * windows.preferences.timerScalePercent.coerceIn(75, 125) / 100
            val fontSize = minOf(wantedSize, (maxHeight.value - 82f) / 1.33f, timerWidth.value / 3.1f, 96f)
                .coerceAtLeast(16f)
            FocusTimerFace(
                app.services.timer, app.services.timeProvider, data, actions.ready, settings.timerStyle,
                fontSize, (fontSize * 1.33f).dp,
                Modifier.align(Alignment.Center).offset(y = (-8).dp).width((fontSize * 3.4f).dp.coerceAtMost(timerWidth)),
                app.windowState.displaysContent, sideSlotHeight = 26.dp, actionSize = 22.dp,
                allowHoverActions = hovering,
                statusOffset = if (maxWidth < miniDefaultWidth.dp) 13.dp else 0.dp,
            )
            if (hovering || app.focusLabelPickerOpen) {
                val owner = windows.nativeBounds
                val workArea = remember(owner) { desktopWorkArea(owner) }
                val above = owner?.let { it.y - workArea.y } ?: 260f
                val below = owner?.let { workArea.y + workArea.height - it.y - it.height } ?: 0f
                val menuAbove = above >= 220f || above >= below
                Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp)) {
                    TimerLabel(
                        app, data, MaterialTheme.getLabelColor(data.label.label.colorIndex), 11, 18, 5.dp, 6.dp,
                        clearHeightAbove = ((if (menuAbove) above else below) - 7f).coerceIn(42f, 360f).dp,
                        pickerPlacement = if (menuAbove) LabelPickerPlacement.OutsideAboveCentered else LabelPickerPlacement.OutsideBelowCentered,
                        nativeAnchor = owner,
                    )
                }
            }
            FocusTimeline(app.services, settings.workdayStart, compact = true, miniature = true, minimal = true)
            if (hovering) {
                Row(
                    Modifier.align(Alignment.TopEnd).padding(end = 5.dp, top = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    MiniTool(desktopText("超 Mini 窗口"), FocusSymbol.Ultra) { windows.changeMode(FocusWindowMode.Ultra) }
                    MiniTool(
                        if (windows.preferences.miniAlwaysOnTop) desktopText("取消置顶") else desktopText("置顶"),
                        FocusSymbol.Pin, emphasized = windows.preferences.miniAlwaysOnTop,
                        action = { coroutine.launch { windows.togglePinned() } },
                    )
                    MiniTool(desktopText("恢复默认窗口大小"), FocusSymbol.Restore, action = windows::restoreDefaultSize)
                    MiniTool(desktopText("隐藏窗口，继续计时"), FocusSymbol.Close, action = windows::hideCompact)
                }
            }
        }
        if (hovering || ultra && hasFocus) ResizeGrip(ultra)
        if (windows.flashing && !transparent) Canvas(Modifier.fillMaxSize()) { drawRect(Color.White.copy(alpha = 0.32f)) }
    }
}

@Composable
private fun BoxScope.ResizeGrip(ultra: Boolean) {
    Canvas(
        Modifier.align(Alignment.BottomEnd).size(if (ultra) 9.dp else 15.dp)
            .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.SE_RESIZE_CURSOR))),
    ) {
        val color = Color(0xFF777777).copy(alpha = if (ultra) 0.7f else 1f)
        drawLine(color, Offset(size.width * 0.96f, size.height * 0.28f), Offset(size.width * 0.28f, size.height * 0.96f), 1.dp.toPx())
        drawLine(color, Offset(size.width * 0.96f, size.height * 0.60f), Offset(size.width * 0.60f, size.height * 0.96f), 1.dp.toPx())
    }
}

@Composable
private fun MiniTool(
    name: String,
    symbol: FocusSymbol,
    emphasized: Boolean = false,
    enabled: Boolean = true,
    action: () -> Unit,
) {
    val palette = LocalDesktopPalette.current
    FocusButton(
        name, symbol, Modifier.size(24.dp, 22.dp), RoundedCornerShape(5.dp),
        Color.Transparent, if (emphasized) palette.primary else palette.sub,
        palette.control, palette.ink, 14.dp, enabled = enabled, keyboardFocusOnly = true, action = action,
    )
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun ApplicationScope.UltraToolsWindow(app: DesktopAppScope, windows: FocusWindows) {
    var shown by remember { mutableStateOf(false) }
    val applicable = windows.mode == FocusWindowMode.Ultra && app.windowState.visible && !app.windowState.placement.isMinimized
    LaunchedEffect(applicable, windows.ultraHovered, windows.toolsHovered) {
        if (applicable && (windows.ultraHovered || windows.toolsHovered)) {
            shown = true
        } else {
            if (applicable) delay(180)
            shown = false
        }
    }
    val bounds = windows.nativeBounds
    if (!applicable || !shown || bounds == null) return
    val toolbarWidth = 144
    val toolbarHeight = 59
    val area = desktopWorkArea(bounds)
    val x = (bounds.x + (bounds.width - toolbarWidth) / 2)
        .coerceIn(area.x.toFloat(), (area.x + area.width - toolbarWidth).coerceAtLeast(area.x).toFloat())
    val below = bounds.y + bounds.height
    val above = below + toolbarHeight > area.y + area.height
    val y = if (above) {
        (bounds.y - toolbarHeight).coerceAtLeast(area.y.toFloat())
    } else {
        below
    }
    val state = rememberWindowState(position = WindowPosition(x.dp, y.dp), size = DpSize(toolbarWidth.dp, toolbarHeight.dp))
    LaunchedEffect(x, y) { state.position = WindowPosition(x.dp, y.dp) }
    val actions = focusTimerActions(app)
    val labels = listOf(actions.toggleLabel, desktopText("恢复 Mini 窗口"), desktopText("恢复默认窗口大小"))
    var hovered by remember { mutableStateOf<Int?>(null) }
    var hint by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(hovered) {
        hint = null
        val target = hovered ?: return@LaunchedEffect
        delay(500)
        hint = target
    }
    DisposableEffect(windows) { onDispose { windows.toolsHovered = false } }
    Window(
        onCloseRequest = { shown = false; windows.toolsHovered = false },
        title = desktopText("Goodtime-L · 超 Mini 操作"),
        state = state,
        undecorated = true,
        transparent = true,
        resizable = false,
        focusable = false,
        alwaysOnTop = app.windowState.alwaysOnTop,
    ) {
        Box(
            Modifier.fillMaxSize()
                .onPointerEvent(PointerEventType.Enter) { windows.toolsHovered = true }
                .onPointerEvent(PointerEventType.Exit) {
                    windows.toolsHovered = false
                    hovered = null
                },
        ) {
            val hoverTool: (Int, Boolean) -> Unit = { index, inside ->
                if (inside) hovered = index else if (hovered == index) hovered = null
            }
            Row(
                Modifier.align(if (above) Alignment.BottomCenter else Alignment.TopCenter)
                    .size(84.dp, 31.dp).clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF171D1A)).border(1.dp, Color(0xFF404944), RoundedCornerShape(6.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                UltraTool(labels[0], actions.toggleIcon, Color(0xFF89D6B8), actions.canToggle, { hoverTool(0, it) }, actions.toggle)
                UltraTool(labels[1], FocusSymbol.Ultra, onHover = { hoverTool(1, it) }) { windows.changeMode(FocusWindowMode.Mini) }
                UltraTool(labels[2], FocusSymbol.Restore, onHover = { hoverTool(2, it) }, action = windows::restoreDefaultSize)
            }
            hint?.let { index ->
                val shape = RoundedCornerShape(6.dp)
                FocusText(
                    labels[index], 11, Color(0xFFDEE4DF),
                    Modifier.align(if (above) Alignment.TopCenter else Alignment.BottomCenter)
                        .background(Color(0xFF171D1A), shape).border(1.dp, Color(0xFF404944), shape)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    line = 15,
                )
            }
        }
    }
}

@Composable
@OptIn(ExperimentalComposeUiApi::class)
private fun UltraTool(
    label: String,
    symbol: FocusSymbol,
    foreground: Color = Color(0xFFBFC9C3),
    enabled: Boolean = true,
    onHover: (Boolean) -> Unit,
    action: () -> Unit,
) {
    FocusButton(
        label, symbol, Modifier.size(24.dp, 23.dp)
            .onPointerEvent(PointerEventType.Enter) { onHover(true) }
            .onPointerEvent(PointerEventType.Exit) { onHover(false) }, RoundedCornerShape(4.dp),
        Color.Transparent, foreground, Color(0xFF303633), Color(0xFFDEE4DF), 14.dp,
        enabled = enabled, showTooltip = false, action = action,
    )
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun FullFocusWindow(scope: DesktopWindowScope, windows: FocusWindows) {
    val palette = LocalDesktopPalette.current
    var revealExit by remember { mutableStateOf(false) }
    FocusHomeReveal(Modifier.background(palette.focusBackground), keepLabelVisible = scope.app.focusLabelPickerOpen) {
        FocusFeature(scope, immersive = true)
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier.align(Alignment.TopStart).size(84.dp)
                    .onPointerEvent(PointerEventType.Enter) { revealExit = true }
                    .onPointerEvent(PointerEventType.Exit) { revealExit = false },
            ) {
                FocusButton(
                    desktopText("退出全屏"), FocusSymbol.ExitFull, Modifier.offset(10.dp, 10.dp).size(44.dp),
                    RoundedCornerShape(6.dp), if (revealExit) palette.control else Color.Transparent,
                    if (revealExit) palette.sub else Color.Transparent, palette.control, palette.ink, 19.dp,
                ) { windows.changeMode(FocusWindowMode.Standard) }
            }
            if (windows.flashing) Canvas(Modifier.fillMaxSize()) { drawRect(Color.White.copy(alpha = 0.32f)) }
        }
    }
}

@Composable
internal fun CompactLabelMenu(
    options: List<LabelPickerOption>,
    selectedKey: String,
    onSelect: (String?) -> Unit,
    onCreate: () -> Unit,
    onExpandedChange: (Boolean) -> Unit,
    anchor: @Composable (() -> Unit) -> Unit,
) {
    val palette = LocalDesktopPalette.current
    var expanded by remember { mutableStateOf(false) }
    Box {
        anchor {
            expanded = true
            onExpandedChange(true)
        }
        if (expanded) {
            DisposableEffect(Unit) {
                onDispose { onExpandedChange(false) }
            }
        }
        DropdownMenu(expanded, { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { FocusText(option.title, 13, if (option.key == selectedKey) palette.primary else palette.ink) },
                    onClick = { expanded = false; onSelect(option.key) },
                )
            }
            DropdownMenuItem(
                text = { FocusText(desktopText("＋ 新建标签"), 13, palette.primary) },
                onClick = { expanded = false; onCreate() },
            )
        }
    }
}

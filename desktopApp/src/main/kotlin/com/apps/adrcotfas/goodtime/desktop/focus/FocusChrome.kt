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

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.Canvas
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowScope
import com.apps.adrcotfas.goodtime.data.settings.DesktopShortcut
import com.apps.adrcotfas.goodtime.data.settings.DesktopShortcutAction
import com.apps.adrcotfas.goodtime.data.settings.DesktopWindowPreferences
import com.apps.adrcotfas.goodtime.desktop.desktopText
import com.apps.adrcotfas.goodtime.desktop.DesktopAppScope
import com.apps.adrcotfas.goodtime.desktop.globalShortcutLocalConflict
import com.apps.adrcotfas.goodtime.desktop.supportsGlobalShortcuts
import com.apps.adrcotfas.goodtime.desktop.WindowsGlobalShortcuts
import com.apps.adrcotfas.goodtime.desktop.DesktopPage
import com.apps.adrcotfas.goodtime.desktop.DesktopSyncStatus
import com.apps.adrcotfas.goodtime.desktop.DesktopWindowScope
import com.apps.adrcotfas.goodtime.desktop.LocalDesktopPalette
import com.apps.adrcotfas.goodtime.desktop.focusNavigationBackground
import com.apps.adrcotfas.goodtime.desktop.LocalDesktopRailWidth
import com.apps.adrcotfas.goodtime.platform.releaseDesktopFullscreenTopmost
import java.awt.KeyEventDispatcher
import java.awt.KeyboardFocusManager
import java.awt.event.KeyEvent as AwtKeyEvent
import java.awt.Cursor
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import com.apps.adrcotfas.goodtime.main.NavigationIcons
import goodtime_productivity.shared.generated.resources.Res
import goodtime_productivity.shared.generated.resources.ic_status_goodtime
import goodtime_productivity.shared.generated.resources.labels_title
import goodtime_productivity.shared.generated.resources.settings_title
import goodtime_productivity.shared.generated.resources.stats_focus
import goodtime_productivity.shared.generated.resources.stats_title
import goodtime_productivity.shared.generated.resources.stats_timeline
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val titleHeight = 40.dp
private val focusMenuRevealWidth = 40.dp
internal val LocalFocusLabelVisible = staticCompositionLocalOf { false }
private val chromeCorners = RoundedCornerShape(6.dp)
private val cssEase = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)
internal fun <T> panelTween(duration: Int = 190, delay: Int = 0) = tween<T>(duration, delay, cssEase)

@Stable
internal class FocusPanelState(private val hoverOverridesFocus: Boolean = false) {
    var open by mutableStateOf(false)
        private set
    var hovered by mutableStateOf(false)
        private set
    var focused by mutableStateOf(false)
        private set

    private var pointerDriven by mutableStateOf(false)
    val shouldStayOpen: Boolean get() = hovered || (focused && !pointerDriven)

    fun pointer(inside: Boolean) {
        if (hoverOverridesFocus) pointerDriven = true
        hovered = inside
        if (inside) open = true
    }

    fun focus(inside: Boolean) {
        focused = inside
        if (inside && !pointerDriven) open = true
        if (!inside && !hovered) pointerDriven = false
    }

    fun keyboard() {
        if (focused) {
            pointerDriven = false
            open = true
        }
    }

    fun dismiss() {
        open = false
    }
}

@Composable
internal fun rememberFocusPanel(hoverOverridesFocus: Boolean = false): FocusPanelState {
    val panel = remember(hoverOverridesFocus) { FocusPanelState(hoverOverridesFocus) }
    LaunchedEffect(panel.shouldStayOpen) {
        if (!panel.shouldStayOpen) {
            delay(180)
            panel.dismiss()
        }
    }
    return panel
}

@OptIn(ExperimentalComposeUiApi::class)
internal fun Modifier.focusPanel(panel: FocusPanelState): Modifier =
    onPointerEvent(PointerEventType.Enter) { panel.pointer(true) }
        .onPointerEvent(PointerEventType.Exit) { panel.pointer(false) }
        .onPreviewKeyEvent {
            if (it.key == Key.Escape && it.type == KeyEventType.KeyDown && panel.open) {
                panel.dismiss()
                true
            } else {
                if (it.type == KeyEventType.KeyDown) panel.keyboard()
                false
            }
        }
        .onFocusChanged { panel.focus(it.hasFocus) }
        .focusGroup()

@Composable
private fun FocusShortcutBindings(scope: DesktopWindowScope) {
    val app = scope.app
    val window = scope.nativeWindow
    val windows = focusWindows(app)
    val timerActions by rememberUpdatedState(focusTimerActions(app))
    val preferences by app.services.windowSettings.settings.collectAsState(DesktopWindowPreferences())
    val shortcuts by rememberUpdatedState(preferences)
    DisposableEffect(window, windows) {
        val keyboard = KeyboardFocusManager.getCurrentKeyboardFocusManager()
        val dispatcher = KeyEventDispatcher { event ->
            if (keyboard.focusedWindow !== window || event.id != AwtKeyEvent.KEY_RELEASED ||
                app.focusLabelPickerOpen || app.editingDesktopShortcut ||
                keyboard.focusOwner?.inputMethodRequests != null
            ) return@KeyEventDispatcher false
            // A title-bar click can leave the native canvas focused without a Compose focus target.
            val shortcut = DesktopShortcut(event.keyCode, event.isControlDown, event.isAltDown, event.isShiftDown, event.isMetaDown)
            if (event.keyCode == AwtKeyEvent.VK_ESCAPE && event.modifiersEx == 0) {
                app.finishedCardAction?.let { close ->
                    close(false)
                    return@KeyEventDispatcher true
                }
            }
            if (shortcut in app.globalShortcutStatus.value.registered.values) return@KeyEventDispatcher false
            val action = DesktopShortcutAction.entries.firstOrNull { shortcuts.shortcut(it) == shortcut }
                ?: return@KeyEventDispatcher false
            executeFocusShortcut(app, windows, timerActions, action, global = false)
        }
        keyboard.addKeyEventDispatcher(dispatcher)
        onDispose { keyboard.removeKeyEventDispatcher(dispatcher) }
    }
}

@Composable
internal fun GlobalFocusShortcutBindings(app: DesktopAppScope, windows: FocusWindows) {
    if (!supportsGlobalShortcuts) return
    val timerActions by rememberUpdatedState(focusTimerActions(app))
    val service = remember(app, windows) {
        WindowsGlobalShortcuts(app.globalShortcutStatus) { action ->
            if (!app.editingDesktopShortcut) executeFocusShortcut(app, windows, timerActions, action, global = true)
        }
    }
    DisposableEffect(service) { onDispose { service.close() } }
    LaunchedEffect(service) {
        combine(app.services.windowSettings.settings, snapshotFlow { app.editingDesktopShortcut }) { preferences, editing ->
            if (editing || !preferences.globalShortcutsEnabled) emptyMap()
            else DesktopShortcutAction.entries
                .filter { preferences.globalShortcutLocalConflict(it) == null }
                .associateWith(preferences::globalShortcut)
        }.collect(service::setBindings)
    }
}

private fun executeFocusShortcut(
    app: DesktopAppScope,
    windows: FocusWindows,
    timer: FocusTimerActions,
    action: DesktopShortcutAction,
    global: Boolean,
): Boolean {
    val mode = windows.mode
    if (global && action != DesktopShortcutAction.ToggleTimer) windows.restoreFromTray()
    when (action) {
        DesktopShortcutAction.ToggleMini ->
            windows.changeMode(if (windows.compact) FocusWindowMode.Standard else FocusWindowMode.Mini)
        DesktopShortcutAction.ToggleFull ->
            windows.changeMode(if (mode == FocusWindowMode.Full) FocusWindowMode.Standard else FocusWindowMode.Full)
        DesktopShortcutAction.ToggleTimer -> {
            if (!timer.canToggle || !global && mode == FocusWindowMode.Standard && app.navigator.page != DesktopPage.Focus) {
                return false
            }
            app.finishedCardAction?.let { it(true) } ?: timer.toggle()
        }
        DesktopShortcutAction.RestoreStandard -> {
            if (mode != FocusWindowMode.Standard) windows.changeMode(FocusWindowMode.Standard)
            else if (!global) return false
        }
    }
    return true
}

@Composable
internal fun FocusChrome(scope: DesktopWindowScope, content: @Composable () -> Unit) {
    FocusShortcutBindings(scope)
    val palette = LocalDesktopPalette.current
    val page = scope.app.navigator.page
    val background = if (page == DesktopPage.Focus) palette.focusBackground else palette.background

    val windows = focusWindows(scope.app)
    val mode = windows.mode
    val peer = scope.nativeWindow
    val requester = remember(peer) { FocusRequester() }
    val visible = scope.app.windowState.visible
    LaunchedEffect(peer, mode, visible) {
        if (!visible) return@LaunchedEffect
        requester.requestFocus()
        if (mode == FocusWindowMode.Standard) {
            delay(160)
            if (!scope.app.windowState.alwaysOnTop) releaseDesktopFullscreenTopmost(peer)
        }
    }

    DisposableEffect(peer) {
        windows.attach(peer)
        val listener = object : ComponentAdapter() {
            override fun componentMoved(event: ComponentEvent?) = windows.onBoundsChanged(peer)

            override fun componentResized(event: ComponentEvent?) = windows.onBoundsChanged(peer)
        }
        val focusListener = object : WindowAdapter() {
            override fun windowGainedFocus(event: WindowEvent?) = windows.onNativeFocusChanged()
            override fun windowLostFocus(event: WindowEvent?) = windows.onNativeFocusChanged()
        }
        peer.addComponentListener(listener)
        peer.addWindowFocusListener(focusListener)
        onDispose {
            peer.removeComponentListener(listener)
            peer.removeWindowFocusListener(focusListener)
            windows.detach(peer)
        }
    }
    SideEffect { windows.applyMinimumSize(peer) }
    LaunchedEffect(peer, mode, visible) {
        if (visible) configureDesktopWindowOutline(peer, mode)
    }
    LaunchedEffect(windows.nativeBounds?.width, windows.nativeBounds?.height, mode) {
        delay(220)
        windows.settleNativeResize()
    }

    Box(Modifier.fillMaxSize().focusRequester(requester).focusable()) {
        when (mode) {
            FocusWindowMode.Standard -> StandardFocusChrome(scope, windows, background, content)
            FocusWindowMode.Mini, FocusWindowMode.Ultra -> CompactFocusWindow(scope, windows)
            FocusWindowMode.Full -> FullFocusWindow(scope, windows)
        }
        if (mode != FocusWindowMode.Full && (page == DesktopPage.Focus || windows.compact) && scope.app.windowState.placement.placement == WindowPlacement.Floating) {
            FocusResizeCorner(peer, windows, Modifier.align(Alignment.BottomEnd))
        }
        if (windows.flashing && mode == FocusWindowMode.Standard) {
            Canvas(Modifier.fillMaxSize()) { drawRect(Color.White.copy(alpha = 0.32f)) }
        }
    }
}

@Composable
private fun FocusResizeCorner(peer: androidx.compose.ui.awt.ComposeWindow, windows: FocusWindows, modifier: Modifier) {
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Box(
        modifier.size(17.dp)
            .onGloballyPositioned { coordinates = it }
            .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.SE_RESIZE_CURSOR)))
            .pointerInput(peer, windows) {
                fun screenPoint(position: Offset): Offset? {
                    val location = coordinates?.takeIf { it.isAttached }?.localToWindow(position) ?: return null
                    return Offset(peer.x + location.x.toDp().value, peer.y + location.y.toDp().value)
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (!currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
                    val origin = windows.nativeBounds ?: return@awaitEachGesture
                    val start = screenPoint(down.position) ?: return@awaitEachGesture
                    down.consume()
                    windows.setGestureResizing(true)
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                            if (!change.pressed) break
                            val point = screenPoint(change.position) ?: break
                            val delta = point - start
                            windows.resizeFocus(origin, delta.x, delta.y)
                        }
                    } finally {
                        windows.setGestureResizing(false)
                    }
                }
            },
    )
}

@Composable
private fun StandardFocusChrome(
    scope: DesktopWindowScope,
    windows: FocusWindows,
    background: Color,
    content: @Composable () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxWidth <= 820.dp
        val railWidth = if (compact) 54.dp else 64.dp
        val minimal = scope.app.navigator.page == DesktopPage.Focus
        Column(Modifier.fillMaxSize().background(background)) {
            FocusTitleBar(scope, windows)
            Box(Modifier.fillMaxSize().clipToBounds()) {
                CompositionLocalProvider(LocalDesktopRailWidth provides railWidth) {
                    if (minimal) {
                        FocusHomeReveal(keepLabelVisible = scope.app.focusLabelPickerOpen) { showHomeControls ->
                            content()
                            FocusMenu(scope, railWidth, compact, background, true, showHomeControls)
                        }
                    } else {
                        content()
                        FocusMenu(scope, railWidth, compact, background, false, false)
                    }
                }
            }
        }
    }
}

@Composable
internal fun FocusHomeReveal(
    modifier: Modifier = Modifier,
    keepLabelVisible: Boolean = false,
    content: @Composable (Boolean) -> Unit,
) {
    var revealRequest by remember { mutableIntStateOf(0) }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(revealRequest) {
        if (revealRequest != 0) {
            delay(3_800)
            visible = false
        }
    }
    Box(modifier.fillMaxSize()) {
        Box(Modifier.matchParentSize().pointerInput(Unit) {
            detectTapGestures {
                visible = true
                revealRequest++
            }
        })
        CompositionLocalProvider(LocalFocusLabelVisible provides (visible || keepLabelVisible)) { content(visible) }
    }
}

@Composable
private fun FocusTitleBar(scope: DesktopWindowScope, windows: FocusWindows) {
    val palette = LocalDesktopPalette.current
    val window = scope.nativeWindow
    val state = scope.app.windowState.placement
    val coroutine = rememberCoroutineScope()
    val maximized = state.placement == WindowPlacement.Maximized
    val changeMaximized = {
        state.placement = if (state.placement == WindowPlacement.Maximized) WindowPlacement.Floating else WindowPlacement.Maximized
    }
    val dragScope = remember(window) {
        object : WindowScope {
            override val window = scope.nativeWindow
        }
    }
    Box(Modifier.fillMaxWidth().height(titleHeight)) {
        Row(
            Modifier.fillMaxSize().padding(start = 16.dp, end = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            with(dragScope) {
                WindowDraggableArea(
                    Modifier.weight(1f).fillMaxHeight().pointerInput(state) {
                        detectTapGestures(onDoubleTap = { changeMaximized() })
                    },
                ) {
                    Row(
                        Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Image(
                            painter = androidx.compose.ui.res.painterResource("goodtime-launcher.png"),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        FocusText("Goodtime-L", 12, palette.ink, line = 18, spacing = 0.1f)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                if (scope.app.navigator.page == DesktopPage.Focus && windows.canRestoreDefaultSize) {
                    TitleButton(desktopText("恢复默认窗口大小"), FocusSymbol.Reset, 40.dp, 16.dp, action = windows::restoreDefaultSize)
                }
                val pinned = windows.preferences.standardAlwaysOnTop
                TitleButton(desktopText("窗口置顶"), if (pinned) FocusSymbol.Pinned else FocusSymbol.Pin, 40.dp, 16.dp, checked = pinned) {
                    coroutine.launch { windows.toggleStandardPinned() }
                }
                TitleButton(desktopText("迷你窗口"), FocusSymbol.Mini, 40.dp, 16.dp) { windows.changeMode(FocusWindowMode.Mini) }
                TitleButton(desktopText("全屏专注模式"), FocusSymbol.Full, 40.dp, 16.dp) { windows.changeMode(FocusWindowMode.Full) }
                TitleButton(desktopText("最小化"), FocusSymbol.Minimize, 36.dp, 12.dp) { state.isMinimized = true }
                TitleButton(
                    if (maximized) desktopText("恢复窗口") else desktopText("最大化"),
                    if (maximized) FocusSymbol.Restore else FocusSymbol.Maximize,
                    36.dp,
                    12.dp,
                    action = changeMaximized,
                )
                TitleButton(desktopText("关闭"), FocusSymbol.Close, 36.dp, 12.dp, action = scope.app::requestClose)
            }
        }
    }
}

@Composable
private fun TitleButton(
    name: String,
    symbol: FocusSymbol,
    width: Dp,
    size: Dp,
    enabled: Boolean = true,
    checked: Boolean? = null,
    action: () -> Unit,
) {
    val palette = LocalDesktopPalette.current
    val systemButton = width == 36.dp
    FocusButton(
        name, symbol, Modifier.size(width, 32.dp), chromeCorners,
        background = Color.Transparent,
        foreground = if (checked == true) palette.primary else palette.sub.copy(alpha = if (systemButton) 0.65f else 1f),
        hoverBackground = palette.control,
        hoverForeground = palette.ink,
        iconSize = size,
        enabled = enabled,
        keyboardFocusOnly = true,
        checked = checked,
        action = action,
    )
}

private data class DesktopMenuItem(val page: DesktopPage, val text: String)

@Composable
private fun DesktopMenuIcon(page: DesktopPage, tint: Color) {
    when (page) {
        DesktopPage.Focus -> Image(
            painterResource(Res.drawable.ic_status_goodtime), null, Modifier.size(20.dp),
            colorFilter = ColorFilter.tint(tint),
        )
        DesktopPage.Statistics -> Icon(NavigationIcons.statistics, null, Modifier.size(20.dp), tint)
        DesktopPage.Management -> Icon(NavigationIcons.labels, null, Modifier.size(20.dp), tint)
        DesktopPage.Settings -> Icon(NavigationIcons.settings, null, Modifier.size(20.dp), tint)
        DesktopPage.History -> FocusIcon(FocusSymbol.History, tint)
        DesktopPage.Sync -> FocusIcon(FocusSymbol.Sync, tint)
    }
}

@Composable
private fun BoxScope.FocusMenu(
    scope: DesktopWindowScope,
    rail: Dp,
    compact: Boolean,
    background: Color,
    minimal: Boolean,
    showHomeControls: Boolean,
) {
    val panel = rememberFocusPanel(hoverOverridesFocus = true)
    val primaryMenu = listOf(
        DesktopMenuItem(DesktopPage.Focus, stringResource(Res.string.stats_focus)),
        DesktopMenuItem(DesktopPage.Statistics, stringResource(Res.string.stats_title)),
        DesktopMenuItem(DesktopPage.History, stringResource(Res.string.stats_timeline)),
        DesktopMenuItem(DesktopPage.Management, stringResource(Res.string.labels_title)),
        DesktopMenuItem(DesktopPage.Sync, desktopText("设备同步")),
    )
    val settingsMenu = DesktopMenuItem(DesktopPage.Settings, stringResource(Res.string.settings_title))
    val expandedWidth = if (compact) 170.dp else 192.dp
    val selectedPage = scope.app.navigator.page
    val settingsPage = selectedPage == DesktopPage.Settings
    val connection = if (minimal || settingsPage) scope.app.services.syncConnection.status.collectAsState().value else null
    val navigate: (DesktopPage) -> Unit = {
        scope.app.navigator.navigate(it)
        panel.dismiss()
    }
    val items: @Composable (Modifier, Dp, Float) -> Unit = { modifier, itemWidth, labelOpacity ->
        Column(
            modifier.padding(start = 8.dp, top = 16.dp, end = 8.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            primaryMenu.forEach { item ->
                MenuItem(
                    item, selectedPage == item.page, itemWidth, labelOpacity, navigate,
                    connection = if (item.page == DesktopPage.Sync) connection else null,
                )
            }
            Spacer(Modifier.weight(1f))
            MenuItem(settingsMenu, settingsPage, itemWidth, labelOpacity, navigate)
        }
    }

    if (minimal) {
        val open = panel.open || showHomeControls
        val reveal = animateFloatAsState(if (open) 1f else 0f, panelTween())
        val width = focusMenuRevealWidth + (expandedWidth - focusMenuRevealWidth) * reveal.value
        Box(
            Modifier.align(Alignment.CenterStart).width(width).fillMaxHeight().clipToBounds().focusPanel(panel),
        ) {
            if (open || reveal.value > 0f) {
                // Clip the fixed-width items and fade the labels and icons together.
                items(
                    Modifier.wrapContentWidth(Alignment.Start, unbounded = true).width(expandedWidth).fillMaxHeight()
                        .graphicsLayer { alpha = reveal.value },
                    expandedWidth - 17.dp,
                    1f,
                )
            }
        }
        return
    }

    val width by animateDpAsState(if (panel.open) expandedWidth else rail, panelTween())
    val labelOpacity by animateFloatAsState(
        if (panel.open) 1f else 0f,
        panelTween(120, if (panel.open) 50 else 0),
    )
    val itemWidth by animateDpAsState(if (panel.open) expandedWidth - 17.dp else 47.dp, panelTween())
    Box(
        Modifier.align(Alignment.CenterStart).width(width).fillMaxHeight().clipToBounds()
            .background(background).focusPanel(panel),
    ) {
        items(Modifier.align(Alignment.TopStart).fillMaxSize(), itemWidth, labelOpacity)
    }
}

@Composable
private fun MenuItem(
    item: DesktopMenuItem,
    active: Boolean,
    width: Dp,
    labelOpacity: Float,
    navigate: (DesktopPage) -> Unit,
    connection: DesktopSyncStatus? = null,
) {
    val palette = LocalDesktopPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val background = palette.focusNavigationBackground(active, hovered)
    Box(
        Modifier.wrapContentWidth(Alignment.Start, unbounded = true).width(width).height(44.dp)
            .clip(chromeCorners).background(background)
            .then(if (focused) Modifier.border(1.dp, palette.primary, chromeCorners) else Modifier)
            .hoverable(interaction)
            .clickable(interaction, indication = null, role = Role.Button) { navigate(item.page) }
            .semantics {
                contentDescription = item.text
                selected = active
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.offset(x = 13.dp).wrapContentWidth(Alignment.Start, unbounded = true).width(150.dp), contentAlignment = Alignment.CenterStart) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                DesktopMenuIcon(item.page, if (active) palette.primary else if (hovered) palette.ink else palette.sub)
                FocusText(item.text, 13, if (active || hovered) palette.ink else palette.sub, Modifier.alpha(labelOpacity), line = 19)
            }
        }
        if (connection != null && labelOpacity > 0f && width >= 126.dp) {
            val connected = connection == DesktopSyncStatus.Connected
            Spacer(
                Modifier.align(Alignment.CenterEnd).padding(end = 12.dp).size(6.dp).alpha(labelOpacity)
                    .background(if (connected) palette.primary else palette.error, CircleShape)
                    .semantics { contentDescription = if (connected) desktopText("设备已连接") else desktopText("设备未连接") },
            )
        }
    }
}

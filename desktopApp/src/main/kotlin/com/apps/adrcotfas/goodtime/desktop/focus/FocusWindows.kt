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

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import com.apps.adrcotfas.goodtime.bl.Event
import com.apps.adrcotfas.goodtime.data.settings.DesktopTimerWindowSwitch
import com.apps.adrcotfas.goodtime.data.settings.DesktopWindowBounds
import com.apps.adrcotfas.goodtime.data.settings.DesktopWindowPreferences
import com.apps.adrcotfas.goodtime.data.settings.UltraMiniStyle
import com.apps.adrcotfas.goodtime.desktop.DesktopAppScope
import com.apps.adrcotfas.goodtime.desktop.DesktopDecoration
import com.apps.adrcotfas.goodtime.desktop.DesktopPage
import com.sun.jna.Platform
import java.awt.Dimension
import java.awt.GraphicsConfiguration
import java.awt.GraphicsDevice
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.Toolkit
import java.util.IdentityHashMap
import javax.swing.SwingUtilities
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class FocusWindowMode { Standard, Mini, Ultra, Full }

internal class TimerWindowTransition {
    private var stayStandardOnAutoStart = false

    fun update(
        event: Event,
        preference: DesktopTimerWindowSwitch,
        mode: FocusWindowMode,
        visible: Boolean,
    ): FocusWindowMode? = when (event) {
        is Event.Finished -> {
            val restore = restoreCompactWindow(mode)
            stayStandardOnAutoStart = restore != null && event.autostartNextSession
            restore
        }
        Event.Reset -> {
            stayStandardOnAutoStart = false
            restoreCompactWindow(mode)
        }
        is Event.Start -> start(event, preference, visible)
        else -> null
    }

    private fun start(event: Event.Start, preference: DesktopTimerWindowSwitch, visible: Boolean): FocusWindowMode? {
        val stayStandard = stayStandardOnAutoStart && event.autoStarted
        stayStandardOnAutoStart = false
        val resumed = event.runtimeState.lastStartTime != event.runtimeState.startTime
        if (stayStandard || resumed || !visible) return null
        return when (preference) {
            DesktopTimerWindowSwitch.Off -> null
            DesktopTimerWindowSwitch.Mini -> FocusWindowMode.Mini
            DesktopTimerWindowSwitch.UltraMini -> FocusWindowMode.Ultra
        }
    }

    private fun restoreCompactWindow(mode: FocusWindowMode): FocusWindowMode? =
        FocusWindowMode.Standard.takeIf { mode == FocusWindowMode.Mini || mode == FocusWindowMode.Ultra }
}

internal const val standardDefaultWidth = 1120
internal const val standardDefaultHeight = 690
internal const val miniDefaultWidth = 280
internal const val miniDefaultHeight = 160
internal const val ultraMinWidth = 108
internal const val ultraMinHeight = 56
private const val dataPageMinWidth = 340
private const val dataPageMinHeight = 435

internal fun focusModeForSize(width: Float, height: Float): FocusWindowMode = when {
    width < 244 || height < 143 -> FocusWindowMode.Ultra
    width < 420 || height < 260 -> FocusWindowMode.Mini
    else -> FocusWindowMode.Standard
}

// Main composes the application and window as siblings. Both resolve the same controller
// for the lifetime of their app scope, including when Compose replaces the native peer.
private val appWindows = IdentityHashMap<DesktopAppScope, FocusWindows>()
internal fun focusWindows(app: DesktopAppScope): FocusWindows =
    appWindows.getOrPut(app) { FocusWindows(app) }

@Stable
internal class FocusWindows(private val app: DesktopAppScope) {
    private val state = app.windowState
    private val placement = state.placement
    private var window: ComposeWindow? = null
    private var initialSettings by mutableStateOf(true)
    private var standard: DesktopWindowBounds? = null
    private var mini: DesktopWindowBounds? = null
    private var standardPlacement = WindowPlacement.Floating
    private var transparencySupported = GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice
        .isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT)
    private var resizing by mutableStateOf(false)
    private var fittingStartupBounds = false
    private val timerWindowTransition = TimerWindowTransition()

    var mode by mutableStateOf(FocusWindowMode.Standard)
        private set
    val compact get() = mode == FocusWindowMode.Mini || mode == FocusWindowMode.Ultra
    val canRestoreDefaultSize: Boolean
        get() {
            if (placement.placement != WindowPlacement.Floating) return true
            val size = placement.size
            val defaults = defaultStandardBounds(desktopWorkArea(nativeBounds))
            return abs(size.width.value - defaults.width) >= 1f || abs(size.height.value - defaults.height) >= 1f
        }
    var preferences by mutableStateOf(DesktopWindowPreferences())
        private set
    var nativeBounds by mutableStateOf<DesktopWindowBounds?>(null)
        private set
    var ultraHovered by mutableStateOf(false)
    var toolsHovered by mutableStateOf(false)
    var trayAvailable by mutableStateOf(false)
        private set
    var flashing by mutableStateOf(false)
    val transparentUltra get() = mode == FocusWindowMode.Ultra &&
        preferences.ultraMiniStyle == UltraMiniStyle.Transparent && transparencySupported

    fun updatePreferences(value: DesktopWindowPreferences) {
        val previous = preferences
        preferences = value
        if (initialSettings) {
            initialSettings = false
            if (value.rememberWindow) {
                standard = value.standardBounds
                mini = value.miniBounds?.takeIf { it.isMiniSize() && !it.isLegacyClampedMini() }
                standard?.let {
                    fittingStartupBounds = true
                    applyBounds(fit(it, desktopWorkArea(it)))
                    fittingStartupBounds = false
                }
            }
        }
        if (previous.rememberWindow && !value.rememberWindow) {
            mini = null
        }
        syncWindowFlags()
    }

    fun updateTrayAvailability(available: Boolean) {
        trayAvailable = available
        syncWindowFlags()
        if (!available && !state.visible) {
            restoreFromTray()
        }
    }

    fun attach(peer: ComposeWindow) {
        window = peer
        onBoundsChanged(peer)
    }

    fun applyMinimumSize(peer: ComposeWindow) {
        if (mode == FocusWindowMode.Full) return
        val minimum = if (compact || app.navigator.page == DesktopPage.Focus) {
            Dimension(ultraMinWidth, ultraMinHeight)
        } else {
            Dimension(dataPageMinWidth, dataPageMinHeight)
        }
        if (peer.minimumSize != minimum) peer.minimumSize = minimum
    }

    fun detach(peer: ComposeWindow) {
        if (window === peer) window = null
    }

    fun onBoundsChanged(peer: ComposeWindow) {
        if (window !== peer || !peer.isDisplayable || peer.width <= 0 || peer.height <= 0) return
        val bounds = peer.bounds
        val previous = nativeBounds
        val current = DesktopWindowBounds(bounds.x.toFloat(), bounds.y.toFloat(), bounds.width.toFloat(), bounds.height.toFloat())
        nativeBounds = current
        if (previous != null && (previous.width != current.width || previous.height != current.height) &&
            placement.placement == WindowPlacement.Floating && !placement.isMinimized && !fittingStartupBounds &&
            (compact || mode == FocusWindowMode.Standard && app.navigator.page == DesktopPage.Focus)
        ) {
            val target = focusModeForSize(current.width, current.height)
            if (target != mode) {
                if (mode == FocusWindowMode.Standard && focusModeForSize(previous.width, previous.height) == FocusWindowMode.Standard) {
                    standard = previous
                    standardPlacement = WindowPlacement.Floating
                }
                if (mode == FocusWindowMode.Mini && focusModeForSize(previous.width, previous.height) == FocusWindowMode.Mini) mini = previous
                updateMode(target, syncFlags = false)
            }
        }
        // Consult the hardware of the current monitor when choosing the next native peer.
        if (!compact) {
            transparencySupported = peer.graphicsConfiguration.device
                .isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT)
        }
    }

    fun changeMode(target: FocusWindowMode) {
        if (mode == target) return
        val previous = mode
        val current = floatingBounds()
        if (previous == FocusWindowMode.Standard) {
            standardPlacement = placement.placement
            if (current != null) standard = current
        } else if (previous == FocusWindowMode.Mini && current != null) {
            mini = current
        }
        val area = desktopWorkArea(nativeBounds)
        updateMode(target)
        // AWT applies the existing minimum synchronously when the next bounds are requested.
        window?.let(::applyMinimumSize)
        when (target) {
            FocusWindowMode.Full -> {
                if (Platform.isWindows()) {
                    // An ordinary borderless window can restore bounds even after Alt+Tab.
                    val screen = desktopDisplay(nativeBounds).bounds
                    applyPlacement(WindowPlacement.Floating)
                    applyBounds(DesktopWindowBounds(
                        screen.x.toFloat(), screen.y.toFloat(), screen.width.toFloat(), screen.height.toFloat(),
                    ))
                } else {
                    applyPlacement(WindowPlacement.Fullscreen)
                }
            }
            FocusWindowMode.Standard -> {
                applyPlacement(WindowPlacement.Floating)
                val bounds = standard ?: defaultStandardBounds(area)
                applyBounds(fit(bounds, desktopWorkArea(bounds)))
                applyPlacement(standardPlacement)
            }
            FocusWindowMode.Mini -> {
                val saved = mini?.takeIf {
                    preferences.rememberWindow && previous != FocusWindowMode.Ultra && it.isMiniSize()
                }
                val bounds = saved ?: if (previous == FocusWindowMode.Ultra && current != null) {
                    anchoredSize(current, miniDefaultWidth, miniDefaultHeight)
                } else {
                    DesktopWindowBounds(
                        (area.x + area.width - miniDefaultWidth - 24).toFloat(),
                        (area.y + area.height - miniDefaultHeight - 24).toFloat(),
                        miniDefaultWidth.toFloat(), miniDefaultHeight.toFloat(),
                    )
                }
                applyPlacement(WindowPlacement.Floating)
                applyBounds(fit(bounds, area))
            }
            FocusWindowMode.Ultra -> {
                val bounds = current ?: nativeBounds ?: defaultStandardBounds(area)
                applyPlacement(WindowPlacement.Floating)
                applyBounds(fit(anchoredSize(bounds, ultraMinWidth, ultraMinHeight), area))
            }
        }
    }

    fun onTimerEvent(event: Event) {
        timerWindowTransition.update(event, preferences.timerWindowSwitch, mode, state.displaysContent)?.let(::changeMode)
    }

    fun restoreDefaultSize() {
        if (mode == FocusWindowMode.Mini) {
            floatingBounds()?.takeIf { it.isMiniSize() }?.let { mini = it }
        }
        val bounds = defaultStandardBounds(desktopWorkArea(nativeBounds))
        standard = bounds
        standardPlacement = WindowPlacement.Floating
        updateMode(FocusWindowMode.Standard)
        applyPlacement(WindowPlacement.Floating)
        applyBounds(bounds)
    }

    private fun updateMode(target: FocusWindowMode, syncFlags: Boolean = true) {
        mode = target
        if (target != FocusWindowMode.Ultra) {
            ultraHovered = false
            toolsHovered = false
        }
        if (syncFlags) syncWindowFlags()
    }

    fun onNativeFocusChanged() {
        if (mode == FocusWindowMode.Full && Platform.isWindows()) syncWindowFlags()
    }

    private fun syncWindowFlags() {
        state.closeToTray = trayAvailable && preferences.closeToTray
        state.alwaysOnTop = when (mode) {
            FocusWindowMode.Standard -> preferences.standardAlwaysOnTop
            FocusWindowMode.Mini, FocusWindowMode.Ultra -> preferences.miniAlwaysOnTop
            FocusWindowMode.Full -> Platform.isWindows() && window?.isFocused == true
        }
        state.decoration = if (compact && preferences.ultraMiniStyle == UltraMiniStyle.Transparent && transparencySupported) {
            // Keep the same peer when resizing across the Mini / Ultra threshold.
            DesktopDecoration.Transparent
        } else {
            DesktopDecoration.Frameless
        }
    }

    suspend fun togglePinned() {
        app.services.windowSettings.update { it.copy(miniAlwaysOnTop = !it.miniAlwaysOnTop) }
    }

    suspend fun toggleStandardPinned() {
        app.services.windowSettings.update { it.copy(standardAlwaysOnTop = !it.standardAlwaysOnTop) }
    }

    fun hideCompact() {
        if (trayAvailable) {
            state.visible = false
        } else {
            placement.isMinimized = true
        }
        ultraHovered = false
        toolsHovered = false
    }

    fun restoreFromTray() {
        state.visible = true
        placement.isMinimized = false
        SwingUtilities.invokeLater { window?.apply { toFront(); requestFocus() } }
    }

    fun setGestureResizing(value: Boolean) {
        resizing = value
        if (!value) syncWindowFlags()
    }

    fun moveCompact(x: Float, y: Float) {
        val current = floatingBounds() ?: return
        val requested = current.copy(x = x, y = y)
        val constrained = fit(requested, desktopWorkArea(requested))
        placement.position = WindowPosition(constrained.x.dp, constrained.y.dp)
    }

    fun resizeFocus(origin: DesktopWindowBounds, deltaX: Float, deltaY: Float) {
        val area = desktopWorkArea(origin)
        val width = (origin.width + deltaX).coerceIn(ultraMinWidth.toFloat(), (area.x + area.width - origin.x).coerceAtLeast(ultraMinWidth.toFloat()))
        val height = (origin.height + deltaY).coerceIn(ultraMinHeight.toFloat(), (area.y + area.height - origin.y).coerceAtLeast(ultraMinHeight.toFloat()))
        applyBounds(origin.copy(width = width, height = height))
    }

    fun settleNativeResize() {
        if (!resizing) syncWindowFlags()
    }

    fun boundsToRemember(): Pair<FocusWindowMode, DesktopWindowBounds>? {
        if (initialSettings || !preferences.rememberWindow || placement.placement != WindowPlacement.Floating || resizing ||
            mode == FocusWindowMode.Ultra || mode == FocusWindowMode.Full
        ) return null
        val size = placement.size
        val position = placement.position
        if (!position.isSpecified || !size.width.value.isFinite() || !size.height.value.isFinite()) return null
        val bounds = DesktopWindowBounds(position.x.value, position.y.value, size.width.value, size.height.value)
        if (mode == FocusWindowMode.Mini && !bounds.isMiniSize()) return null
        return mode to bounds
    }

    private fun floatingBounds(): DesktopWindowBounds? =
        nativeBounds.takeIf { placement.placement == WindowPlacement.Floating }

    private fun applyPlacement(target: WindowPlacement) {
        placement.placement = target
        val peer = window ?: return
        val compatible = (peer.background.alpha < 255) == (state.decoration == DesktopDecoration.Transparent)
        if (compatible && peer.isDisplayable && peer.placement != target) {
            peer.placement = target
        }
    }

    private fun applyBounds(bounds: DesktopWindowBounds) {
        placement.position = WindowPosition(bounds.x.dp, bounds.y.dp)
        placement.size = DpSize(bounds.width.dp, bounds.height.dp)
        val peer = window ?: return
        if (peer.placement == WindowPlacement.Floating) {
            // Apply geometry before AWT publishes move/resize events caused by the mode's minimum size.
            peer.setBounds(bounds.x.roundToInt(), bounds.y.roundToInt(), bounds.width.roundToInt(), bounds.height.roundToInt())
        }
    }

    private fun anchoredSize(bounds: DesktopWindowBounds, width: Int, height: Int) = bounds.copy(
        x = bounds.x + bounds.width - width, y = bounds.y + bounds.height - height,
        width = width.toFloat(), height = height.toFloat(),
    )

    private fun defaultStandardBounds(area: Rectangle): DesktopWindowBounds {
        val width = minOf(standardDefaultWidth, area.width)
        val height = minOf(standardDefaultHeight, area.height)
        return DesktopWindowBounds(area.x + (area.width - width) / 2f, area.y + (area.height - height) / 2f, width.toFloat(), height.toFloat())
    }

    private fun fit(bounds: DesktopWindowBounds, area: Rectangle): DesktopWindowBounds {
        val width = bounds.width.coerceIn(ultraMinWidth.toFloat(), area.width.coerceAtLeast(ultraMinWidth).toFloat())
        val height = bounds.height.coerceIn(ultraMinHeight.toFloat(), area.height.coerceAtLeast(ultraMinHeight).toFloat())
        return DesktopWindowBounds(
            bounds.x.coerceIn(area.x.toFloat(), (area.x + area.width - width).coerceAtLeast(area.x.toFloat())),
            bounds.y.coerceIn(area.y.toFloat(), (area.y + area.height - height).coerceAtLeast(area.y.toFloat())),
            width, height,
        )
    }
}

private fun DesktopWindowBounds.isMiniSize(): Boolean =
    focusModeForSize(width, height) == FocusWindowMode.Mini

private fun DesktopWindowBounds.isLegacyClampedMini(): Boolean {
    // Older builds could apply the data-page minimum at the position calculated for 280 × 160.
    if (width != dataPageMinWidth.toFloat() || height != dataPageMinHeight.toFloat()) return false
    val area = desktopWorkArea(this)
    return x + width > area.maxX || y + height > area.maxY
}

private fun desktopDisplay(near: DesktopWindowBounds?): GraphicsConfiguration {
    val environment = GraphicsEnvironment.getLocalGraphicsEnvironment()
    return near?.let {
        val centerX = (it.x + it.width / 2).toDouble()
        val centerY = (it.y + it.height / 2).toDouble()
        environment.screenDevices.firstOrNull { device -> device.defaultConfiguration.bounds.contains(centerX, centerY) }
            ?.defaultConfiguration
    } ?: environment.defaultScreenDevice.defaultConfiguration
}

internal fun desktopWorkArea(near: DesktopWindowBounds?): Rectangle {
    val config = desktopDisplay(near)
    val bounds = config.bounds
    val inset = Toolkit.getDefaultToolkit().getScreenInsets(config)
    return Rectangle(
        bounds.x + inset.left, bounds.y + inset.top,
        bounds.width - inset.left - inset.right, bounds.height - inset.top - inset.bottom,
    )
}

@Composable
internal fun ObserveFocusWindows(app: DesktopAppScope, windows: FocusWindows) {
    val settings = app.services.windowSettings
    DisposableEffect(app) { onDispose { appWindows.remove(app) } }
    LaunchedEffect(windows) {
        settings.settings.collect { windows.updatePreferences(it) }
    }
    LaunchedEffect(windows) {
        snapshotFlow { windows.boundsToRemember() }.collectLatest { target ->
            if (target == null) return@collectLatest
            val (mode, bounds) = target
            delay(220)
            settings.update { current ->
                if (!current.rememberWindow) current
                else if (mode == FocusWindowMode.Standard) current.copy(standardBounds = bounds)
                else current.copy(miniBounds = bounds)
            }
        }
    }
}

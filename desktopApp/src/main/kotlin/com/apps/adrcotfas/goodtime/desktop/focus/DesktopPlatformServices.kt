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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.apps.adrcotfas.goodtime.bl.Event
import com.apps.adrcotfas.goodtime.bl.EventListener
import com.apps.adrcotfas.goodtime.bl.isBreak
import com.apps.adrcotfas.goodtime.bl.isRunning
import com.apps.adrcotfas.goodtime.desktop.desktopText
import com.apps.adrcotfas.goodtime.desktop.DesktopAppScope
import com.apps.adrcotfas.goodtime.desktop.desktopDefaults
import com.apps.adrcotfas.goodtime.desktop.desktopPalette
import com.apps.adrcotfas.goodtime.platform.setDesktopScreenAwake
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.SwingUtilities
import java.time.LocalDate
import java.time.LocalDateTime
import javax.imageio.ImageIO
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

private sealed interface DesktopAlert {
    data class Finished(val session: Event.Finished) : DesktopAlert
    data object Stop : DesktopAlert
}

private val desktopAlerts = Channel<DesktopAlert>(Channel.UNLIMITED)
// Finish and auto-start are distinct events even when the timer StateFlow conflates the states.
private val desktopWindowEvents = Channel<Event>(Channel.UNLIMITED)

internal class DesktopFocusAlerts : EventListener {
    override fun onEvent(event: Event) {
        if (event is Event.Start || event is Event.Finished || event == Event.Reset) {
            desktopWindowEvents.trySend(event)
        }
        when (event) {
            is Event.Finished -> desktopAlerts.trySend(DesktopAlert.Finished(event))
            is Event.Start -> if (!event.autoStarted) desktopAlerts.trySend(DesktopAlert.Stop)
            Event.Reset -> desktopAlerts.trySend(DesktopAlert.Stop)
            else -> Unit
        }
    }
}

@Composable
internal fun DesktopPlatformServices(app: DesktopAppScope, windows: FocusWindows) {
    var tray by remember(app) { mutableStateOf<TrayIcon?>(null) }
    val settings by app.services.settings.settings.collectAsState(desktopDefaults)
    val timer by app.services.timer.timerData.collectAsState()
    val menuPalette by rememberUpdatedState(desktopPalette(settings.uiSettings))
    val keepAwake = settings.uiSettings.keepScreenOn && timer.runtime.state.isRunning &&
        app.windowState.displaysContent

    DisposableEffect(keepAwake) {
        if (keepAwake) setDesktopScreenAwake(true)
        onDispose { if (keepAwake) setDesktopScreenAwake(false) }
    }

    DisposableEffect(app) {
        val systemTray = runCatching {
            if (SystemTray.isSupported()) SystemTray.getSystemTray() else null
        }.getOrNull()
        val menu = DesktopTrayMenu(
            listOf(
                "恢复窗口" to windows::restoreFromTray,
                "停止提醒" to { desktopAlerts.trySend(DesktopAlert.Stop); Unit },
                "退出 Goodtime-L" to app.exit,
            ),
            palette = { menuPalette },
        )
        val icon = systemTray?.let {
            runCatching { buildTrayIcon(windows, menu).also(systemTray::add) }
                .onFailure { error -> System.err.println("Goodtime-L tray: " + error.message) }
                .getOrNull()
        }
        tray = icon
        windows.updateTrayAvailability(icon != null)
        onDispose {
            menu.close()
            if (icon != null) systemTray.remove(icon)
            tray = null
        }
    }

    LaunchedEffect(windows) {
        desktopWindowEvents.receiveAsFlow().collect(windows::onTimerEvent)
    }

    LaunchedEffect(app) {
        desktopAlerts.receiveAsFlow().collectLatest { alert ->
            if (alert !is DesktopAlert.Finished) return@collectLatest
            val finished = alert.session
            val current = app.services.settings.settings.first()
            val isBreak = finished.type.isBreak
            val title = if (isBreak) desktopText("休息结束") else desktopText("专注结束")
            val text = if (isBreak) desktopText("开始下一轮专注。") else desktopText("本轮专注已结束。")
            tray?.displayMessage("Goodtime-L · " + title, text, TrayIcon.MessageType.NONE)
            val sound = if (isBreak) current.breakFinishedSound else current.workFinishedSound
            try {
                coroutineScope {
                    launch {
                        playDesktopSound(desktopSoundData(sound), current.notificationSoundVolume, current.insistentNotification)
                    }
                    if (current.flashScreen && app.windowState.visible) {
                        repeat(3) {
                            windows.flashing = true
                            delay(140)
                            windows.flashing = false
                            delay(140)
                        }
                    }
                }
            } finally {
                windows.flashing = false
            }
        }
    }

    val reminder = settings.productivityReminderSettings
    var lastReminder by remember(app) { mutableStateOf<LocalDate?>(null) }
    LaunchedEffect(reminder, tray) {
        val icon = tray ?: return@LaunchedEffect
        if (reminder.days.isEmpty()) return@LaunchedEffect
        while (true) {
            val now = LocalDateTime.now()
            val secondsLate = now.toLocalTime().toSecondOfDay() - reminder.secondOfDay
            if (now.dayOfWeek.value in reminder.days && secondsLate in 0..59 && now.toLocalDate() != lastReminder) {
                lastReminder = now.toLocalDate()
                icon.displayMessage(desktopText("Goodtime-L · 专注提醒"), desktopText("到预定的专注时间了。"), TrayIcon.MessageType.NONE)
            }
            delay(10_000)
        }
    }
}

private fun buildTrayIcon(windows: FocusWindows, menu: DesktopTrayMenu): TrayIcon {
    val image = checkNotNull(DesktopFocusAlerts::class.java.getResourceAsStream("/goodtime-launcher.png"))
        .use { ImageIO.read(it) }
    return TrayIcon(image, "Goodtime-L").apply {
        isImageAutoSize = true
        addMouseListener(object : MouseAdapter() {
            override fun mouseReleased(event: MouseEvent) {
                if (event.isPopupTrigger || SwingUtilities.isRightMouseButton(event)) menu.open()
            }
        })
        addActionListener {
            desktopAlerts.trySend(DesktopAlert.Stop)
            windows.restoreFromTray()
        }
    }
}

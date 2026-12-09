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

package com.apps.adrcotfas.goodtime.settings.reminders

import java.awt.Color
import java.awt.EventQueue
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.image.BufferedImage
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import javax.swing.JOptionPane
import javax.swing.Timer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.isoDayNumber

actual class ReminderScheduler {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val reminders = mutableMapOf<String, Job>()

    actual suspend fun scheduleWeeklyReminder(dayOfWeek: DayOfWeek, secondOfDay: Int, identifier: String) {
        val day = java.time.DayOfWeek.of(dayOfWeek.isoDayNumber)
        val time = LocalTime.ofSecondOfDay(secondOfDay.toLong())
        synchronized(reminders) {
            reminders.remove(identifier)?.cancel()
            reminders[identifier] = scope.launch {
                while (isActive) {
                    val now = ZonedDateTime.now()
                    val due = now.with(TemporalAdjusters.nextOrSame(day)).with(time).let {
                        if (it.isAfter(now)) it else it.plusWeeks(1)
                    }
                    while (ZonedDateTime.now().isBefore(due)) {
                        val remaining = java.time.Duration.between(ZonedDateTime.now(), due).toMillis()
                        // Recheck the wall clock after Windows resumes or adjusts its clock.
                        delay(remaining.coerceIn(1, 60_000))
                    }
                    if (isActive && ZonedDateTime.now().isBefore(due.plusMinutes(10))) showReminder()
                }
            }
        }
    }

    actual fun cancelAllReminders() {
        synchronized(reminders) {
            reminders.values.forEach(Job::cancel)
            reminders.clear()
        }
    }

    private fun showReminder() = EventQueue.invokeLater {
        val title = "Goodtime-L"
        val message = if (Locale.getDefault().language == "zh") "该开始专注了。" else "It's time to focus."
        if (SystemTray.isSupported()) {
            val tray = SystemTray.getSystemTray()
            val existing = tray.trayIcons.firstOrNull()
            if (existing != null) {
                existing.displayMessage(title, message, TrayIcon.MessageType.INFO)
                return@invokeLater
            }
            val image = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)
            val graphics = image.createGraphics()
            try {
                graphics.color = Color(0x176B53)
                graphics.fillOval(1, 1, 14, 14)
                graphics.color = Color.WHITE
                graphics.drawLine(8, 4, 8, 8)
                graphics.drawLine(8, 8, 11, 9)
            } finally {
                graphics.dispose()
            }
            val icon = TrayIcon(image, title)
            try {
                tray.add(icon)
                icon.displayMessage(title, message, TrayIcon.MessageType.INFO)
                Timer(15_000) { tray.remove(icon) }.apply { isRepeats = false; start() }
                return@invokeLater
            } catch (_: java.awt.AWTException) {
                tray.remove(icon)
            }
        }
        JOptionPane.showMessageDialog(null, message, title, JOptionPane.INFORMATION_MESSAGE)
    }
}

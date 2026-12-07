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

package com.apps.adrcotfas.goodtime.desktop.records

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import com.apps.adrcotfas.goodtime.desktop.DesktopPage
import com.apps.adrcotfas.goodtime.desktop.DesktopWindowScope
import com.apps.adrcotfas.goodtime.desktop.desktopDefaults
import com.apps.adrcotfas.goodtime.records.RecordsCalendar
import com.apps.adrcotfas.goodtime.records.recordsByStart
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun RecordsFeature(page: DesktopPage, scope: DesktopWindowScope) {
    val services = scope.app.services
    val repository = remember(services) { services.localData }
    val sessions by remember(repository) { repository.selectAllSessions() }.collectAsState(emptyList())
    val labels by remember(repository) { repository.selectAllLabels() }.collectAsState(emptyList())
    val settings by remember(services) { services.settings.settings }.collectAsState(desktopDefaults)
    val clock = remember(services) { services.timeProvider }
    val now by produceState(clock.now(), clock) {
        while (true) {
            delay(60_000L - value.mod(60_000L))
            value = clock.now()
        }
    }
    val calendar = remember(now, settings.workdayStart, settings.firstDayOfWeek) {
        RecordsCalendar(
            now, ZoneId.systemDefault(), LocalTime.ofSecondOfDay(settings.workdayStart.toLong()),
            DayOfWeek.of(settings.firstDayOfWeek),
        )
    }
    val entries by produceState(emptyList(), sessions, calendar.zone, calendar.workdayStart) {
        value = withContext(Dispatchers.Default) { recordsByStart(sessions, calendar) }
    }

    when (page) {
        DesktopPage.Statistics -> StatisticsPage(entries, labels, calendar)
        DesktopPage.History -> HistoryPage(entries, labels, calendar, repository) {
            val insets = scope.nativeWindow.insets
            (insets.top - insets.bottom).coerceAtLeast(0).dp
        }
        else -> Unit
    }
}

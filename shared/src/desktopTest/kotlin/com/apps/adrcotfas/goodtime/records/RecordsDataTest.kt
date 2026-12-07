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

package com.apps.adrcotfas.goodtime.records

import com.apps.adrcotfas.goodtime.data.local.LocalDataRepository
import com.apps.adrcotfas.goodtime.data.model.Label
import com.apps.adrcotfas.goodtime.data.model.PauseInterval
import com.apps.adrcotfas.goodtime.data.model.Session
import com.apps.adrcotfas.goodtime.stats.computeStatisticsData
import kotlinx.datetime.toKotlinDayOfWeek
import kotlinx.datetime.toKotlinTimeZone
import kotlinx.datetime.toKotlinLocalDate
import com.apps.adrcotfas.goodtime.data.model.SessionSelection
import com.apps.adrcotfas.goodtime.data.model.SessionTiming
import com.apps.adrcotfas.goodtime.di.DESKTOP_SETTINGS_SCOPE
import com.apps.adrcotfas.goodtime.di.IO_SCOPE
import com.apps.adrcotfas.goodtime.di.coreModule
import com.apps.adrcotfas.goodtime.di.coroutineScopeModule
import com.apps.adrcotfas.goodtime.di.desktopPlatformModule
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.koin.core.qualifier.named
import org.koin.dsl.koinApplication

class RecordsDataTest {
    private val date = LocalDate.of(2026, 12, 6)
    private val zone = ZoneId.of("Asia/Shanghai")
    private val calendar = RecordsCalendar(epoch(date, 22), zone, LocalTime.of(5, 0), DayOfWeek.MONDAY)
    private val firstLabel = "阅读"
    private val otherLabel = "学习"

    @Test
    fun annualCalendarIncludesTodayAnd364PreviousDaysAndIgnoresRest() {
        val entries = recordsByStart(
            listOf(
                session(date.minusDays(365), duration = 400),
                session(date.minusDays(364), duration = 120, label = firstLabel),
                session(date.minusDays(2), duration = 120, label = firstLabel),
                session(date.minusDays(1), duration = 80, label = firstLabel),
                session(date.minusDays(1), duration = 100, label = otherLabel),
                session(date, duration = 45, work = false),
                session(date.plusDays(1), duration = 120),
            ),
            calendar,
        )
        val annual = annualRecords(entries, calendar, firstLabel)
        assertEquals(365, annual.days.count { it != null })
        assertEquals(0, annual.days.size % 7)
        assertEquals(date.minusDays(364), annual.days.filterNotNull().first().first)
        assertEquals(date, annual.days.filterNotNull().last().first)
        assertEquals(3, annual.activeDays)
        assertEquals(2, annual.currentStreak)
        assertEquals(2, annual.longestStreak)
        assertEquals(date.minusDays(2) to 120L, annual.peak)
        assertEquals(date.minusDays(1) to 180L, annualRecords(entries, calendar, null).peak)
        assertEquals(0L, statisticsFor(entries, calendar, RecordsPeriod.Today, firstLabel).focus)
    }

    @Test
    fun workdayUsesStartTimeOfKnownAndLegacyRecordsAndHonorsWeekStart() {
        val start = epoch(date, 4, 40)
        val end = epoch(date, 5, 30)
        val pending = session(date).copy(timestamp = end, duration = 40, interruptions = 10)
        val precise = pending.copy(timing = SessionTiming(start, listOf(PauseInterval(600_000, 1_200_000))))
        for (row in listOf(pending, precise)) {
            val entry = recordsByStart(listOf(row), calendar).single()
            assertEquals(start, entry.start)
            assertEquals(date.minusDays(1), entry.day)
            assertEquals(40L, statisticsFor(listOf(entry), calendar, RecordsPeriod.Week, null).focus)
            assertEquals(0L, statisticsFor(listOf(entry), calendar.copy(weekStart = DayOfWeek.SUNDAY), RecordsPeriod.Week, null).focus)
        }
        val sunday = calendar.copy(weekStart = DayOfWeek.SUNDAY, workdayStart = LocalTime.MIDNIGHT)
        val updated = recordsByStart(listOf(precise), sunday)
        assertEquals(40L, statisticsFor(updated, sunday, RecordsPeriod.Week, null).focus)
        assertEquals(date to 40L, annualRecords(updated, sunday, null).peak)
        assertEquals(DayOfWeek.SUNDAY, annualRecords(updated, sunday, null).days.firstOrNull()?.first?.dayOfWeek)
    }

    @Test
    fun trendAndHoursSubtractKnownPausesAndRatioUsesAllLabels() {
        val start = epoch(date, 7, 30)
        val work = session(date, duration = 50, label = firstLabel).copy(
            timestamp = epoch(date, 8, 30), interruptions = 10,
            timing = SessionTiming(start, listOf(PauseInterval(1_200_000, 1_800_000))),
        )
        val other = session(date, duration = 50, label = otherLabel)
        val rest = session(date, duration = 25, work = false)
        val stats = statisticsFor(recordsByStart(listOf(work, other, rest), calendar), calendar, RecordsPeriod.Today, firstLabel)
        assertEquals(20.0, stats.trend[0].minutes)
        assertEquals(30.0, stats.trend[1].minutes)
        assertEquals(20.0, stats.hours[7])
        assertEquals(30.0, stats.hours[8])
        assertEquals(25L, stats.rest)
        assertEquals(0.8, stats.focusRatio)
    }

    @Test
    fun editingNotesPreservesPreciseTimesKnownPausesAndType() {
        val start = epoch(date, 4, 40) + 11_000
        val end = epoch(date, 5, 30) + 23_000
        val timing = SessionTiming(start, listOf(PauseInterval(60_000, 660_000)))
        val existing = session(date, work = false).copy(timestamp = end, interruptions = 10, duration = 40, timing = timing)
        val row = recordsByStart(listOf(existing), calendar).single()
        val startField = calendar.dateTime(start).truncatedTo(ChronoUnit.MINUTES)
        val endField = calendar.dateTime(end).truncatedTo(ChronoUnit.MINUTES)
        val edited = assertNotNull(editedRecord(row, calendar, startField, endField, 10, existing.label, " new note "))
        assertEquals(existing.copy(notes = "new note"), edited)
        assertFalse(edited.isWork)
        assertNull(editedRecord(row, calendar, startField, endField, 50, existing.label, ""))
        val changedPause = assertNotNull(editedRecord(row, calendar, startField, endField, 5, existing.label, ""))
        assertNull(changedPause.timing)
        assertEquals(45L, changedPause.duration)
    }

    @Test
    fun roomEditsInvalidateAggregatesAndBatchDeletionOnlyDeletesSelectedIds() = runBlocking {
        val workspace = createTempDirectory("goodtime-w4-test-")
        val app = koinApplication {
            modules(coroutineScopeModule, coreModule(isDebug = false), desktopPlatformModule { workspace })
        }
        try {
            withTimeout(15_000) {
                val repository = app.koin.get<LocalDataRepository>()
                repository.selectDefaultLabel().first { it != null }
                val originalId = repository.insertSession(session(date, duration = 45))
                val restId = repository.insertSession(session(date, duration = 15, work = false))
                val stream = repository.selectAllSessions()
                val old = recordsByStart(stream.first(), calendar)
                assertEquals(45L, statisticsFor(old, calendar, RecordsPeriod.Today, null).focus)
                val row = old.single { it.session.id == originalId }
                val changed = assertNotNull(
                    editedRecord(
                        row, calendar, calendar.dateTime(row.start).minusMinutes(15),
                        calendar.dateTime(row.session.timestamp), 0, row.session.label, "Room edit",
                    ),
                )
                val observing = CompletableDeferred<Unit>()
                val invalidation = async {
                    stream.onEach { observing.complete(Unit) }
                        .first { rows -> rows.any { it.notes == "Room edit" } }
                }
                observing.await()
                repository.updateSession(originalId, changed)
                val updated = invalidation.await()
                assertEquals(60L, statisticsFor(recordsByStart(updated, calendar), calendar, RecordsPeriod.Today, null).focus)
                assertFalse(updated.single { it.id == restId }.isWork)

                val second = repository.insertSession(session(date.minusDays(1), duration = 30))
                repository.deleteSessions(SessionSelection.Only(setOf(originalId, second)))
                val remaining = stream.first { it.size == 1 }.single()
                assertEquals(restId, remaining.id)
                assertTrue(remaining.notes.isEmpty())
            }
        } finally {
            app.koin.get<CoroutineScope>(named(IO_SCOPE)).coroutineContext.job.cancelAndJoin()
            app.koin.get<CoroutineScope>(named(DESKTOP_SETTINGS_SCOPE)).coroutineContext.job.cancelAndJoin()
            app.close()
            workspace.toFile().deleteRecursively()
        }
        Unit
    }

    @Test
    fun androidAndWindowsAgreeOnPeriodsAndHeatmapAtWorkdayBoundaries() {
        val zone = ZoneId.of("America/New_York")
        val date = LocalDate.of(2026, 11, 2)
        val calendar = RecordsCalendar(
            date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(),
            zone,
            LocalTime.of(4, 0),
            DayOfWeek.MONDAY,
        )
        val mondayBeforeBoundary = session(date).copy(
            timestamp = calendar.epochMillis(date.atTime(4, 20)),
            duration = 40,
            interruptions = 10,
        )
        val sessions = listOf(
            mondayBeforeBoundary,
            session(date).copy(timestamp = calendar.epochMillis(date.atTime(8, 0)), duration = 25),
            session(date, work = false).copy(timestamp = calendar.epochMillis(date.atTime(9, 0)), duration = 5),
            session(date.minusDays(2)).copy(timestamp = calendar.epochMillis(date.minusDays(2).atTime(20, 0))),
        )
        val entries = recordsByStart(sessions, calendar)
        val android = computeStatisticsData(
            sessions, calendar.weekStart.toKotlinDayOfWeek(), calendar.workdayStart.toSecondOfDay(),
            calendar.now, zone.toKotlinTimeZone(),
        )
        val overview = android.overviewData
        val expected = listOf(
            Triple(overview.workToday, overview.workSessionsToday, overview.breakToday),
            Triple(overview.workThisWeek, overview.workSessionsThisWeek, overview.breakThisWeek),
            Triple(overview.workThisMonth, overview.workSessionsThisMonth, overview.breakThisMonth),
            Triple(overview.workTotal, overview.workSessionsTotal, overview.breakTotal),
        )
        RecordsPeriod.entries.zip(expected).forEach { (period, totals) ->
            val stats = statisticsFor(entries, calendar, period, null)
            assertEquals(totals, Triple(stats.focus, stats.rounds.toLong(), stats.rest))
        }
        val heatmap = annualRecords(entries, calendar, null).days.filterNotNull().toMap()
        assertEquals(25L, heatmap[date])
        assertEquals(40L, heatmap[date.minusDays(1)])
        assertEquals(25f / 40, android.heatmapData[date.toKotlinLocalDate()])
        assertEquals(1f, android.heatmapData[date.minusDays(1).toKotlinLocalDate()])
        assertEquals(calendar.epochMillis(date.minusDays(1).atTime(4, 0)), calendar.startOf(date.minusDays(1)))
    }

    private fun session(day: LocalDate, duration: Long = 25, label: String = Label.DEFAULT_LABEL_NAME, work: Boolean = true) =
        Session.create(epoch(day, 19), duration, 0, label, work)

    private fun epoch(day: LocalDate, hour: Int, minute: Int = 0): Long =
        day.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
}

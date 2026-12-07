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
package com.apps.adrcotfas.goodtime.stats

import com.apps.adrcotfas.goodtime.common.Time
import com.apps.adrcotfas.goodtime.common.firstDayOfWeekInThisWeek
import com.apps.adrcotfas.goodtime.data.model.Session
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Clock
import kotlin.time.Instant

data class SessionOverviewData(
    // TODO: consider including the color index in this map
    val workTodayPerLabel: Map<String, Long> = emptyMap(),
    val workSessionsToday: Long = 0,
    val workToday: Long = 0,
    val breakToday: Long = 0,
    val workThisWeekPerLabel: Map<String, Long> = emptyMap(),
    val workSessionsThisWeek: Long = 0,
    val workThisWeek: Long = 0,
    val breakThisWeek: Long = 0,
    val workThisMonthPerLabel: Map<String, Long> = emptyMap(),
    val workSessionsThisMonth: Long = 0,
    val workThisMonth: Long = 0,
    val breakThisMonth: Long = 0,
    val workTotalPerLabel: Map<String, Long> = emptyMap(),
    val workSessionsTotal: Long = 0,
    val workTotal: Long = 0,
    val breakTotal: Long = 0,
)

typealias HeatmapData = Map<LocalDate, Float>

typealias ProductiveHoursOfTheDay = Map<Int, Float>

data class StatisticsData(
    val overviewData: SessionOverviewData = SessionOverviewData(),
    val heatmapData: HeatmapData = emptyMap(),
    val productiveHoursOfTheDay: ProductiveHoursOfTheDay = emptyMap(),
)

internal data class StatisticsClock(val now: Long, val zone: TimeZone)

fun computeStatisticsData(
    sessions: List<Session>,
    firstDayOfWeek: DayOfWeek,
    secondOfDay: Int,
    now: Long = Clock.System.now().toEpochMilliseconds(),
    zone: TimeZone = TimeZone.currentSystemDefault(),
): StatisticsData {
    val today = Time.workdayDate(now, secondOfDay, zone)
    val startOfThisWeek = today.firstDayOfWeekInThisWeek(firstDayOfWeek)
    val startOfThisMonth = LocalDate(today.year, today.month, 1)
    val todayStart = Time.workdayStart(today, secondOfDay, zone)

    val workTodayPerLabel = mutableMapOf<String, Long>()
    var workSessionsToday = 0L
    var workToday = 0L
    var breakToday = 0L

    val workThisWeekPerLabel = mutableMapOf<String, Long>()
    var workSessionsThisWeek = 0L
    var workThisWeek = 0L
    var breakThisWeek = 0L

    val workThisMonthPerLabel = mutableMapOf<String, Long>()
    var workSessionsThisMonth = 0L
    var workThisMonth = 0L
    var breakThisMonth = 0L

    val workTotalPerLabel = mutableMapOf<String, Long>()
    var workSessionsTotal = 0L
    var workTotal = 0L
    var breakTotal = 0L

    val firstHeatmapDay = today.minus(DatePeriod(days = HistoryChartData.NUM_DAYS - 1))

    val heatmapData = mutableMapOf<LocalDate, Float>()
    var maxHeatMapValue = 1f

    val productiveHoursOfTheDay =
        mutableMapOf<Int, Float>().apply {
            for (i in 0..23) {
                this[i] = 0f
            }
        }

    sessions.forEach { session ->
        val date = Time.workdayDate(session.startTimestamp, secondOfDay, zone)
        if (date > today) return@forEach
        if (session.isWork) {
            if (date >= firstHeatmapDay) {
                heatmapData[date] = (heatmapData[date] ?: 0f) + session.duration
                maxHeatMapValue = maxOf(maxHeatMapValue, heatmapData[date] ?: 0f)

                val weight = calculateSessionWeight(session.timestamp, todayStart)

                val currentSplitByHour = session.focusMinutesByHour(zone)
                currentSplitByHour.forEach { (hour, value) ->
                    productiveHoursOfTheDay[hour] =
                        (productiveHoursOfTheDay[hour] ?: 0f) + value.toFloat() * weight
                }
            }

            if (date == today) {
                workToday += session.duration
                workTodayPerLabel[session.label] =
                    (workTodayPerLabel[session.label] ?: 0L) + session.duration
                workSessionsToday++
            }
            if (date >= startOfThisWeek) {
                workThisWeek += session.duration
                workThisWeekPerLabel[session.label] =
                    (workThisWeekPerLabel[session.label] ?: 0L) + session.duration
                workSessionsThisWeek++
            }
            if (date >= startOfThisMonth) {
                workThisMonth += session.duration
                workThisMonthPerLabel[session.label] =
                    (workThisMonthPerLabel[session.label] ?: 0L) + session.duration
                workSessionsThisMonth++
            }
            workTotal += session.duration
            workTotalPerLabel[session.label] =
                (workTotalPerLabel[session.label] ?: 0L) + session.duration
            workSessionsTotal++
        } else {
            if (date == today) {
                breakToday += session.duration
            }
            if (date >= startOfThisWeek) {
                breakThisWeek += session.duration
            }
            if (date >= startOfThisMonth) {
                breakThisMonth += session.duration
            }
            breakTotal += session.duration
        }
    }

    // normalize the values for the heatmap
    heatmapData.forEach {
        heatmapData[it.key] = (it.value / maxHeatMapValue).coerceIn(0f, 1f)
    }

    val maxProductiveHourOfTheDay = (productiveHoursOfTheDay.values.maxOrNull() ?: 0f).takeIf { it > 0f } ?: 1f
    productiveHoursOfTheDay.forEach {
        productiveHoursOfTheDay[it.key] = (it.value / maxProductiveHourOfTheDay).coerceIn(0f, 1f)
    }

    val overviewData =
        SessionOverviewData(
            workTodayPerLabel = aggregateDataIfNeeded(workTodayPerLabel),
            workSessionsToday = workSessionsToday,
            workToday = workToday,
            breakToday = breakToday,
            workThisWeekPerLabel = aggregateDataIfNeeded(workThisWeekPerLabel),
            workSessionsThisWeek = workSessionsThisWeek,
            workThisWeek = workThisWeek,
            breakThisWeek = breakThisWeek,
            workThisMonthPerLabel = aggregateDataIfNeeded(workThisMonthPerLabel),
            workSessionsThisMonth = workSessionsThisMonth,
            workThisMonth = workThisMonth,
            breakThisMonth = breakThisMonth,
            workTotalPerLabel = aggregateDataIfNeeded(workTotalPerLabel),
            workSessionsTotal = workSessionsTotal,
            workTotal = workTotal,
            breakTotal = breakTotal,
        )

    return StatisticsData(
        overviewData = overviewData,
        heatmapData = heatmapData,
        productiveHoursOfTheDay = productiveHoursOfTheDay,
    )
}

internal fun Session.focusMinutesBetween(start: Long, left: Long, right: Long): Double {
    val end = timestamp
    val from = maxOf(start, left)
    val to = minOf(end, right)
    if (from >= to) return 0.0
    val pauses = timing?.takeIf { it.start == start }?.pauses
    if (pauses == null) return (to - from).toDouble() * duration / (end - start)
    var cursor = from
    var paused = 0L
    for (pause in pauses.sortedBy { it.start }) {
        val pauseStart = maxOf(cursor, start + pause.start)
        val pauseEnd = minOf(to, start + pause.end)
        if (pauseEnd > pauseStart) {
            paused += pauseEnd - pauseStart
            cursor = pauseEnd
        }
    }
    return (to - from - paused).toDouble() / 60_000
}

internal fun Session.focusMinutesByHour(zone: TimeZone): Map<Int, Double> {
    val totals = mutableMapOf<Int, Double>()
    val start = startTimestamp
    var cursor = start
    while (cursor < timestamp) {
        val local = Instant.fromEpochMilliseconds(cursor).toLocalDateTime(zone)
        val elapsedInHour = local.minute * 60_000L + local.second * 1_000L + local.nanosecond / 1_000_000
        val end = minOf(timestamp, cursor + 3_600_000L - elapsedInHour)
        totals[local.hour] = totals.getOrElse(local.hour) { 0.0 } + focusMinutesBetween(start, cursor, end)
        cursor = end
    }
    return totals
}

fun splitSessionByHour(
    dateTime: LocalDateTime,
    durationMinutes: Long,
): Map<Int, Long> {
    val timezone = TimeZone.currentSystemDefault()
    val result = mutableMapOf<Int, Long>()
    var remainingDuration = durationMinutes
    var currentDateTime =
        dateTime.toInstant(timezone).minus(durationMinutes.minutes).toLocalDateTime(timezone)

    while (remainingDuration > 0) {
        val currentHour = currentDateTime.hour
        val minutesInCurrentHour = 60 - currentDateTime.minute
        val minutesToAdd = minOf(remainingDuration, minutesInCurrentHour.toLong())

        result[currentHour] = (result[currentHour] ?: 0) + minutesToAdd

        remainingDuration -= minutesToAdd
        currentDateTime =
            currentDateTime.toInstant(timezone).plus(minutesToAdd.minutes).toLocalDateTime(timezone)
    }

    return result
}

/**
 * The older the session, the less weight it has.
 * For a session from 365 days ago, the weight is 0. For a session from today, the weight is 1.
 */
fun calculateSessionWeight(
    sessionTimestamp: Long,
    todayTimestamp: Long,
): Float {
    val daysDifference = (todayTimestamp - sessionTimestamp).milliseconds.inWholeDays
    return (365 - daysDifference).coerceIn(0L, 365L) / 365f
}

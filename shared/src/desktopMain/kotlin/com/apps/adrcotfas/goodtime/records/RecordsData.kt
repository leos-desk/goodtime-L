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

import com.apps.adrcotfas.goodtime.common.Time
import com.apps.adrcotfas.goodtime.data.model.Session
import com.apps.adrcotfas.goodtime.data.model.SessionTiming
import com.apps.adrcotfas.goodtime.stats.HistoryChartData.Companion.NUM_DAYS
import com.apps.adrcotfas.goodtime.stats.focusMinutesBetween
import com.apps.adrcotfas.goodtime.stats.focusMinutesByHour
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Month
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToLong
import kotlinx.datetime.toKotlinLocalDate
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinTimeZone

private const val MINUTE_MILLIS = 60_000L

enum class RecordsPeriod { Today, Week, Month, All }

data class RecordsCalendar(
    val now: Long,
    val zone: ZoneId,
    val workdayStart: LocalTime,
    val weekStart: DayOfWeek,
) {
    private val statisticsZone = zone.toKotlinTimeZone()
    val today = dayOf(now)

    fun dateTime(epochMillis: Long): LocalDateTime =
        Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDateTime()

    fun dayOf(epochMillis: Long): LocalDate =
        Time.workdayDate(epochMillis, workdayStart.toSecondOfDay(), statisticsZone).toJavaLocalDate()

    fun startOf(day: LocalDate): Long =
        Time.workdayStart(day.toKotlinLocalDate(), workdayStart.toSecondOfDay(), statisticsZone)

    fun epochMillis(local: LocalDateTime): Long = local.atZone(zone).toInstant().toEpochMilli()

    fun firstDay(period: RecordsPeriod): LocalDate = when (period) {
        RecordsPeriod.Today -> today
        RecordsPeriod.Week -> today.with(TemporalAdjusters.previousOrSame(weekStart))
        RecordsPeriod.Month -> today.withDayOfMonth(1)
        RecordsPeriod.All -> LocalDate.MIN
    }
}

data class RecordEntry(val session: Session, val start: Long, val day: LocalDate)

fun recordsByStart(sessions: List<Session>, calendar: RecordsCalendar): List<RecordEntry> =
    sessions.map { session ->
        val start = session.startTimestamp
        RecordEntry(session, start, calendar.dayOf(start))
    }.sortedWith(compareByDescending<RecordEntry> { it.start }.thenByDescending { it.session.id })

data class AnnualRecords(
    val days: List<Pair<LocalDate, Long>?>,
    val activeDays: Int,
    val currentStreak: Int,
    val longestStreak: Int,
    val peak: Pair<LocalDate, Long>?,
)

fun annualRecords(entries: List<RecordEntry>, calendar: RecordsCalendar, label: String?): AnnualRecords {
    val start = calendar.today.minusDays(NUM_DAYS - 1L)
    val firstColumn = start.with(TemporalAdjusters.previousOrSame(calendar.weekStart))
    val lastColumn = calendar.today.with(TemporalAdjusters.previousOrSame(calendar.weekStart))
    val totals = entries.asSequence()
        .filter { it.session.isWork && (label == null || it.session.label == label) }
        .filter { it.day >= start && it.day <= calendar.today }
        .groupingBy { it.day }
        .fold(0L) { total, entry -> total + entry.session.duration }

    val active = totals.values.count { it > 0 }
    var run = 0
    var longest = 0
    var peak: Pair<LocalDate, Long>? = null
    val days = List((ChronoUnit.DAYS.between(firstColumn, lastColumn) + 7).toInt()) { index ->
        val date = firstColumn.plusDays(index.toLong())
        if (date < start || date > calendar.today) return@List null
        val minutes = totals.getOrDefault(date, 0L)
        run = if (minutes > 0) run + 1 else 0
        longest = maxOf(longest, run)
        if (minutes > 0 && minutes >= (peak?.second ?: 0L)) peak = date to minutes
        date to minutes
    }
    val streak = days.asReversed().filterNotNull()
        .drop(if (totals.getOrDefault(calendar.today, 0L) > 0) 0 else 1)
        .takeWhile { it.second > 0 }.size
    return AnnualRecords(days, active, streak, longest, peak)
}

data class RecordsTrend(val caption: String, val minutes: Double, val current: Boolean = false)

data class RecordsStatistics(
    val focus: Long,
    val rounds: Int,
    val average: Long,
    val rest: Long,
    val focusRatio: Double,
    val distribution: Map<String, Long>,
    val trend: List<RecordsTrend>,
    val hours: List<Double>,
)

fun statisticsFor(
    entries: List<RecordEntry>,
    calendar: RecordsCalendar,
    period: RecordsPeriod,
    label: String?,
): RecordsStatistics {
    val first = calendar.firstDay(period)
    val range = entries.filter { it.day >= first && it.day <= calendar.today }
    val work = range.filter { it.session.isWork && (label == null || it.session.label == label) }
    val focus = work.sumOf { it.session.duration }
    val rest = range.filterNot { it.session.isWork }.sumOf { it.session.duration }
    val allFocus = range.filter { it.session.isWork }.sumOf { it.session.duration }

    val trend = when (period) {
        RecordsPeriod.Today -> {
            val start = calendar.startOf(calendar.today)
            val end = calendar.startOf(calendar.today.plusDays(1))
            List(8) { index ->
                val left = start + index * (end - start) / 8
                val right = start + (index + 1) * (end - start) / 8
                RecordsTrend(
                    "%02d:%02d".format(calendar.dateTime(left).hour, calendar.dateTime(left).minute),
                    work.sumOf { it.session.focusMinutesBetween(it.start, left, right) },
                )
            }
        }
        RecordsPeriod.Week, RecordsPeriod.Month -> {
            val totals = work.groupingBy { it.day }.fold(0L) { sum, entry -> sum + entry.session.duration }
            List(ChronoUnit.DAYS.between(first, calendar.today).toInt() + 1) { index ->
                val day = first.plusDays(index.toLong())
                val caption = if (period == RecordsPeriod.Week) weekdayCaption(day.dayOfWeek) else "%02d/%02d".format(day.monthValue, day.dayOfMonth)
                RecordsTrend(caption, totals.getOrDefault(day, 0).toDouble(), day == calendar.today)
            }
        }
        RecordsPeriod.All -> allTimeTrend(range, work, calendar.today)
    }

    val hours = DoubleArray(24)
    val zone = calendar.zone.toKotlinTimeZone()
    work.forEach { entry ->
        entry.session.focusMinutesByHour(zone).forEach { (hour, minutes) -> hours[hour] += minutes }
    }

    return RecordsStatistics(
        focus, work.size, if (work.isEmpty()) 0 else (focus.toDouble() / work.size).roundToLong(), rest,
        if (allFocus + rest == 0L) 0.0 else allFocus.toDouble() / (allFocus + rest),
        work.groupingBy { it.session.label }.fold(0L) { sum, entry -> sum + entry.session.duration },
        trend,
        hours.toList(),
    )
}

private fun allTimeTrend(range: List<RecordEntry>, work: List<RecordEntry>, today: LocalDate): List<RecordsTrend> {
    val first = YearMonth.from(range.minOfOrNull { it.day } ?: today)
    val last = YearMonth.from(today)
    val count = ChronoUnit.MONTHS.between(first, last) + 1
    val step = ceil(count / 13.0).toLong()
    val buckets = work.groupingBy { ChronoUnit.MONTHS.between(first, YearMonth.from(it.day)) / step }
        .fold(0L) { sum, entry -> sum + entry.session.duration }
    return List(ceil(count.toDouble() / step).toInt()) { index ->
        val from = first.plusMonths(index * step)
        val to = minOf(last, from.plusMonths(step - 1))
        val caption = if (from == to) monthCaption(from.monthValue) else "${monthCaption(from.monthValue)}–${monthCaption(to.monthValue)}"
        RecordsTrend(caption, buckets.getOrDefault(index.toLong(), 0).toDouble(), to == last)
    }
}

fun weekdayCaption(day: DayOfWeek, narrow: Boolean = false): String {
    val locale = Locale.getDefault()
    return if (locale.language == "zh") {
        "一二三四五六日"[day.ordinal].toString()
    } else {
        day.getDisplayName(if (narrow) TextStyle.NARROW else TextStyle.SHORT, locale)
    }
}

fun monthCaption(month: Int): String {
    val locale = Locale.getDefault()
    return if (locale.language == "zh") "${month}月" else Month.of(month).getDisplayName(TextStyle.SHORT, locale)
}

/** Saves label/notes without rounding timestamps or discarding captured pause offsets. */
fun editedRecord(
    original: RecordEntry?,
    calendar: RecordsCalendar,
    start: LocalDateTime,
    end: LocalDateTime,
    pause: Long,
    label: String,
    notes: String,
): Session? {
    if (start.toLocalDate() > calendar.dateTime(calendar.now).toLocalDate()) return null
    val before = original?.session
    val startMs = original?.start?.takeIf { calendar.dateTime(it).truncatedTo(ChronoUnit.MINUTES) == start }
        ?: calendar.epochMillis(start)
    val endMs = before?.timestamp?.takeIf { calendar.dateTime(it).truncatedTo(ChronoUnit.MINUTES) == end }
        ?: calendar.epochMillis(end)
    val span = (endMs - startMs) / MINUTE_MILLIS
    val unchanged = original?.start == startMs && before?.timestamp == endMs && before.interruptions == pause
    if (!unchanged && (pause < 0 || span <= pause)) return null
    val timing = when {
        unchanged -> before.timing
        before?.timing != null && before.interruptions == pause &&
            before.timing.pauses.all { it.start >= 0 && it.end <= endMs - startMs } ->
            before.timing.copy(start = startMs)
        pause == 0L -> SessionTiming(startMs, emptyList())
        else -> null
    }
    val value = before ?: Session.default()
    return value.copy(
        timestamp = endMs,
        duration = if (unchanged) value.duration else span - pause,
        interruptions = pause,
        timing = timing,
        label = label,
        notes = notes.trim(),
    )
}

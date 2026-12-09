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

import com.apps.adrcotfas.goodtime.data.model.Label
import com.apps.adrcotfas.goodtime.data.model.Session
import com.apps.adrcotfas.goodtime.desktop.DesktopServices
import com.apps.adrcotfas.goodtime.main.FocusTimelineGradient
import com.apps.adrcotfas.goodtime.main.focusTimelineGradients
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import kotlin.time.Duration.Companion.minutes

internal data class DesktopFocusDay(val workdayStart: Int, val start: Long, val end: Long) {
    fun fraction(timestamp: Long): Float =
        ((timestamp.coerceIn(start, end) - start).toDouble() / (end - start)).toFloat()
}

internal data class DesktopFocusSpan(val start: Long, val end: Long, val outlined: Boolean)

internal data class DesktopFocusRecord(
    val id: Long,
    val start: Long,
    val end: Long,
    val label: String,
    val colorIndex: Int,
    val focusMillis: Long,
    val workdayFocusMillis: Long,
    val pauseMillis: Long,
    val pausePositionUnknown: Boolean,
    val spans: List<DesktopFocusSpan>,
    val gradients: Map<Long, FocusTimelineGradient> = emptyMap(),
)

internal data class DesktopFocusTimeline(
    val day: DesktopFocusDay,
    val records: List<DesktopFocusRecord>,
) {
    val totalsByLabel = records.groupingBy { it.label }.fold(0L) { total, item -> total + item.workdayFocusMillis }
    val total = totalsByLabel.values.sum()
}

private fun desktopFocusDay(workdayStart: Int, timestamp: Long): DesktopFocusDay {
    val zone = ZoneId.systemDefault()
    val local = Instant.ofEpochMilli(timestamp).atZone(zone)
    val time = LocalTime.ofSecondOfDay(workdayStart.toLong())
    val today = local.toLocalDate()
    val date = if (local.isBefore(today.atTime(time).atZone(zone))) today.minusDays(1) else today
    // Use local workday boundaries so 23- and 25-hour DST days retain their correct span.
    val start = date.atTime(time).atZone(zone).toInstant().toEpochMilli()
    val end = date.plusDays(1).atTime(time).atZone(zone).toInstant().toEpochMilli()
    return DesktopFocusDay(workdayStart, start, end)
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun desktopFocusTimeline(services: DesktopServices, workdayStart: Int): Flow<DesktopFocusTimeline> =
    flow {
        while (true) {
            val day = desktopFocusDay(workdayStart, services.timeProvider.now())
            emit(day)
            delay((day.end - services.timeProvider.now()).coerceIn(1L, 30_000L))
        }
    }.distinctUntilChanged().flatMapLatest { day ->
        combine(services.localData.selectSessionsAfter(day.start), services.localData.selectAllLabels()) { sessions, labels ->
            val colors = labels.associate { it.name to it.colorIndex }
            val gradients = focusTimelineGradients(sessions, day.start, day.end)
            DesktopFocusTimeline(
                day,
                sessions.mapNotNull { session ->
                    projectFocusRecord(day, session, colors[session.label] ?: Label.DEFAULT_LABEL_COLOR_INDEX)
                        ?.copy(gradients = gradients[session.id].orEmpty())
                }.sortedBy { it.start },
            )
        }
    }

private fun projectFocusRecord(day: DesktopFocusDay, session: Session, colorIndex: Int): DesktopFocusRecord? {
    if (!session.isWork || session.duration <= 0) return null

    val focusMillis = session.duration.minutes.inWholeMilliseconds
    val interruptions = session.interruptions.coerceAtLeast(0).minutes.inWholeMilliseconds
    val end = session.timestamp
    val timing = session.timing?.takeIf { it.start < end }
    val start = timing?.start ?: (end - focusMillis - interruptions)
    if (start >= day.end || end <= day.start) return null

    val unknown = timing == null && interruptions > 0
    val spans = buildList {
        if (unknown) {
            // Older records have only the total interruption time. Outline the whole session.
            add(DesktopFocusSpan(start, end, outlined = true))
        } else {
            var cursor = start
            for (pause in timing?.pauses.orEmpty().sortedBy { it.start }) {
                val pauseStart = (start + pause.start.coerceIn(0, end - start)).coerceAtLeast(cursor)
                val pauseEnd = start + pause.end.coerceIn(0, end - start)
                if (pauseEnd <= pauseStart) continue
                if (pauseStart > cursor) add(DesktopFocusSpan(cursor, pauseStart, outlined = false))
                add(DesktopFocusSpan(pauseStart, pauseEnd, outlined = true))
                cursor = pauseEnd
            }
            if (cursor < end) add(DesktopFocusSpan(cursor, end, outlined = false))
        }
    }
    val pauseMillis = if (unknown) interruptions else spans.filter { it.outlined }.sumOf { it.end - it.start }
    val workdayFocusMillis = if (start >= day.start && end <= day.end) {
        focusMillis
    } else {
        val visible = spans.filter { !it.outlined || unknown }.sumOf {
            (minOf(it.end, day.end) - maxOf(it.start, day.start)).coerceAtLeast(0L)
        }
        minOf(visible, focusMillis)
    }

    return DesktopFocusRecord(
        session.id, start, end, session.label, colorIndex, focusMillis, workdayFocusMillis, pauseMillis, unknown, spans,
    )
}

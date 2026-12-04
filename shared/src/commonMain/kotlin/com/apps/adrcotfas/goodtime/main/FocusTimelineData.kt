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
package com.apps.adrcotfas.goodtime.main

import com.apps.adrcotfas.goodtime.common.Time
import com.apps.adrcotfas.goodtime.common.plus
import com.apps.adrcotfas.goodtime.data.model.Label
import com.apps.adrcotfas.goodtime.data.model.Session
import kotlinx.datetime.DatePeriod
import kotlin.time.Duration.Companion.minutes

internal data class FocusTimelineDay(val start: Long, val end: Long) {
    fun fraction(timestamp: Long): Float = ((timestamp - start).toDouble() / (end - start)).toFloat()
}

internal fun focusTimelineDay(workdayStart: Int): FocusTimelineDay {
    val now = Time.currentDateTime()
    return FocusTimelineDay(
        start = Time.startOfTodayAdjusted(workdayStart, now),
        end = Time.startOfTodayAdjusted(workdayStart, now.plus(DatePeriod(days = 1))),
    )
}

internal data class FocusTimeline(
    val segments: List<FocusTimelineSegment> = emptyList(),
    val totalMillisByLabel: Map<String, Long> = emptyMap(),
) {
    val totalMillis = totalMillisByLabel.values.sum()
}

internal data class FocusTimelineSegment(
    val sessionId: Long,
    val start: Long,
    val end: Long,
    val focusMillis: Long,
    val top: Float,
    val bottom: Float,
    val label: String,
    val colorIndex: Int,
)

internal fun buildFocusTimeline(
    day: FocusTimelineDay,
    sessions: List<Session>,
    labels: List<Label>,
): FocusTimeline {
    val colors = labels.associate { it.name to it.colorIndex }
    val totalMillisByLabel = mutableMapOf<String, Long>()
    val segments =
        sessions.mapNotNull { session ->
            if (!session.isWork || session.duration <= 0) return@mapNotNull null

            val focusMillis = session.duration.minutes.inWholeMilliseconds
            val end = session.timestamp
            val start = end - focusMillis - session.interruptions.coerceAtLeast(0).minutes.inWholeMilliseconds
            val visibleStart = maxOf(start, day.start)
            val visibleEnd = minOf(end, day.end)
            if (visibleEnd <= visibleStart) return@mapNotNull null

            val todayMillis = minOf(focusMillis, visibleEnd - visibleStart)
            totalMillisByLabel[session.label] = totalMillisByLabel.getOrElse(session.label) { 0L } + todayMillis
            FocusTimelineSegment(
                sessionId = session.id,
                start = start,
                end = end,
                focusMillis = focusMillis,
                top = day.fraction(visibleStart),
                bottom = day.fraction(visibleEnd),
                label = session.label,
                colorIndex = colors[session.label] ?: Label.DEFAULT_LABEL_COLOR_INDEX,
            )
        }.sortedBy { it.top }

    return FocusTimeline(segments, totalMillisByLabel)
}

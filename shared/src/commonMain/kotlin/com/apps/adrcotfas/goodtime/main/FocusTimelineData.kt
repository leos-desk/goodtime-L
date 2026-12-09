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
import com.apps.adrcotfas.goodtime.data.model.Label
import com.apps.adrcotfas.goodtime.data.model.Session
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

internal data class FocusTimelineDay(val start: Long, val end: Long) {
    fun fraction(timestamp: Long): Float = ((timestamp - start).toDouble() / (end - start)).toFloat()
}

internal fun focusTimelineDay(workdayStart: Int): FocusTimelineDay {
    val zone = TimeZone.currentSystemDefault()
    val date = Time.workdayDate(Clock.System.now().toEpochMilliseconds(), workdayStart, zone)
    return FocusTimelineDay(
        start = Time.workdayStart(date, workdayStart, zone),
        end = Time.workdayStart(date.plus(DatePeriod(days = 1)), workdayStart, zone),
    )
}

internal data class FocusTimeline(
    val segments: List<FocusTimelineSegment> = emptyList(),
    val totalMillisByLabel: Map<String, Long> = emptyMap(),
    val pauseGaps: List<FocusTimelinePause> = emptyList(),
) {
    val totalMillis = totalMillisByLabel.values.sum()
}

internal data class FocusTimelinePause(
    val range: ClosedFloatingPointRange<Float>,
    val colorIndex: Int,
)

internal data class FocusTimelineSegment(
    val sessionId: Long,
    val start: Long,
    val end: Long,
    val focusMillis: Long,
    val top: Float,
    val bottom: Float,
    val label: String,
    val colorIndex: Int,
    val partStart: Long,
    val hasPauseGaps: Boolean,
    val hasUnknownPauses: Boolean,
    val gradient: FocusTimelineGradient? = null,
) {
    val selectionKey get() = sessionId to partStart
}

internal fun buildFocusTimeline(
    day: FocusTimelineDay,
    sessions: List<Session>,
    labels: List<Label>,
): FocusTimeline {
    val colors = labels.associate { it.name to it.colorIndex }
    val totalMillisByLabel = mutableMapOf<String, Long>()
    val gaps = mutableListOf<FocusTimelinePause>()
    val gradients = focusTimelineGradients(sessions, day.start, day.end)
    val segments = buildList {
        for (session in sessions) {
            if (!session.isWork || session.duration <= 0) continue

            val focusMillis = session.duration.minutes.inWholeMilliseconds
            val end = session.timestamp
            val timing = session.timing?.takeIf { it.start < end }
            val start = session.startTimestamp
            if (start >= day.end || end <= day.start) continue

            val colorIndex = colors[session.label] ?: Label.DEFAULT_LABEL_COLOR_INDEX
            val pauses = timing?.pauses.orEmpty()
            val hasUnknownPauses = timing == null && session.interruptions > 0
            var visibleFocus = 0L

            fun addFocusPart(partStart: Long, partEnd: Long) {
                val visibleStart = maxOf(partStart, day.start)
                val visibleEnd = minOf(partEnd, day.end)
                if (visibleEnd <= visibleStart) return
                visibleFocus += visibleEnd - visibleStart
                add(
                    FocusTimelineSegment(
                        sessionId = session.id,
                        start = start,
                        end = end,
                        focusMillis = focusMillis,
                        top = day.fraction(visibleStart),
                        bottom = day.fraction(visibleEnd),
                        label = session.label,
                        colorIndex = colorIndex,
                        partStart = partStart,
                        hasPauseGaps = pauses.isNotEmpty(),
                        hasUnknownPauses = hasUnknownPauses,
                        gradient = gradients[session.id]?.get(visibleStart),
                    ),
                )
            }

            var cursor = start
            for (pause in pauses.sortedBy { it.start }) {
                val pauseStart = (start + pause.start.coerceIn(0, end - start)).coerceAtLeast(cursor)
                val pauseEnd = start + pause.end.coerceIn(0, end - start)
                if (pauseEnd <= pauseStart) continue

                addFocusPart(cursor, pauseStart)
                val visiblePauseStart = maxOf(pauseStart, day.start)
                val visiblePauseEnd = minOf(pauseEnd, day.end)
                if (visiblePauseEnd > visiblePauseStart) {
                    gaps.add(
                        FocusTimelinePause(
                            range = day.fraction(visiblePauseStart)..day.fraction(visiblePauseEnd),
                            colorIndex = colorIndex,
                        ),
                    )
                }
                cursor = pauseEnd
            }
            addFocusPart(cursor, end)
            if (visibleFocus > 0) {
                // Keep the saved minute total for complete sessions and clip partial ones to the day's focus time.
                val todayMillis = if (start >= day.start && end <= day.end) focusMillis else minOf(focusMillis, visibleFocus)
                totalMillisByLabel[session.label] = totalMillisByLabel.getOrElse(session.label) { 0L } + todayMillis
            }
        }
    }

    return FocusTimeline(segments.sortedBy { it.top }, totalMillisByLabel, gaps)
}

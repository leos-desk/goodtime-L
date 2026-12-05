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

import com.apps.adrcotfas.goodtime.data.model.PauseInterval
import com.apps.adrcotfas.goodtime.data.model.Session
import com.apps.adrcotfas.goodtime.data.model.SessionTiming
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FocusTimelineDataTest {
    @Test
    fun pauseSplitsFocusWithoutChangingTheRecordedTotal() {
        val session = session(timing = SessionTiming(0, listOf(PauseInterval(600_000, 900_000))))
        val timeline = buildFocusTimeline(FocusTimelineDay(0, 1_800_000), listOf(session), emptyList())

        assertEquals(listOf(0f, 0.5f), timeline.segments.map { it.top })
        assertEquals(listOf(1f / 3f, 1f), timeline.segments.map { it.bottom })
        assertEquals((1f / 3f)..0.5f, timeline.pauseGaps.single().range)
        assertEquals(timeline.segments.first().colorIndex, timeline.pauseGaps.single().colorIndex)
        assertEquals(2, timeline.segments.map { it.selectionKey }.distinct().size)
        assertEquals(1_500_000L, timeline.totalMillis)
    }

    @Test
    fun workingDayBoundaryInsidePauseExcludesOnlyTheFocusOutsideTheDay() {
        val session = session(timing = SessionTiming(0, listOf(PauseInterval(600_000, 900_000))))
        val timeline = buildFocusTimeline(FocusTimelineDay(750_000, 1_800_000), listOf(session), emptyList())

        assertEquals(900_000L, timeline.totalMillis)
        assertEquals(1, timeline.segments.size)
        assertEquals(0f..(1f / 7f), timeline.pauseGaps.single().range)
    }

    @Test
    fun oldRecordsWithOnlyThePauseTotalKeepTheirStatistics() {
        val timeline = buildFocusTimeline(FocusTimelineDay(0, 1_800_000), listOf(session()), emptyList())

        assertTrue(timeline.segments.single().hasUnknownPauses)
        assertTrue(timeline.pauseGaps.isEmpty())
        assertEquals(1_500_000L, timeline.totalMillis)
    }

    private fun session(timing: SessionTiming? = null) = Session.create(
        timestamp = 1_800_000,
        duration = 25,
        interruptions = 5,
        label = "Study",
        isWork = true,
        timing = timing,
    )
}

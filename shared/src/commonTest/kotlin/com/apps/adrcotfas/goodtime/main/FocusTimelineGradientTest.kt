// SPDX-License-Identifier: GPL-3.0-or-later
package com.apps.adrcotfas.goodtime.main

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.apps.adrcotfas.goodtime.bl.TimerRuntimeState
import com.apps.adrcotfas.goodtime.bl.TimerState
import com.apps.adrcotfas.goodtime.data.model.PauseInterval
import com.apps.adrcotfas.goodtime.data.model.Session
import com.apps.adrcotfas.goodtime.data.model.SessionTiming
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

class FocusTimelineGradientTest {
    @Test
    fun bothThemesDarkenFromTheStartToTheEndOfTheGroup() {
        val gradient = FocusTimelineGradient(1f, 0f, 1f)
        for ((dark, base) in listOf(true to Color(0xFF62B491), false to Color(0xFF297756))) {
            val start = gradient.shade(base, dark, gradient.from)
            val end = gradient.shade(base, dark, gradient.to)
            assertTrue(start.luminance() > base.luminance())
            assertTrue(end.luminance() < base.luminance())
        }
    }

    @Test
    fun sameLabelSharesGradientAtThirtyMinutesButResetsAtThirtyOne() {
        val first = session(1, 10, 30)
        val different = session(2, 45, 10, label = "reading")
        val next = session(3, 70, 30)
        val later = session(4, 131, 30)
        val gradients = focusTimelineGradients(listOf(later, different, first, next), 0, 180.ms)

        val before = gradients.getValue(1).getValue(10.ms)
        val after = gradients.getValue(3).getValue(70.ms)
        val reset = gradients.getValue(4).getValue(131.ms)
        assertEquals(before.to, after.from)
        assertEquals(before.strength, after.strength)
        assertEquals(0f, reset.from)
        assertNotEquals(before.strength, reset.strength)
        assertFalse(gradients.containsKey(2))
    }

    @Test
    fun pauseDoesNotAdvanceColorAndClippingUsesTheWorkday() {
        val withPause = session(1, 5, 50, pauseStart = 20, pauseLength = 12)
        val gradients = focusTimelineGradients(listOf(withPause), 15.ms, 60.ms).getValue(1)

        assertEquals(setOf(15.ms, 37.ms), gradients.keys)
        val before = gradients.getValue(15.ms)
        val after = gradients.getValue(37.ms)
        assertEquals(0f, before.from)
        assertEquals(before.to, after.from)
        assertEquals(1f, after.to)
        assertTrue(before.strength in 0f..1f)
    }

    @Test
    fun pauseClockReportsOnlyTheCurrentPauseWithAnHourFieldWhenNeeded() {
        val paused = TimerRuntimeState(state = TimerState.PAUSED, lastPauseTime = 1000L, timeSpentPaused = 20_000L)
        assertEquals("00:00", formatCurrentPause(paused.currentPauseMillis(1000L)))
        assertEquals("00:01", formatCurrentPause(paused.currentPauseMillis(2999L)))
        assertEquals("1:04:07", formatCurrentPause(paused.currentPauseMillis(3_848_000L)))
        assertEquals(0L, paused.copy(state = TimerState.RUNNING).currentPauseMillis(2500L))
        assertEquals(0L, paused.copy(lastPauseTime = 3000L).currentPauseMillis(3000L))
    }

    private fun session(
        id: Long, start: Int, duration: Int, label: String = "focus",
        pauseStart: Int = 0, pauseLength: Int = 0,
    ) = Session(
        id = id, timestamp = (start + duration + pauseLength).ms, duration = duration.toLong(),
        interruptions = pauseLength.toLong(), label = label, notes = "", isWork = true, isArchived = false,
        timing = SessionTiming(start.ms, if (pauseLength == 0) emptyList()
            else listOf(PauseInterval(pauseStart.ms, (pauseStart + pauseLength).ms))),
    )

    private val Int.ms get() = minutes.inWholeMilliseconds
}

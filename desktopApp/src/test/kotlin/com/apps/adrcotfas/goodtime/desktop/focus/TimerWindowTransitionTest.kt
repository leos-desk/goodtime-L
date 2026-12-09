// SPDX-License-Identifier: GPL-3.0-or-later
package com.apps.adrcotfas.goodtime.desktop.focus

import com.apps.adrcotfas.goodtime.bl.TimerRuntimeState
import com.apps.adrcotfas.goodtime.bl.TimerState
import com.apps.adrcotfas.goodtime.bl.TimerType
import com.apps.adrcotfas.goodtime.data.settings.DesktopTimerWindowSwitch
import com.apps.adrcotfas.goodtime.data.settings.DesktopWindowPreferences
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class TimerWindowTransitionTest {
    private val idle = TimerRuntimeState()
    private val running = TimerRuntimeState(startTime = 100L, state = TimerState.RUNNING)
    private val finished = running.copy(state = TimerState.FINISHED)

    @Test
    fun oldSettingsDefaultToOffAndNewSettingsRoundTrip() {
        val old = Json.decodeFromString<DesktopWindowPreferences>("""{"miniAlwaysOnTop":false}""")
        assertFalse(old.standardAlwaysOnTop)
        assertFalse(old.miniAlwaysOnTop)
        assertEquals(DesktopTimerWindowSwitch.Off, old.timerWindowSwitch)

        val updated = old.copy(standardAlwaysOnTop = true, timerWindowSwitch = DesktopTimerWindowSwitch.UltraMini)
        assertEquals(updated, Json.decodeFromString<DesktopWindowPreferences>(Json.encodeToString(updated)))
    }

    @Test
    fun offLeavesManualWindowModesAlone() {
        val transition = TimerWindowTransition()
        val preference = DesktopTimerWindowSwitch.Off
        assertNull(transition.update(idle, preference, visible = true))
        assertNull(transition.update(running, preference, visible = true))
        assertNull(transition.update(finished, preference, visible = true))
    }

    @Test
    fun miniStaysCompactOnPauseAndResumeAndRestoresOnceAtCompletion() {
        val transition = TimerWindowTransition()
        val preference = DesktopTimerWindowSwitch.Mini
        assertNull(transition.update(idle, preference, visible = true))
        assertEquals(FocusWindowMode.Mini, transition.update(running, preference, visible = true))
        assertNull(transition.update(running.copy(state = TimerState.PAUSED), preference, visible = true))
        assertNull(transition.update(running.copy(lastStartTime = 500L), preference, visible = true))
        assertEquals(FocusWindowMode.Standard, transition.update(finished, preference, visible = true))
        assertNull(transition.update(idle, preference, visible = true))
    }

    @Test
    fun ultraKeepsTheNextAutomaticSessionCompactAndRestoresOnReset() {
        val transition = TimerWindowTransition()
        val preference = DesktopTimerWindowSwitch.UltraMini
        transition.update(idle, preference, visible = true)
        assertEquals(FocusWindowMode.Ultra, transition.update(running, preference, visible = true))
        val automaticallyStartedBreak = running.copy(startTime = 500L, type = TimerType.BREAK)
        assertEquals(FocusWindowMode.Ultra, transition.update(automaticallyStartedBreak, preference, visible = true))
        assertEquals(FocusWindowMode.Standard, transition.update(idle, preference, visible = true))
    }

    @Test
    fun restoredSessionAndNewSessionStartedFromTheTrayDoNotTriggerSwitches() {
        val transition = TimerWindowTransition()
        val preference = DesktopTimerWindowSwitch.UltraMini
        assertNull(transition.update(running, preference, visible = true))
        assertNull(transition.update(finished, preference, visible = true))
        assertNull(transition.update(running.copy(startTime = 200L), preference, visible = false))
        assertNull(transition.update(idle, preference, visible = true))
    }
}

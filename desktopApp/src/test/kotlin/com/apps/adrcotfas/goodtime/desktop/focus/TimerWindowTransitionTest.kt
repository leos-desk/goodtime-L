// SPDX-License-Identifier: GPL-3.0-or-later
package com.apps.adrcotfas.goodtime.desktop.focus

import com.apps.adrcotfas.goodtime.bl.Event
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
    private val running = TimerRuntimeState(startTime = 100L, lastStartTime = 100L, state = TimerState.RUNNING)
    private val start = Event.Start(runtimeState = running)
    private val finished = Event.Finished(TimerType.FOCUS)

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
    fun offAllowsManualMiniAndRestoresStandardWhenTimerFinishes() {
        val transition = TimerWindowTransition()
        val preference = DesktopTimerWindowSwitch.Off
        assertNull(transition.update(start, preference, FocusWindowMode.Standard, visible = true))
        assertEquals(FocusWindowMode.Standard, transition.update(finished, preference, FocusWindowMode.Mini, visible = true))
        assertEquals(FocusWindowMode.Standard, transition.update(Event.Reset, preference, FocusWindowMode.Mini, visible = true))
    }

    @Test
    fun miniStaysCompactOnPauseAndResumeAndRestoresOnceAtCompletion() {
        val transition = TimerWindowTransition()
        val preference = DesktopTimerWindowSwitch.Mini
        assertEquals(FocusWindowMode.Mini, transition.update(start, preference, FocusWindowMode.Standard, visible = true))
        assertNull(transition.update(Event.Pause(), preference, FocusWindowMode.Mini, visible = true))
        val resume = Event.Start(runtimeState = running.copy(lastStartTime = 500L))
        assertNull(transition.update(resume, preference, FocusWindowMode.Standard, visible = true))
        assertEquals(FocusWindowMode.Standard, transition.update(finished, preference, FocusWindowMode.Mini, visible = true))
        assertNull(transition.update(Event.Reset, preference, FocusWindowMode.Standard, visible = true))
    }

    @Test
    fun ultraRestoresBeforeChainedAutoStartAndManualStartCanCompactAgain() {
        val transition = TimerWindowTransition()
        val preference = DesktopTimerWindowSwitch.UltraMini
        assertEquals(FocusWindowMode.Ultra, transition.update(start, preference, FocusWindowMode.Standard, visible = true))
        val autoFinish = finished.copy(autostartNextSession = true)
        assertEquals(FocusWindowMode.Standard, transition.update(autoFinish, preference, FocusWindowMode.Ultra, visible = true))
        val autoStart = Event.Start(autoStarted = true, runtimeState = running.copy(type = TimerType.BREAK))
        assertNull(transition.update(autoStart, preference, FocusWindowMode.Standard, visible = true))
        assertEquals(FocusWindowMode.Ultra, transition.update(start, preference, FocusWindowMode.Standard, visible = true))
        assertEquals(FocusWindowMode.Standard, transition.update(Event.Reset, preference, FocusWindowMode.Ultra, visible = true))
    }

    @Test
    fun hiddenStartDoesNotShrinkAndFinishedHiddenMiniRestoresItsMode() {
        val transition = TimerWindowTransition()
        val preference = DesktopTimerWindowSwitch.UltraMini
        assertNull(transition.update(start, preference, FocusWindowMode.Standard, visible = false))
        assertEquals(FocusWindowMode.Standard, transition.update(finished, preference, FocusWindowMode.Mini, visible = false))
    }
}

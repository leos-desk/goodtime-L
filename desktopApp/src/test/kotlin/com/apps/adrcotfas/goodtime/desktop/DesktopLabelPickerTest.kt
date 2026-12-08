// SPDX-License-Identifier: GPL-3.0-or-later
package com.apps.adrcotfas.goodtime.desktop

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.apps.adrcotfas.goodtime.data.settings.SoundData
import com.apps.adrcotfas.goodtime.desktop.focus.DesktopSounds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DesktopLabelPickerTest {
    @Test
    fun keepsSearchAndAtLeastOneTagVisibleInShortTimerWindows() {
        assertEquals(126.dp, timerLabelPickerHeight(180.dp, 74.dp, searchable = true, hasCreateRow = true))
        assertEquals(94.dp, timerLabelPickerHeight(94.dp, 74.dp, searchable = true, hasCreateRow = true))
        assertEquals(220.dp, timerLabelPickerHeight(300.dp, 220.dp, searchable = true, hasCreateRow = true))
        assertEquals(85.dp, timerLabelPickerHeight(180.dp, 74.dp, searchable = false, hasCreateRow = true))
    }

    @Test
    fun positionsTimerAboveTheLabelAndClampsAtTheLeftEdge() {
        val position = LabelPickerPosition(LabelPickerPlacement.AboveCentered, 7, 6)
        assertEquals(
            IntOffset(6, 63),
            position.calculatePosition(IntRect(40, 230, 120, 254), IntSize(680, 550), LayoutDirection.Ltr, IntSize(196, 160)),
        )
    }

    @Test
    fun positionsHistoryBelowAndFlipsNearTheBottom() {
        val position = LabelPickerPosition(LabelPickerPlacement.BelowRight, 6, 6)
        val viewport = IntSize(680, 550)
        val menu = IntSize(196, 160)
        assertEquals(
            IntOffset(298, 195),
            position.calculatePosition(IntRect(400, 155, 494, 189), viewport, LayoutDirection.Ltr, menu),
        )
        assertEquals(
            IntOffset(298, 288),
            position.calculatePosition(IntRect(400, 454, 494, 488), viewport, LayoutDirection.Ltr, menu),
        )
    }

    @Test
    fun everyAndroidNotificationToneIsPackagedAsDecodableAudio() {
        val tones = DesktopSounds.notifications
        assertEquals(75, tones.size)
        assertEquals(tones.size, tones.distinctBy { it.uriString }.size)
        for (tone in tones + SoundData()) {
            DesktopSounds.open(tone).use { audio ->
                assertTrue(audio.frameLength > 0L, tone.name)
                assertTrue(audio.read(ByteArray(audio.format.frameSize)) > 0, tone.name)
            }
        }
    }
}

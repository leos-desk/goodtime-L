// SPDX-License-Identifier: GPL-3.0-or-later
package com.apps.adrcotfas.goodtime.desktop

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apps.adrcotfas.goodtime.ui.bodyFontFamily

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DesktopTooltip(
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (!enabled || label.isBlank()) {
        content()
        return
    }
    val palette = LocalDesktopPalette.current
    val shape = RoundedCornerShape(6.dp)
    TooltipArea(
        modifier = modifier,
        delayMillis = 540,
        tooltip = {
            Text(
                label,
                Modifier.shadow(4.dp, shape)
                    .background(palette.raisedPanel, shape)
                    .border(1.dp, palette.border, shape)
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                style = TextStyle(color = palette.ink, fontFamily = bodyFontFamily(), fontSize = 12.sp),
            )
        },
        content = content,
    )
}

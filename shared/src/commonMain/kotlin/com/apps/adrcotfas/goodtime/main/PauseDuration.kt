// SPDX-License-Identifier: GPL-3.0-or-later
package com.apps.adrcotfas.goodtime.main

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apps.adrcotfas.goodtime.bl.TimerRuntimeState
import com.apps.adrcotfas.goodtime.bl.isPaused
import goodtime_productivity.shared.generated.resources.Res
import goodtime_productivity.shared.generated.resources.main_pause
import goodtime_productivity.shared.generated.resources.roboto_mono
import org.jetbrains.compose.resources.Font
import org.jetbrains.compose.resources.stringResource

fun TimerRuntimeState.currentPauseMillis(elapsedRealtime: Long): Long =
    if (state.isPaused) (elapsedRealtime - lastPauseTime).coerceAtLeast(0L) else 0L

internal fun formatCurrentPause(millis: Long): String {
    val seconds = millis.coerceAtLeast(0L) / 1000
    val minutes = (seconds / 60 % 60).toString().padStart(2, '0')
    val tail = "$minutes:${(seconds % 60).toString().padStart(2, '0')}"
    return if (seconds >= 3600) "${seconds / 3600}:$tail" else tail
}

@Composable
fun PauseDurationText(
    elapsedMillis: () -> Long,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    fontSize: TextUnit = 14.sp,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    shadow: Shadow? = null,
) {
    val elapsed = formatCurrentPause(elapsedMillis())
    val label = stringResource(Res.string.main_pause)
    Row(
        modifier.clearAndSetSemantics { contentDescription = "$label $elapsed" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 5.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            repeat(2) {
                Box(Modifier.size(2.dp, if (compact) 6.dp else 8.dp).background(color, RoundedCornerShape(1.dp)))
            }
        }
        if (!compact) {
            Text(label, maxLines = 1, style = TextStyle(color = color, fontSize = fontSize, shadow = shadow))
        }
        Text(
            elapsed, maxLines = 1, softWrap = false,
            style = TextStyle(
                color = color,
                fontSize = fontSize,
                fontFamily = FontFamily(Font(Res.font.roboto_mono, FontWeight.Medium)),
                fontWeight = FontWeight.Medium,
                shadow = shadow,
            ),
        )
    }
}

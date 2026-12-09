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

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.selection.toggleable
import com.apps.adrcotfas.goodtime.desktop.DesktopTooltip
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apps.adrcotfas.goodtime.desktop.LocalDesktopPalette
import com.apps.adrcotfas.goodtime.ui.bodyFontFamily

internal enum class FocusSymbol(
    val outline: String,
    val fill: String = "",
) {
    Brand("M6 3h12M6 21h12M8 3v4l4 5-4 5v4M16 3v4l-4 5 4 5v4M21 5v14"),
    Mini("M5 4h14a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2zM12 12h5a1 1 0 0 1 1 1v3a1 1 0 0 1-1 1h-5a1 1 0 0 1-1-1v-3a1 1 0 0 1 1-1z"),
    Ultra("M5 8h14v8H5zM9 12h6"),
    Pin("M15 3l6 6-4 1-3 5-1 4-4-4-5 5m5-5-4-4 4-1 5-3z"),
    Pinned("M15 3l6 6-4 1-3 5-1 4-4-4-5 5m5-5-4-4 4-1 5-3z", "M15 3l6 6-4 1-3 5-1 4-8-8 4-1 5-3z"),
    ExitFull("M4 9h5V4m11 5h-5V4M9 20v-5H4m11 5v-5h5"),
    Full("M8 4H4v4m12-4h4v4M4 16v4h4m12-4v4h-4"),
    Minimize("M4 12h16"),
    Maximize("M5 5h14v14H5z"),
    Restore("M8 5h11v11M5 8h11v11H5z"),
    Close("M6 6l12 12M18 6 6 18"),
    Timer("M20 12a8 8 0 1 1-16 0 8 8 0 0 1 16 0M12 7v5l3 2"),
    Statistics("M4 20V10m5 10V5m6 15v-8m5 8V3"),
    History("M8 6h12M8 12h12M8 18h12M4 6h.01M4 12h.01M4 18h.01"),
    Tags("M3 4h9l9 9-8 8-10-10zM9 8a1 1 0 1 1-2 0 1 1 0 0 1 2 0"),
    Sync("M4 8h16l-4-4M20 16H4l4 4"),
    Settings("M15 12a3 3 0 1 1-6 0 3 3 0 0 1 6 0M12 3v2m0 14v2m9-9h-2M5 12H3m15.4-6.4L17 7m-10 10-1.4 1.4m12.8 0L17 17M7 7 5.6 5.6"),
    Reset("M3 11a9 9 0 1 1 2.7 7.4M3 5v6h6"),
    Play("", "M8 5l12 7-12 7z"),
    Pause("M9 5v14M15 5v14"),
    Finish("M6 6l10 6-10 6zM18 6v12"),
    AddMinute("M3 12h9M7.5 7.5v9M15 9l4-3v12"),
    ChevronDown("M5 9l7 7 7-7"),
}

@Composable
internal fun FocusIcon(
    symbol: FocusSymbol,
    color: Color,
    size: Dp = 20.dp,
    strokeWidth: Float = 1.65f,
) {
    val (outline, fill) = remember(symbol) {
        fun path(data: String): Path? = data.takeIf { it.isNotEmpty() }?.let {
            PathParser().parsePathString(it).toPath()
        }
        path(symbol.outline) to path(symbol.fill)
    }
    Canvas(Modifier.size(size)) {
        scale(this.size.width / 24f, this.size.height / 24f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            outline?.let {
                drawPath(it, color, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            fill?.let { drawPath(it, color) }
        }
    }
}

@Composable
internal fun FocusText(
    text: String,
    size: Int,
    color: Color,
    modifier: Modifier = Modifier,
    line: Int = size,
    weight: FontWeight = FontWeight.Normal,
    spacing: Float = 0f,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = TextStyle(
            fontFamily = bodyFontFamily(),
            fontWeight = weight,
            fontSize = size.sp,
            color = color,
            lineHeight = line.sp,
            letterSpacing = spacing.sp,
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun FocusButton(
    name: String,
    symbol: FocusSymbol,
    modifier: Modifier,
    shape: Shape,
    background: Color,
    foreground: Color,
    hoverBackground: Color,
    hoverForeground: Color,
    iconSize: Dp,
    strokeWidth: Float = 1.65f,
    enabled: Boolean = true,
    showTooltip: Boolean = true,
    keyboardFocusOnly: Boolean = false,
    checked: Boolean? = null,
    action: () -> Unit,
) {
    val palette = LocalDesktopPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    var pointerFocus by remember { mutableStateOf(false) }
    val focusTracking = if (keyboardFocusOnly) {
        Modifier.onPointerEvent(PointerEventType.Press, PointerEventPass.Initial) { pointerFocus = true }
            .onFocusChanged { if (!it.hasFocus) pointerFocus = false }
            .onPreviewKeyEvent { pointerFocus = false; false }
    } else Modifier
    val activation = if (checked == null) {
        Modifier.clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = action)
    } else {
        Modifier.toggleable(checked, interaction, indication = null, enabled = enabled, role = Role.Switch) { action() }
    }
    val button: @Composable () -> Unit = {
        Box(
            Modifier.fillMaxSize()
                .clip(shape)
                .background(if (hovered && enabled) hoverBackground else background)
                .then(if (focused && !pointerFocus) Modifier.border(1.dp, palette.primary, shape) else Modifier)
                .then(focusTracking)
                .hoverable(interaction, enabled)
                .then(activation)
                .semantics { contentDescription = name },
            contentAlignment = Alignment.Center,
        ) {
            FocusIcon(
                symbol,
                color = if (hovered && enabled) hoverForeground else foreground,
                size = if (pressed) iconSize * 0.96f else iconSize,
                strokeWidth = strokeWidth,
            )
        }
    }
    if (showTooltip) DesktopTooltip(name, modifier, content = button) else Box(modifier) { button() }
}

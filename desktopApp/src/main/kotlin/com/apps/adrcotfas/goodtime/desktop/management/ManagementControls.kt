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

package com.apps.adrcotfas.goodtime.desktop.management

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.apps.adrcotfas.goodtime.desktop.desktopText
import com.apps.adrcotfas.goodtime.desktop.LocalDesktopPalette
import com.apps.adrcotfas.goodtime.desktop.desktopSwitchThumbPosition
import com.apps.adrcotfas.goodtime.ui.bodyFontFamily

internal val ControlShape = RoundedCornerShape(6.dp)

internal val softText: Color
    @Composable get() = if (LocalDesktopPalette.current.background == Color.Black) Color(0xFF89938D) else Color(0xFF626D66)

@Composable
internal fun DText(
    value: String,
    size: Int = 13,
    color: Color = LocalDesktopPalette.current.ink,
    modifier: Modifier = Modifier,
    weight: FontWeight = FontWeight.Normal,
    lines: Int = Int.MAX_VALUE,
    align: TextAlign = TextAlign.Start,
) {
    Text(
        value,
        modifier,
        color = color,
        fontSize = size.sp,
        fontFamily = bodyFontFamily(),
        fontWeight = weight,
        lineHeight = (size * 1.4).sp,
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
        textAlign = align,
    )
}

internal enum class ButtonStyle { Outline, Primary, Subtle, QuietOutline }

@Composable
internal fun DButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: ButtonStyle = ButtonStyle.Outline,
    enabled: Boolean = true,
    color: Color = LocalDesktopPalette.current.ink,
    size: Int = 13,
    height: Dp = 34.dp,
) {
    val palette = LocalDesktopPalette.current
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    val background = when {
        style == ButtonStyle.Primary -> if (hovered) Color.White.copy(alpha = .09f) else Color.Transparent
        hovered && enabled -> palette.control
        style == ButtonStyle.Outline -> palette.panel
        else -> Color.Transparent
    }
    val border = when {
        focused -> palette.primary
        style == ButtonStyle.Outline -> palette.border
        style == ButtonStyle.QuietOutline -> palette.divider
        else -> Color.Transparent
    }
    Box(
        modifier.height(height).clip(ControlShape)
            .background(if (style == ButtonStyle.Primary) palette.primary else Color.Transparent)
            .background(background)
            .border(1.dp, border, ControlShape)
            .onFocusChanged { focused = it.isFocused }
            .hoverable(source, enabled)
            .clickable(source, null, enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (style == ButtonStyle.Primary) 16.dp else if (style == ButtonStyle.Subtle || style == ButtonStyle.QuietOutline) 9.dp else 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        val ink = if (style == ButtonStyle.Primary) palette.onPrimary else color
        DText(label, size, if (enabled) ink else ink.copy(alpha = .4f), weight = if (style == ButtonStyle.Primary) FontWeight.SemiBold else FontWeight.Normal, lines = 1)
    }
}

@Composable
internal fun DDivider(modifier: Modifier = Modifier) {
    Spacer(modifier.fillMaxWidth().height(1.dp).background(LocalDesktopPalette.current.divider))
}

@Composable
internal fun DSwitch(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    settings: Boolean = false,
    enabled: Boolean = true,
) {
    val palette = LocalDesktopPalette.current
    val shape = RoundedCornerShape(12.dp)
    val width = if (settings) 36.dp else 32.dp
    val height = if (settings) 21.dp else 18.dp
    val thumb = if (settings) 13.dp else 10.dp
    val thumbPosition by desktopSwitchThumbPosition(checked, 0.dp, width - 8.dp - thumb)
    var focused by remember { mutableStateOf(false) }
    Box(
        Modifier.size(width, height).clip(shape)
            .background(if (checked && enabled) palette.primary else if (settings) palette.raisedPanel else palette.control)
            .border(1.dp, if (focused || checked && enabled) palette.primary else palette.border, shape)
            .semantics { contentDescription = label }
            .onFocusChanged { focused = it.isFocused }
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 4.dp),
    ) {
        Spacer(
            Modifier.align(Alignment.CenterStart).offset(x = thumbPosition)
                .size(thumb).background(if (checked && enabled) palette.onPrimary else softText, CircleShape),
        )
    }
}

@Composable
internal fun DSegments(values: List<String>, selected: Int, select: (Int) -> Unit, compact: Boolean = false) {
    val palette = LocalDesktopPalette.current
    Row(
        Modifier.background(palette.panel, ControlShape).border(1.dp, palette.divider, ControlShape).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        values.forEachIndexed { index, value ->
            val active = index == selected
            val shape = RoundedCornerShape(4.dp)
            val source = remember { MutableInteractionSource() }
            val hovered by source.collectIsHoveredAsState()
            Box(
                Modifier.height(if (compact) 28.dp else 25.dp)
                    .clip(shape)
                    .background(if (active) palette.control else if (hovered) palette.raisedPanel else Color.Transparent)
                    .hoverable(source).clickable(role = Role.Tab) { select(index) }
                    .padding(horizontal = if (compact) 13.dp else 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                DText(value, 12, if (active) palette.primary else palette.sub, weight = if (active) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

@Composable
internal fun DInput(
    label: String,
    value: String,
    change: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    height: Dp = 34.dp,
    align: TextAlign = TextAlign.Start,
) {
    val palette = LocalDesktopPalette.current
    var focused by remember { mutableStateOf(false) }
    BasicTextField(
        value = value,
        onValueChange = change,
        modifier = modifier.height(height)
            .background(palette.panel, ControlShape)
            .border(1.dp, if (focused) palette.primary else palette.border, ControlShape)
            .semantics { contentDescription = label }
            .onFocusChanged { focused = it.isFocused },
        textStyle = TextStyle(fontFamily = bodyFontFamily(), fontSize = 13.sp, color = palette.ink, textAlign = align),
        singleLine = true,
        cursorBrush = SolidColor(palette.primary),
        decorationBox = { input ->
            Box(Modifier.fillMaxSize().padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty() && placeholder.isNotEmpty()) DText(placeholder, color = softText, lines = 1)
                input()
            }
        },
    )
}

@Composable
internal fun <T> DChoice(
    label: String,
    selected: T,
    values: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val palette = LocalDesktopPalette.current
    var expanded by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val title = values.firstOrNull { it.first == selected }?.second.orEmpty()
    Box {
        Row(
            modifier.height(34.dp).clip(ControlShape).background(palette.panel)
                .border(1.dp, if (focused || expanded) palette.primary else palette.border, ControlShape)
                .semantics { contentDescription = label }
                .onFocusChanged { focused = it.isFocused }
                .clickable(enabled = enabled, role = Role.DropdownList) { expanded = true }
                .padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f, fill = modifier != Modifier)) {
                if (modifier == Modifier) {
                    val widest = values.maxByOrNull { it.second.length }?.second.orEmpty()
                    DText(widest, modifier = Modifier.alpha(0f).clearAndSetSemantics {}, lines = 1)
                }
                DText(title, color = if (enabled) palette.ink else softText, lines = 1)
            }
            DIcon("down", palette.sub, 11.dp)
        }
        DropdownMenu(expanded, { expanded = false }, modifier = Modifier.heightIn(max = 330.dp).border(1.dp, palette.border, ControlShape), containerColor = palette.raisedPanel, shape = ControlShape) {
            values.forEach { (value, text) ->
                DropdownMenuItem(
                    text = { DText(text, color = if (value == selected) palette.primary else palette.ink) },
                    onClick = { expanded = false; onSelect(value) },
                )
            }
        }
    }
}

@Composable
internal fun DIcon(name: String, color: Color, size: Dp = 17.dp) {
    Canvas(Modifier.size(size)) {
        val scale = this.size.width / 24f
        val stroke = Stroke(1.7f * scale, cap = StrokeCap.Round)
        fun line(vararg points: Int) {
            val path = Path().apply {
                moveTo(points[0] * scale, points[1] * scale)
                for (i in 2 until points.size step 2) lineTo(points[i] * scale, points[i + 1] * scale)
            }
            drawPath(path, color, style = stroke)
        }
        fun circle(radius: Int) = drawCircle(color, radius * scale, Offset(12 * scale, 12 * scale), style = stroke)
        fun rectangle(bottom: Int) = drawRoundRect(
            color, Offset(3 * scale, 4 * scale),
            androidx.compose.ui.geometry.Size(18 * scale, (bottom - 4) * scale),
            androidx.compose.ui.geometry.CornerRadius(2 * scale), style = stroke,
        )
        when (name) {
            "clock" -> { circle(8); line(12, 7, 12, 12, 15, 14) }
            "appearance" -> { rectangle(20); line(3, 8, 21, 8) }
            "notification" -> {
                val bell = Path().apply {
                    moveTo(6 * scale, 10 * scale)
                    cubicTo(6 * scale, 2 * scale, 18 * scale, 2 * scale, 18 * scale, 10 * scale)
                    lineTo(18 * scale, 15 * scale); lineTo(20 * scale, 17 * scale)
                    lineTo(4 * scale, 17 * scale); lineTo(6 * scale, 15 * scale); close()
                }
                drawPath(bell, color, style = stroke); line(10, 20, 14, 20)
            }
            "window" -> { rectangle(18); line(8, 21, 16, 21); line(12, 18, 12, 21) }
            "backup" -> {
                drawOval(color, Offset(4 * scale, 2 * scale), androidx.compose.ui.geometry.Size(16 * scale, 6 * scale), style = stroke)
                line(4, 5, 4, 19); line(20, 5, 20, 19)
                for (y in listOf(12, 19)) {
                    val arc = Path().apply {
                        moveTo(4 * scale, y * scale)
                        cubicTo(4 * scale, (y + 4) * scale, 20 * scale, (y + 4) * scale, 20 * scale, y * scale)
                    }
                    drawPath(arc, color, style = stroke)
                }
            }
            "about" -> { circle(9); line(12, 11, 12, 17); drawCircle(color, scale, Offset(12 * scale, 7 * scale)) }
            "sync" -> { line(4, 8, 20, 8, 16, 4); line(20, 16, 4, 16, 8, 20) }
            "check" -> line(5, 12, 10, 17, 19, 7)
            "right" -> line(9, 6, 15, 12, 9, 18)
            "down" -> line(6, 9, 12, 15, 18, 9)
            "hourglass" -> { line(6, 3, 18, 3); line(6, 21, 18, 21); line(8, 3, 8, 7, 16, 17, 16, 21); line(16, 3, 16, 7, 8, 17, 8, 21); line(21, 5, 21, 19) }
        }
    }
}

internal data class DConfirmation(val title: String, val message: String, val action: String, val confirm: () -> Unit)

@Composable
internal fun DConfirm(confirmation: DConfirmation, dismiss: () -> Unit) {
    val palette = LocalDesktopPalette.current
    val shape = RoundedCornerShape(12.dp)
    Dialog(onDismissRequest = dismiss) {
        Column(
            Modifier.width(400.dp).background(palette.panel, shape).border(1.dp, palette.border, shape).padding(26.dp),
        ) {
            DText(confirmation.title, 20, weight = FontWeight.SemiBold)
            Spacer(Modifier.height(16.dp))
            DText(confirmation.message, color = softText)
            Spacer(Modifier.height(24.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.End)) {
                DButton(desktopText("取消"), dismiss, style = ButtonStyle.Subtle, color = palette.sub)
                DButton(confirmation.action, { dismiss(); confirmation.confirm() }, color = palette.error)
            }
        }
    }
}

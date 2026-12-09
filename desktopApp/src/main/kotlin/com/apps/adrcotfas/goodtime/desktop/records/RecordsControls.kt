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

package com.apps.adrcotfas.goodtime.desktop.records

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apps.adrcotfas.goodtime.data.model.Label
import com.apps.adrcotfas.goodtime.data.model.isDefault
import com.apps.adrcotfas.goodtime.desktop.desktopText
import com.apps.adrcotfas.goodtime.desktop.DesktopLabelPicker
import com.apps.adrcotfas.goodtime.desktop.DesktopTooltip
import com.apps.adrcotfas.goodtime.desktop.LabelPickerOption
import com.apps.adrcotfas.goodtime.desktop.LabelPickerPlacement
import com.apps.adrcotfas.goodtime.desktop.LocalDesktopPalette
import com.apps.adrcotfas.goodtime.records.RecordsPeriod
import com.apps.adrcotfas.goodtime.ui.bodyFontFamily
import com.apps.adrcotfas.goodtime.ui.getLabelColor
import kotlin.math.roundToLong

internal val RecordsPeriod.text
    get() = when (this) {
        RecordsPeriod.Today -> desktopText("今天")
        RecordsPeriod.Week -> desktopText("本周")
        RecordsPeriod.Month -> desktopText("本月")
        RecordsPeriod.All -> desktopText("全部")
    }

internal fun labelText(name: String) = if (name == Label.DEFAULT_LABEL_NAME) desktopText("无标签") else name
internal fun minutesText(minutes: Long) = if (minutes >= 60) "${minutes / 60}h ${minutes % 60}m" else "${minutes}m"
internal fun hoursText(hours: Double): String {
    val rounded = (hours * 10).roundToLong()
    return if (rounded % 10 == 0L) "${rounded / 10}h" else "${rounded / 10}.${rounded % 10}h"
}

internal val recordsMuted: Color
    @Composable get() = if (LocalDesktopPalette.current.background == Color.Black) Color(0xFF89938D) else Color(0xFF626D66)

@Composable
internal fun RecordText(
    text: String,
    size: Int = 12,
    color: Color = LocalDesktopPalette.current.ink,
    weight: FontWeight = FontWeight.Normal,
    modifier: Modifier = Modifier,
    lineHeight: Int = (size * 1.5).toInt(),
    overflow: TextOverflow = TextOverflow.Ellipsis,
) = Text(
    text = text,
    modifier = modifier,
    style = TextStyle(
        fontFamily = bodyFontFamily(), color = color, fontWeight = weight,
        fontSize = size.sp, lineHeight = lineHeight.sp,
    ),
    maxLines = 1,
    overflow = overflow,
    softWrap = false,
)

@Composable
internal fun RecordTitle(text: String) = RecordText(text, 26, weight = FontWeight.SemiBold, lineHeight = 36)

@Composable
internal fun Hairline(color: Color = LocalDesktopPalette.current.divider) {
    Box(Modifier.fillMaxWidth().height(1.dp).background(color))
}

@Composable
internal fun RecordButton(
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    fill: Color = Color.Transparent,
    hover: Color = LocalDesktopPalette.current.control,
    border: Color = Color.Transparent,
    radius: Dp = 6.dp,
    outlineFocus: Boolean = false,
    tooltip: Boolean = false,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val input = remember { MutableInteractionSource() }
    val hovered by input.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(radius)
    DesktopTooltip(label, enabled = tooltip) {
        Box(
            modifier
                .formOutline(focused && outlineFocus, LocalDesktopPalette.current.primary)
                .clip(shape)
                .background(if (enabled && hovered) hover else fill)
                .border(1.dp, if (focused && !outlineFocus) LocalDesktopPalette.current.primary else border, shape)
                .onFocusChanged { focused = it.isFocused }
                .hoverable(input, enabled)
                .clickable(interactionSource = input, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) { content() }
    }
}

@Composable
internal fun <T> RecordSelect(
    label: String,
    selected: T,
    choices: List<T>,
    text: (T) -> String,
    modifier: Modifier = Modifier,
    fill: Color = LocalDesktopPalette.current.panel,
    height: Dp = 34.dp,
    outlineFocus: Boolean = false,
    onChange: (T) -> Unit,
) {
    val palette = LocalDesktopPalette.current
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        RecordSelectTrigger(label, text(selected), fill, height, outlineFocus, onClick = { expanded = true })
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = RoundedCornerShape(6.dp),
            containerColor = palette.raisedPanel,
            tonalElevation = 0.dp,
        ) {
            choices.forEach { option ->
                RecordButton(
                    text(option),
                    Modifier.fillMaxWidth().height(30.dp),
                    fill = if (selected == option) palette.control else Color.Transparent,
                    radius = 4.dp,
                    onClick = { onChange(option); expanded = false },
                ) { RecordText(text(option), modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) }
            }
        }
    }
}

@Composable
internal fun RecordLabelSelect(
    label: String,
    selected: String?,
    names: List<String>,
    labels: Map<String, Label>,
    modifier: Modifier = Modifier,
    onChange: (String?) -> Unit,
) {
    val allLabels = desktopText("全部标签")
    val options = listOf(LabelPickerOption(null, allLabels, null)) + names.map { name ->
        val colorIndex = labels[name]?.colorIndex ?: Label.DEFAULT_LABEL_COLOR_INDEX
        LabelPickerOption(name, labelText(name), MaterialTheme.getLabelColor(colorIndex))
    }
    DesktopLabelPicker(
        options, labels.values.count { !it.isArchived && !it.isDefault() }, selected, LabelPickerPlacement.BelowRight,
        onSelect = onChange, modifier = modifier,
    ) { open ->
        RecordSelectTrigger(label, selected?.let(::labelText) ?: allLabels, onClick = open)
    }
}

@Composable
internal fun RecordSelectTrigger(
    label: String,
    value: String,
    fill: Color = LocalDesktopPalette.current.panel,
    height: Dp = 34.dp,
    outlineFocus: Boolean = false,
    onClick: () -> Unit,
) {
    val palette = LocalDesktopPalette.current
    RecordButton(label, Modifier.fillMaxWidth().height(height), fill = fill, border = palette.border, outlineFocus = outlineFocus, onClick = onClick) {
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RecordText(value, modifier = Modifier.weight(1f))
            RecordIcon(RecordsIcon.Down, palette.ink, 10.dp)
        }
    }
}

@Composable
internal fun RecordInput(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier,
    fill: Color,
    placeholder: String = "",
    leading: RecordsIcon? = null,
    trailingButton: (@Composable () -> Unit)? = null,
    singleLine: Boolean = true,
    readOnly: Boolean = false,
    outlineFocus: Boolean = false,
    selectPrefix: Int = 0,
    trailingOnHover: Boolean = false,
    onSubmit: (() -> Unit)? = null,
) {
    val palette = LocalDesktopPalette.current
    val shape = RoundedCornerShape(6.dp)
    var focused by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf(TextFieldValue(value)) }
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val displayed = input.copy(text = value)
    val selectionColors = if (outlineFocus) FormTextSelection else LocalTextSelectionColors.current
    CompositionLocalProvider(LocalTextSelectionColors provides selectionColors) {
        BasicTextField(
            displayed,
            { next ->
                input = next
                if (next.text != value) onChange(next.text)
            },
            modifier
                .formOutline(focused && outlineFocus, palette.primary)
                .background(fill, shape)
                .border(1.dp, if (focused && !outlineFocus) palette.primary else palette.border, shape)
                .onFocusChanged {
                    if (it.isFocused && !focused && selectPrefix > 0) {
                        input = input.copy(text = value, selection = TextRange(0, selectPrefix.coerceAtMost(value.length)))
                    }
                    focused = it.isFocused
                }
                .hoverable(hover, enabled = trailingOnHover)
                .onPreviewKeyEvent { event ->
                    if (!focused || onSubmit == null || event.type != KeyEventType.KeyDown ||
                        (event.key != Key.Enter && event.key != Key.NumPadEnter)
                    ) return@onPreviewKeyEvent false
                    onSubmit()
                    true
                }
                .semantics { contentDescription = label },
            singleLine = singleLine,
            readOnly = readOnly,
            textStyle = TextStyle(fontFamily = bodyFontFamily(), color = palette.ink, fontSize = 12.sp, lineHeight = 18.sp),
            cursorBrush = SolidColor(palette.primary),
            visualTransformation = if (outlineFocus && focused && !displayed.selection.collapsed) {
                VisualTransformation { original ->
                    TransformedText(
                        buildAnnotatedString {
                            append(original)
                            addStyle(SpanStyle(color = Color.White), displayed.selection.min, displayed.selection.max)
                        },
                        OffsetMapping.Identity,
                    )
                }
            } else VisualTransformation.None,
            decorationBox = { field ->
                Row(
                    Modifier.padding(horizontal = 10.dp, vertical = if (singleLine) 0.dp else 9.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
                ) {
                    if (leading != null) RecordIcon(leading, recordsMuted, 16.dp)
                    Box(Modifier.weight(1f)) {
                        if (value.isEmpty() && !focused) RecordText(placeholder, color = recordsMuted)
                        field()
                    }
                    if (!trailingOnHover || hovered || focused) trailingButton?.invoke()
                }
            },
        )
    }
}

private val FormTextSelection = Color(0xFF0078D7).let { TextSelectionColors(it, it) }

private fun Modifier.formOutline(visible: Boolean, color: Color): Modifier =
    if (!visible) this else drawWithContent {
        drawContent()
        val extension = 2.dp.toPx()
        drawRoundRect(
            color,
            topLeft = Offset(-extension, -extension),
            size = Size(size.width + extension * 2, size.height + extension * 2),
            cornerRadius = CornerRadius(8.dp.toPx()),
            style = Stroke(1.dp.toPx()),
        )
    }

internal enum class RecordsIcon { Search, Edit, Left, Right, Down, Up, Calendar, Clock }

@Composable
internal fun RecordIcon(icon: RecordsIcon, color: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        scale(this.size.width / 24f, this.size.height / 24f, pivot = Offset.Zero) {
            fun line(vararg points: Pair<Int, Int>) {
                val path = Path().apply {
                    moveTo(points.first().first.toFloat(), points.first().second.toFloat())
                    points.drop(1).forEach { (x, y) -> lineTo(x.toFloat(), y.toFloat()) }
                }
                drawPath(path, color, style = Stroke(width = 1.55f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            when (icon) {
                RecordsIcon.Search -> {
                    drawCircle(color, 6.5f, Offset(10.5f, 10.5f), style = Stroke(1.55f))
                    line(16 to 16, 20 to 20)
                }
                RecordsIcon.Edit -> {
                    line(4 to 20, 9 to 19, 20 to 8, 16 to 4, 5 to 15, 4 to 20)
                    line(14 to 6, 18 to 10)
                }
                RecordsIcon.Left -> line(15 to 6, 9 to 12, 15 to 18)
                RecordsIcon.Right -> line(9 to 6, 15 to 12, 9 to 18)
                RecordsIcon.Down -> line(4 to 9, 12 to 16, 20 to 9)
                RecordsIcon.Up -> line(4 to 16, 12 to 9, 20 to 16)
                RecordsIcon.Calendar -> {
                    drawRect(color, Offset(5f, 6f), Size(14f, 13f), style = Stroke(1.55f))
                    line(5 to 10, 19 to 10)
                    line(9 to 4, 9 to 8)
                    line(15 to 4, 15 to 8)
                }
                RecordsIcon.Clock -> {
                    drawCircle(color, 8f, Offset(12f, 12f), style = Stroke(1.55f))
                    line(12 to 7, 12 to 12, 15 to 14)
                }
            }
        }
    }
}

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

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.zIndex
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.apps.adrcotfas.goodtime.common.secondsOfDayToTimerFormat
import com.apps.adrcotfas.goodtime.desktop.desktopText
import com.apps.adrcotfas.goodtime.desktop.DesktopServices
import com.apps.adrcotfas.goodtime.desktop.LocalDesktopPalette
import com.apps.adrcotfas.goodtime.desktop.emptyTimelineTrack
import com.apps.adrcotfas.goodtime.desktop.focusRailDivider
import com.apps.adrcotfas.goodtime.main.drawOutlinedTimelinePart
import com.apps.adrcotfas.goodtime.ui.getLabelColor
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

@Composable
internal fun BoxWithConstraintsScope.FocusTimeline(
    services: DesktopServices,
    workdayStart: Int,
    compact: Boolean,
    miniature: Boolean = false,
    immersive: Boolean = false,
    onCompletionHome: Boolean = false,
    minimal: Boolean = false,
) {
    val palette = LocalDesktopPalette.current
    val source = remember(services, workdayStart) { desktopFocusTimeline(services, workdayStart) }
    val timeline by source.collectAsState(initial = null)
    val records = timeline?.records.orEmpty()
    val colors = records.associate { it.colorIndex to MaterialTheme.getLabelColor(it.colorIndex) }
    if (miniature) {
        val line = if (minimal) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f) else palette.emptyTimelineTrack
        val fill = palette.focusBackground
        val heightInset = if (minimal) 56.dp else 51.dp
        Canvas(
            Modifier.align(Alignment.TopEnd).offset(x = (-18).dp, y = 28.dp)
                .width(if (minimal) 3.dp else 1.dp).height((maxHeight - heightInset).coerceAtLeast(1.dp)),
        ) {
            if (minimal) drawSlimTimelineTrack(line) else drawRect(line)
            timeline?.day?.let {
                if (minimal) drawMinimalTimelineSegments(it, records, colors, fill)
                else drawTimelineSegments(it, records, colors, 5.dp, fill)
            }
        }
        Box(
            Modifier.align(Alignment.BottomEnd).padding(bottom = 10.dp).width(42.dp)
                .semantics { contentDescription = desktopText("今日专注时长") },
            contentAlignment = Alignment.Center,
        ) {
            FocusText(compactDuration(timeline?.total ?: 0), 9, palette.sub, line = 13)
        }
        return
    }
    val panel = rememberFocusPanel(hoverOverridesFocus = minimal)
    val rail = if (minimal) 48.dp else if (compact) 54.dp else 64.dp
    val expanded = if (compact) 248.dp else 286.dp
    val width by animateDpAsState(if (panel.open) expanded else rail, panelTween())
    val fillAmount by animateFloatAsState(if (panel.open) 1f else 0f, panelTween())
    val fill = lerp(palette.focusBackground, palette.panel, fillAmount)
    val detailsAlpha by animateFloatAsState(
        if (panel.open) 1f else 0f,
        panelTween(120, if (panel.open) 50 else 0),
    )
    val totalAlpha by animateFloatAsState(if (panel.open) 0f else 1f, panelTween(120))
    val trackTop by animateDpAsState(if (panel.open) 126.dp else 28.dp, panelTween())
    val trackBottom by animateDpAsState(if (panel.open) 58.dp else 54.dp, panelTween())
    val expandedRight = if (compact) 17.dp else 24.dp
    val trackRight by animateDpAsState(
        if (panel.open) expandedRight else if (minimal) 24.dp else if (compact) 26.dp else 30.dp,
        panelTween(),
    )
    val tickWidth = if (compact) 207.dp else 237.dp
    val rowWidth = if (compact) 132.dp else 162.dp

    var detailId by remember(timeline) { mutableStateOf<Long?>(null) }
    var detailChange by remember { mutableIntStateOf(0) }
    LaunchedEffect(panel.open, detailChange) {
        if (panel.open) delay(5000)
        detailId = null
    }
    val detail: (Long, Boolean) -> Unit = { id, visible ->
        if (visible && panel.open) {
            detailId = id
            detailChange++
        } else if (detailId == id) {
            detailId = null
        }
    }
    val day = timeline?.day
    val trackHeight = (maxHeight - trackTop - trackBottom).coerceAtLeast(1.dp)
    val border = if (immersive && panel.open) palette.border else palette.focusRailDivider
    // The collapsed hit region can overlap the 22 dp inset of the stacked completion cards.
    val layer = if (onCompletionHome && panel.open) 2f else 0f

    Box(
        Modifier.align(Alignment.CenterEnd).width(width).fillMaxHeight().clipToBounds()
            .background(fill).focusPanel(panel).focusable().zIndex(layer)
            .semantics { contentDescription = desktopText("今日专注时间线") },
    ) {
        if ((!immersive && !minimal) || panel.open) {
            Spacer(Modifier.align(Alignment.CenterStart).fillMaxHeight().width(1.dp).background(border))
        }
        val headerInset = if (compact) 15.dp else 19.dp
        if (detailsAlpha > 0f) {
            Column(
                Modifier.align(Alignment.TopEnd).offset(x = -(expanded - width), y = 22.dp)
                    .width((width - headerInset - 1.dp).coerceAtLeast(1.dp))
                    .alpha(detailsAlpha),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FocusText(desktopText("今日时间线"), 13, palette.ink, line = 18, weight = FontWeight.SemiBold)
                FocusText(compactDuration(timeline?.total ?: 0), 28, palette.ink, line = 35, spacing = -0.5f)
                FocusText(desktopText("已完成 ") + records.size + desktopText(" 轮专注"), 11, palette.sub.copy(alpha = 0.82f), line = 16)
            }
        }

        val lineColor = palette.border
        val axisColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f)
        val axisWidth = if (minimal) 3.dp else 1.dp
        Canvas(Modifier.align(Alignment.TopEnd).offset(x = -trackRight + if (minimal) axisWidth / 2 else 0.dp, y = trackTop)
            .width(axisWidth).height(trackHeight)) {
            if (minimal) {
                drawSlimTimelineTrack(axisColor)
            } else {
                drawRect(if (immersive) lineColor else palette.emptyTimelineTrack)
            }
            if (detailsAlpha > 0f) {
                val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx()))
                for (tick in 0..6) {
                    val y = size.height * tick / 6
                    drawLine(lineColor.copy(alpha = detailsAlpha * 0.65f), Offset(-tickWidth.toPx(), y),
                        Offset(size.width / 2, y), 1.dp.toPx(), pathEffect = dash)
                }
            }
            day?.let {
                if (minimal) drawMinimalTimelineSegments(it, records, colors, fill)
                else drawTimelineSegments(it, records, colors, 7.dp, fill)
            }
        }

        if (detailsAlpha > 0f && day != null) {
            for (tick in 0..6) {
                FocusText(
                    axisTime(day.workdayStart, tick),
                    10, palette.sub,
                    Modifier.align(Alignment.TopEnd)
                        .offset(x = -trackRight, y = trackTop + trackHeight * (tick / 6f) - 7.dp)
                        .width(tickWidth).alpha(detailsAlpha * 0.65f),
                    line = 14,
                )
            }

            val textHeight = 14.dp * LocalDensity.current.fontScale
            val slots = timelineLabelSlots(day, records, trackHeight, textHeight)
            for ((index, record) in records.withIndex()) {
                key(record.id) {
                    val slot = slots[index]
                    TimelineRow(
                        record,
                        colors.getValue(record.colorIndex),
                        Modifier.align(Alignment.TopEnd)
                            .offset(x = -(trackRight + 15.dp), y = trackTop + slot.top)
                            .width(rowWidth).height(slot.height).alpha(detailsAlpha),
                        enabled = panel.open,
                        detail = detail,
                    )
                }
            }

            val boundary = axisTime(day.workdayStart, 0)
            Row(
                Modifier.align(Alignment.BottomEnd).offset(x = -expandedRight).padding(bottom = 17.dp)
                    .width(tickWidth).alpha(detailsAlpha),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Spacer(Modifier.size(6.dp, 10.dp).border(1.dp, palette.sub))
                    FocusText(desktopText("暂停时段"), 10, palette.sub, line = 14)
                }
                FocusText(boundary + " – " + boundary + desktopText(" (+1日)"), 10, palette.sub, line = 14)
            }
        }
        if (totalAlpha > 0f) {
            Box(
                Modifier.align(Alignment.BottomEnd).padding(bottom = if (minimal) 28.dp else 20.dp)
                    .width(rail).alpha(totalAlpha).semantics { contentDescription = desktopText("今日专注时长") },
                contentAlignment = Alignment.Center,
            ) {
                FocusText(compactDuration(timeline?.total ?: 0), 11, palette.sub, line = 16)
            }
        }
    }

    if (day != null && panel.open) {
        records.firstOrNull { it.id == detailId }?.let { record ->
            val cardHeight = if (record.pauseMillis > 0) 120.dp else 102.dp
            val left = (maxWidth - width - 194.dp).coerceAtLeast(8.dp)
            val top = (trackTop + trackHeight * day.fraction(record.start) + 31.dp)
                .coerceIn(48.dp, (maxHeight - cardHeight - 10.dp).coerceAtLeast(48.dp))
            TimelineDetail(
                record,
                timeline?.totalsByLabel?.get(record.label) ?: 0,
                colors.getValue(record.colorIndex),
                Modifier.align(Alignment.TopStart).offset(x = left, y = top).width(184.dp).zIndex(layer),
            )
        }
    }
}

private fun DrawScope.drawSlimTimelineTrack(color: Color) {
    val x = (center.x - 0.5f).roundToInt() + 0.5f
    drawLine(color, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
}

private fun DrawScope.drawMinimalTimelineSegments(
    day: DesktopFocusDay,
    records: List<DesktopFocusRecord>,
    colors: Map<Int, Color>,
    fill: Color,
) {
    val width = 3.dp.toPx()
    val x = (center.x - width / 2).roundToInt() + width / 2
    for (record in records) {
        val color = colors.getValue(record.colorIndex)
        for (span in record.spans) {
            if (span.outlined) continue
            val top = day.fraction(span.start) * size.height
            val bottom = day.fraction(span.end) * size.height
            if (bottom <= top) continue
            drawLine(
                record.gradients[maxOf(day.start, span.start)]?.brush(color, fill.luminance() < 0.5f, top, bottom)
                    ?: SolidColor(color),
                Offset(x, top), Offset(x, bottom), width,
                cap = if (record.pauseMillis > 0 || bottom - top < width) StrokeCap.Butt else StrokeCap.Round,
            )
        }
    }
    drawTimelinePauses(day, records, colors, x, width, fill)
}

private fun DrawScope.drawTimelineSegments(
    day: DesktopFocusDay,
    records: List<DesktopFocusRecord>,
    colors: Map<Int, Color>,
    width: Dp,
    fill: Color,
) {
    val segmentWidth = width.toPx()
    val left = (size.width - segmentWidth) / 2
    val corner = CornerRadius(1.dp.toPx())
    for (record in records) {
        val color = colors.getValue(record.colorIndex)
        for (span in record.spans) {
            if (span.outlined) continue
            val start = day.fraction(span.start)
            val end = day.fraction(span.end)
            if (end <= start) continue
            val height = ((end - start) * size.height).coerceAtLeast(1.dp.toPx())
            val top = start * size.height
            val brush = record.gradients[maxOf(day.start, span.start)]?.brush(color, fill.luminance() < 0.5f, top, top + height)
                ?: SolidColor(color)
            drawRoundRect(brush, Offset(left, top), Size(segmentWidth, height), corner)
        }
    }
    drawTimelinePauses(day, records, colors, center.x, segmentWidth, fill)
}

private fun DrawScope.drawTimelinePauses(
    day: DesktopFocusDay,
    records: List<DesktopFocusRecord>,
    colors: Map<Int, Color>,
    x: Float,
    width: Float,
    fill: Color,
) {
    for (record in records) {
        val color = colors.getValue(record.colorIndex)
        for (span in record.spans) {
            if (!span.outlined) continue
            val top = day.fraction(span.start) * size.height
            val bottom = day.fraction(span.end) * size.height
            if (bottom <= top) continue
            // Preserve a visible hollow center even when the actual pause maps to less than three pixels.
            val length = (bottom - top).coerceAtLeast(3f).coerceAtMost(size.height)
            val start = ((top + bottom - length) / 2).coerceIn(0f, size.height - length)
            drawRect(fill, Offset(x - width / 2, start), Size(width, length))
            drawOutlinedTimelinePart(x, start, start + length, width, color)
        }
    }
}

private data class TimelineLabelSlot(val top: Dp, val height: Dp)

private fun timelineLabelSlots(
    day: DesktopFocusDay,
    records: List<DesktopFocusRecord>,
    track: Dp,
    textHeight: Dp,
): List<TimelineLabelSlot> {
    val limit = track.value
    val minimum = textHeight.value.coerceAtMost(limit)
    val minimumTotal = minimum * records.size
    val naturalHeights = records.map {
        ((day.fraction(it.end) - day.fraction(it.start)) * limit).coerceAtLeast(minimum)
    }
    val extraHeight = naturalHeights.sum() - minimumTotal
    val fits = minimumTotal <= limit
    val heightScale = if (extraHeight > 0f) ((limit - minimumTotal) / extraHeight).coerceIn(0f, 1f) else 0f
    val heights = naturalHeights.map { minimum + (it - minimum) * heightScale }
    var remaining = heights.sum()
    var previousBottom = 0f

    return records.mapIndexed { index, record ->
        val height = heights[index]
        val center = (day.fraction(record.start) + day.fraction(record.end)) * limit / 2f
        val top = if (fits) {
            // Reserve space for the remaining labels so adjacent short records stay legible.
            (center - height / 2).coerceIn(previousBottom, (limit - remaining).coerceAtLeast(previousBottom))
        } else {
            (center - height / 2).coerceIn(0f, (limit - height).coerceAtLeast(0f))
        }
        remaining -= height
        previousBottom = top + height
        TimelineLabelSlot(top.dp, height.dp)
    }
}

@Composable
private fun TimelineRow(
    record: DesktopFocusRecord,
    color: Color,
    modifier: Modifier,
    enabled: Boolean,
    detail: (Long, Boolean) -> Unit,
) {
    val palette = LocalDesktopPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val showDetail by rememberUpdatedState(detail)
    LaunchedEffect(hovered, focused) { showDetail(record.id, hovered || focused) }
    val shape = RoundedCornerShape(3.dp)
    val label = focusLabelName(record.label)
    Box(
        modifier.zIndex(if (hovered || focused) 1f else 0f).clip(shape).clipToBounds()
            .background(lerp(palette.panel, color, if (hovered || focused) 0.28f else 0.14f))
            .then(if (focused) Modifier.border(1.dp, palette.primary, shape) else Modifier)
            .hoverable(interaction, enabled)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button) { detail(record.id, true) }
            .semantics { contentDescription = label + " " + wallTime(record.start) + desktopText(" 至 ") + wallTime(record.end) },
        contentAlignment = Alignment.CenterStart,
    ) {
        Spacer(Modifier.align(Alignment.CenterStart).fillMaxHeight().width(2.dp).background(color))
        FocusText(label, 10, palette.ink, Modifier.padding(start = 10.dp, end = 7.dp), line = 12)
    }
}

@Composable
private fun TimelineDetail(record: DesktopFocusRecord, total: Long, color: Color, modifier: Modifier) {
    val text = Color(0xFFF0EFF1)
    val secondary = Color(0xFFD1CFD2)
    val shape = RoundedCornerShape(10.dp)
    val background = Color(0xFF1F1E20)
    Box(modifier.shadow(12.dp, shape).clip(shape).background(background).border(1.dp, Color(0xFF38373A), shape)) {
        Canvas(Modifier.matchParentSize()) {
            drawRect(color, size = Size(2.dp.toPx(), size.height))
        }
        Column(Modifier.padding(horizontal = 13.dp, vertical = 11.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Spacer(Modifier.size(7.dp).background(color, CircleShape))
                FocusText(focusLabelName(record.label), 12, text, line = 16, weight = FontWeight.Medium)
            }
            Spacer(Modifier.height(8.dp))
            val items = buildList {
                add(desktopText("起止时间") to (wallTime(record.start) + " – " + wallTime(record.end)))
                add(desktopText("本次专注") to chineseDuration(record.focusMillis))
                add(desktopText("今日累计") to compactDuration(total))
                if (record.pauseMillis > 0) {
                    val duration = chineseDuration(record.pauseMillis)
                    add(desktopText("暂停") to if (record.pausePositionUnknown) duration + desktopText(" · 位置未知") else duration)
                }
            }
            for ((name, value) in items) {
                Row(Modifier.fillMaxWidth().height(18.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    FocusText(name, 11, secondary, line = 18)
                    FocusText(value, 11, text, line = 18)
                }
            }
        }
    }
}

private fun axisTime(workdayStart: Int, tick: Int): String =
    secondsOfDayToTimerFormat((workdayStart + tick * 4 * 3600) % 86400)

private val wallTimeFormat = DateTimeFormatter.ofPattern("HH:mm")
private fun wallTime(timestamp: Long): String =
    Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).format(wallTimeFormat)

private fun compactDuration(millis: Long): String {
    val minutes = millis.milliseconds.inWholeMinutes
    val hours = minutes / 60
    val remainder = minutes % 60
    return when {
        hours == 0L -> remainder.toString() + "m"
        else -> hours.toString() + "h " + remainder + "m"
    }
}

private fun chineseDuration(millis: Long): String {
    val minutes = millis.milliseconds.inWholeMinutes
    val hours = minutes / 60
    val remainder = minutes % 60
    return when {
        minutes == 0L -> desktopText("不足 1 分钟")
        hours == 0L -> remainder.toString() + desktopText(" 分钟")
        remainder == 0L -> hours.toString() + desktopText(" 小时")
        else -> hours.toString() + desktopText(" 小时 ") + remainder + desktopText(" 分钟")
    }
}

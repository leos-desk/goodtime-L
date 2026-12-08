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
import androidx.compose.foundation.HorizontalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import com.apps.adrcotfas.goodtime.desktop.desktopText
import com.apps.adrcotfas.goodtime.desktop.LocalDesktopPalette
import com.apps.adrcotfas.goodtime.records.AnnualRecords
import com.apps.adrcotfas.goodtime.records.RecordsCalendar
import com.apps.adrcotfas.goodtime.records.RecordsPeriod
import com.apps.adrcotfas.goodtime.records.monthCaption
import com.apps.adrcotfas.goodtime.records.weekdayCaption
import com.apps.adrcotfas.goodtime.ui.bodyFontFamily
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.floor
import kotlinx.coroutines.launch

private val darkHeat = listOf(0xFF171D1A, 0xFF204D3D, 0xFF397D63, 0xFF60B18E, 0xFF89D6B8).map(::Color)
private val lightHeat = listOf(0xFFE4EAE5, 0xFFB9DDCC, 0xFF7DBCA3, 0xFF409777, 0xFF176B53).map(::Color)
private val daySize = 15.dp
private val dayGap = 4.dp
private val weekStep = daySize + dayGap

@Composable
internal fun AnnualHeatmap(annual: AnnualRecords, calendar: RecordsCalendar, period: RecordsPeriod, label: String?) {
    val palette = LocalDesktopPalette.current
    val heatColors = if (palette.background == Color.Black) darkHeat else lightHeat
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val stepPx = with(LocalDensity.current) { weekStep.toPx() }

    LaunchedEffect(calendar.today, calendar.weekStart, calendar.workdayStart, period, label) {
        var previous = 0
        var initial = true
        snapshotFlow { scroll.maxValue }.collect { end ->
            if (end != Int.MAX_VALUE) {
                if (initial || scroll.value >= previous - 1) scroll.scrollTo(end)
                initial = false
                previous = end
            }
        }
    }
    Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
        SectionTitle(desktopText("专注热力图"), desktopText("最近一年"))
        Spacer(Modifier.height(9.dp))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val compact = maxWidth <= 440.dp
            val summaryColumns = if (maxWidth <= 320.dp) 2 else 4
            val summaryWidth = maxOf(164.dp, maxWidth * 0.39f)
            val gridModifier = Modifier
                .semantics { contentDescription = desktopText("最近365天专注热力图，可左右滚动") }
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val destination = when (event.key) {
                        Key.MoveHome -> 0
                        Key.MoveEnd -> scroll.maxValue
                        else -> return@onPreviewKeyEvent false
                    }
                    scope.launch { scroll.scrollTo(destination) }
                    true
                }
                .focusable()
                .pointerInput(stepPx) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.type != PointerEventType.Scroll) continue
                            for (change in event.changes) {
                                val delta = change.scrollDelta
                                if (abs(delta.y) > abs(delta.x) && scroll.dispatchRawDelta(delta.y * stepPx) != 0f) change.consume()
                            }
                        }
                    }
                }
            val calendarGrid: @Composable (Modifier) -> Unit = { modifier ->
                Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Column(
                        Modifier.width(14.dp).padding(top = 21.dp),
                        verticalArrangement = Arrangement.spacedBy(dayGap),
                    ) {
                        repeat(7) { index ->
                            Box(Modifier.height(daySize), contentAlignment = Alignment.CenterStart) {
                                if (index % 2 == 0) RecordText(
                                    weekdayCaption(calendar.weekStart.plus(index.toLong()), narrow = true),
                                    10, recordsMuted,
                                )
                            }
                        }
                    }
                    Column(Modifier.weight(1f).then(gridModifier).clipToBounds()) {
                        val weeks = remember(annual.days) { annual.days.chunked(7) }
                        val months = remember(annual.days) {
                            val first = annual.days.filterNotNull().first().first
                            val captions = annual.days.mapIndexedNotNull { index, day ->
                                day?.first?.takeIf { it == first || it.dayOfMonth == 1 }?.let { index / 7 to it.monthValue }
                            }
                            captions.filterIndexed { index, (column, _) ->
                                index == captions.lastIndex || captions[index + 1].first - column >= 2
                            }
                        }
                        Column(Modifier.fillMaxWidth().horizontalScroll(scroll)) {
                            Box(Modifier.width(weekStep * weeks.size - dayGap).height(21.dp)) {
                                months.forEach { (column, month) ->
                                    Box(Modifier.offset(x = weekStep * column, y = 1.dp)) {
                                        RecordText(monthCaption(month), 10, recordsMuted, modifier = Modifier.width(27.dp))
                                    }
                                }
                            }
                            Row(Modifier.padding(end = 2.dp), horizontalArrangement = Arrangement.spacedBy(dayGap)) {
                                weeks.forEach { week ->
                                    Column(verticalArrangement = Arrangement.spacedBy(dayGap)) {
                                        week.forEach { day ->
                                            if (day == null) Spacer(Modifier.size(daySize))
                                            else HeatCell(day.first, day.second, calendar.today, heatColors)
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(3.dp))
                        }
                        HorizontalScrollbar(
                            rememberScrollbarAdapter(scroll), Modifier.fillMaxWidth().height(10.dp),
                            style = recordsScrollbar(5),
                        )
                    }
                }
            }
            if (compact) {
                Column {
                    calendarGrid(Modifier.fillMaxWidth())
                    Spacer(Modifier.height(12.dp))
                    Hairline()
                    HeatSummary(annual, Modifier.fillMaxWidth().padding(start = 20.dp, top = 12.dp), summaryColumns, true)
                }
            } else {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    calendarGrid(Modifier.weight(1f))
                    Row(Modifier.width(summaryWidth)) {
                        Box(Modifier.width(1.dp).height(103.dp).background(palette.divider))
                        HeatSummary(annual, Modifier.weight(1f).padding(start = 18.dp), 2, false)
                    }
                }
            }
        }
        Spacer(Modifier.height(5.dp))
        Row(
            Modifier.fillMaxWidth().height(23.dp).padding(start = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                RecordText(desktopText("少"), 10, recordsMuted)
                heatColors.forEach { color -> Box(Modifier.size(9.dp).background(color, RoundedCornerShape(2.dp))) }
                RecordText(desktopText("多"), 10, recordsMuted)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                val end = scroll.maxValue != Int.MAX_VALUE && scroll.value < scroll.maxValue - 1
                for ((direction, icon) in listOf(-1 to RecordsIcon.Left, 1 to RecordsIcon.Right)) {
                    val enabled = if (direction < 0) scroll.value > 0 else end
                    RecordButton(
                        if (direction < 0) desktopText("查看较早记录") else desktopText("查看较新记录"),
                        Modifier.size(23.dp), enabled = enabled, radius = 4.dp,
                        onClick = {
                            val jump = maxOf(stepPx, floor(scroll.viewportSize / stepPx - 1) * stepPx).toInt()
                            scope.launch { scroll.animateScrollTo((scroll.value + direction * jump).coerceIn(0, scroll.maxValue)) }
                        },
                    ) { RecordIcon(icon, palette.sub.copy(alpha = if (enabled) 1f else 0.32f), 14.dp) }
                }
                RecordButton(
                    desktopText("回到今天"), Modifier.height(23.dp).width(30.dp), enabled = end, radius = 4.dp,
                    onClick = { scope.launch { scroll.animateScrollTo(scroll.maxValue) } },
                ) { RecordText(desktopText("今天"), 11, palette.sub.copy(alpha = if (end) 1f else 0.32f)) }
            }
        }
        Spacer(Modifier.height(14.dp))
        Hairline()
    }
}

@Composable
private fun HeatCell(date: LocalDate, minutes: Long, today: LocalDate, colors: List<Color>) {
    val palette = LocalDesktopPalette.current
    val color = colors[if (minutes == 0L) 0 else (minutes / 100 + 1).coerceAtMost(4).toInt()]
    val label = if (date == today) desktopText("{0} · 今天", date) else date.toString()
    val duration = if (minutes < 60) desktopText("{0} 分钟", minutes) else desktopText("{0} 小时 {1} 分钟", minutes / 60, minutes % 60)
    val input = remember { MutableInteractionSource() }
    val hover by input.collectIsHoveredAsState()
    val shape = RoundedCornerShape(3.dp)
    RecordsTooltip(label, duration, Modifier.size(daySize)) {
        Box(
            Modifier.size(daySize).background(color, shape).hoverable(input)
                .semantics { contentDescription = "$label · $duration" },
        ) {
            if (hover) Box(Modifier.size(daySize).border(1.dp, palette.primary, shape))
            if (date == today) {
                Canvas(Modifier.size(daySize)) {
                    val edge = 1.5.dp.toPx()
                    drawRoundRect(
                        palette.primary, Offset(-edge, -edge), Size(size.width + edge * 2, size.height + edge * 2),
                        CornerRadius(4.dp.toPx()), style = Stroke(1.dp.toPx()),
                    )
                }
            }
        }
    }
}

@Composable
private fun HeatSummary(annual: AnnualRecords, modifier: Modifier, columns: Int, compact: Boolean) {
    val peak = annual.peak
    val values = listOf(
        Triple(desktopText("专注天数"), annual.activeDays.toString(), desktopText("/ 365 天")),
        Triple(desktopText("当前连续"), annual.currentStreak.toString(), desktopText("天")),
        Triple(desktopText("最长连续"), annual.longestStreak.toString(), desktopText("天")),
        Triple(
            if (peak == null) desktopText("最高单日") else desktopText("最高单日 · {0}", peak.first.format(DateTimeFormatter.ofPattern("MM/dd"))),
            peak?.second?.let(::minutesText) ?: "—", "",
        ),
    )
    val muted = recordsMuted
    val palette = LocalDesktopPalette.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 18.dp)) {
        values.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp)) {
                row.forEach { (title, count, unit) ->
                    Column(Modifier.weight(1f)) {
                        RecordText(title, if (compact) 10 else 11, muted, overflow = TextOverflow.Visible)
                        Spacer(Modifier.height(5.dp))
                        Text(
                            buildAnnotatedString {
                                append(count)
                                if (unit.isNotEmpty()) withStyle(SpanStyle(color = muted, fontSize = if (compact) 9.sp else 10.sp)) {
                                    append(" $unit")
                                }
                            },
                            style = TextStyle(
                                fontFamily = bodyFontFamily(), fontSize = if (compact) 16.sp else 19.sp,
                                lineHeight = 22.sp, color = palette.ink, letterSpacing = (-0.35).sp,
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

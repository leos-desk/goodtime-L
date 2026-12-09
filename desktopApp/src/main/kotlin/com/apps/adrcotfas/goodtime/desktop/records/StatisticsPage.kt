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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apps.adrcotfas.goodtime.data.model.Label
import com.apps.adrcotfas.goodtime.desktop.desktopText
import com.apps.adrcotfas.goodtime.desktop.LocalDesktopPalette
import com.apps.adrcotfas.goodtime.records.RecordEntry
import com.apps.adrcotfas.goodtime.records.RecordsCalendar
import com.apps.adrcotfas.goodtime.records.RecordsColumns
import com.apps.adrcotfas.goodtime.records.RecordsPeriod
import com.apps.adrcotfas.goodtime.records.RecordsTrend
import com.apps.adrcotfas.goodtime.records.annualRecords
import com.apps.adrcotfas.goodtime.records.statisticsFor
import com.apps.adrcotfas.goodtime.ui.bodyFontFamily
import com.apps.adrcotfas.goodtime.ui.getLabelColor
import java.time.format.DateTimeFormatter
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val recordDate = DateTimeFormatter.ofPattern("uuuu.MM.dd")
internal val recordTime = DateTimeFormatter.ofPattern("HH:mm")

@Composable
internal fun StatisticsPage(entries: List<RecordEntry>, labels: List<Label>, calendar: RecordsCalendar) {
    val palette = LocalDesktopPalette.current
    var period by remember { mutableStateOf(RecordsPeriod.Week) }
    var label by remember { mutableStateOf<String?>(null) }
    val labelsByName = remember(labels) { labels.associateBy { it.name } }
    val labelNames = remember(labels, entries) {
        (labels.map { it.name } + entries.filter { it.session.isWork }.map { it.session.label }).distinct()
    }
    val selected = label?.takeIf { it in labelNames }
    val usedDefault = remember(entries) { entries.any { it.session.isWork && it.session.label == Label.DEFAULT_LABEL_NAME } }
    val legend = labelNames.filter { it != Label.DEFAULT_LABEL_NAME || usedDefault || labelNames.size == 1 }
    val locale = com.apps.adrcotfas.goodtime.desktop.LocalDesktopLocale.current
    val stats by produceState(statisticsFor(emptyList(), calendar, period, selected), entries, calendar, period, selected, locale) {
        value = withContext(Dispatchers.Default) { statisticsFor(entries, calendar, period, selected) }
    }
    val annual by produceState(annualRecords(emptyList(), calendar, selected), entries, calendar, selected) {
        value = withContext(Dispatchers.Default) { annualRecords(entries, calendar, selected) }
    }
    val scroll = rememberScrollState()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Match the viewport breakpoints of the D1.7 standard window.
        val compact = maxWidth < 896.dp
        val narrow = maxWidth < 676.dp
        val gutter = when {
            narrow -> 16.dp
            compact -> 26.dp
            else -> 40.dp
        }
        val chartGap = if (compact) 22.dp else 36.dp
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(start = gutter, end = gutter + 10.dp, top = 26.dp, bottom = 16.dp),
        ) {
            Row(Modifier.fillMaxWidth().height(39.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                RecordTitle(desktopText("统计"))
                Row(
                    Modifier.background(palette.panel, RoundedCornerShape(6.dp))
                        .border(1.dp, palette.divider, RoundedCornerShape(6.dp)).padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    RecordsPeriod.entries.forEach { segment ->
                        RecordButton(
                            segment.text,
                            Modifier.size(if (narrow) 44.dp else 54.dp, 31.dp),
                            fill = if (period == segment) palette.control else Color.Transparent,
                            hover = palette.raisedPanel,
                            radius = 4.dp,
                            onClick = { period = segment },
                        ) {
                            RecordText(
                                segment.text, color = if (period == segment) palette.primary else palette.sub,
                                weight = if (period == segment) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                val first = calendar.firstDay(period)
                val today = calendar.today.format(recordDate)
                val range = when {
                    period == RecordsPeriod.All -> desktopText("全部时间 · 截至 {0}", today)
                    first == calendar.today -> today
                    else -> "${first.format(recordDate)} – ${today.substring(5)}"
                }
                RecordText(range, color = recordsMuted)
                RecordLabelSelect(desktopText("统计标签"), selected, labelNames, labelsByName, Modifier.width(90.dp)) { label = it }
            }
            Spacer(Modifier.height(9.dp))
            Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 17.dp)) {
                val metrics: List<Triple<String, Long, String?>> = listOf(
                    Triple(desktopText("专注时长"), stats.focus, null),
                    Triple(desktopText("专注次数"), stats.rounds.toLong(), desktopText("轮")),
                    Triple(desktopText("平均每轮"), stats.average, null),
                    Triple(if (selected == null) desktopText("休息时长") else desktopText("休息时长（全部）"), stats.rest, null),
                )
                metrics.chunked(if (narrow) 2 else 4).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (compact) 14.dp else 24.dp)) {
                        row.forEachIndexed { index, (title, value, unit) ->
                            Row(Modifier.weight(1f)) {
                                if (index > 0 && !narrow) {
                                    Box(Modifier.width(1.dp).height(if (compact) 55.dp else 61.dp).background(palette.divider))
                                    Spacer(Modifier.width(if (compact) 13.dp else 23.dp))
                                }
                                Column(Modifier.height(if (compact) 55.dp else 61.dp)) {
                                    RecordText(title, color = palette.sub)
                                    Spacer(Modifier.height(9.dp))
                                    OverviewValue(value, unit, if (compact) 26 else 32, if (title == desktopText("专注时长")) palette.primary else palette.ink)
                                }
                            }
                        }
                    }
                    if (narrow && row.first().first == desktopText("专注时长")) Spacer(Modifier.height(18.dp))
                }
            }
            Hairline()
            val trendTitle = when (period) {
                RecordsPeriod.Today -> desktopText("每 3 小时")
                RecordsPeriod.All -> desktopText("按月汇总")
                else -> desktopText("按日")
            }
            val trend: @Composable () -> Unit = {
                StatSection(desktopText("专注趋势"), trendTitle) { TrendChart(stats.trend) }
            }
            val distribution: @Composable () -> Unit = {
                StatSection(desktopText("标签分布"), desktopText("专注时长")) { DistributionChart(labels, legend, stats.distribution, stats.focus, compact) }
            }
            val heat: @Composable () -> Unit = { AnnualHeatmap(annual, calendar, period, selected) }
            val hours: @Composable () -> Unit = {
                val peak = stats.hours.maxOrNull() ?: 0.0
                val highlights = stats.hours.indices.filter { peak > 0 && stats.hours[it] == peak }.toSet()
                val headline = highlights.firstOrNull()?.let { desktopText("%02d:00 最集中").format(it) } ?: desktopText("暂无记录")
                StatSection(desktopText("高效时段"), headline) { HourChart(stats.hours, peak, highlights, stats.focusRatio) }
            }
            if (narrow) {
                trend()
                distribution()
                heat()
                hours()
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(chartGap)) {
                    Box(Modifier.weight(1.5f)) { trend() }
                    Box(Modifier.weight(1f)) { distribution() }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(chartGap)) {
                    Box(Modifier.weight(1.5f)) { heat() }
                    Box(Modifier.weight(1f)) { hours() }
                }
            }
        }
        VerticalScrollbar(
            rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).padding(vertical = 4.dp),
            style = recordsScrollbar(),
        )
    }
}

@Composable
internal fun recordsScrollbar(thickness: Int = 6): ScrollbarStyle {
    val color = LocalDesktopPalette.current.border
    return ScrollbarStyle(18.dp, thickness.dp, RoundedCornerShape(4.dp), 120, color, color)
}

@Composable
private fun OverviewValue(value: Long, unit: String?, size: Int, color: Color) {
    val muted = recordsMuted
    Text(
        buildAnnotatedString {
            fun small(text: String) = withStyle(SpanStyle(color = muted, fontSize = 13.sp, letterSpacing = 0.sp)) { append(text) }
            if (unit == null && value >= 60) {
                append((value / 60).toString())
                small(" h ")
                append((value % 60).toString())
                small(" m")
            } else {
                append(value.toString())
                small(" " + (unit ?: "m"))
            }
        },
        style = TextStyle(fontFamily = bodyFontFamily(), fontSize = size.sp, lineHeight = (size * 1.1).roundToInt().sp, color = color, letterSpacing = (-0.65).sp),
        maxLines = 1,
    )
}

@Composable
internal fun SectionTitle(title: String, detail: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        RecordText(title, 14, weight = FontWeight.SemiBold)
        RecordText(detail, 11, recordsMuted)
    }
}

@Composable
private fun StatSection(title: String, detail: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
        SectionTitle(title, detail)
        Spacer(Modifier.height(11.dp))
        Box(Modifier.fillMaxWidth().height(137.dp)) { content() }
        Spacer(Modifier.height(14.dp))
        Hairline()
    }
}

@Composable
private fun TrendChart(trend: List<RecordsTrend>) {
    val palette = LocalDesktopPalette.current
    var hovered by remember { mutableStateOf<Int?>(null) }
    val ceiling = ceil(maxOf(60.0, trend.maxOfOrNull { it.minutes } ?: 0.0) / 60) * 60
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(
            Modifier.width(37.dp).height(116.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            for (axis in 4 downTo 0) RecordText(hoursText(ceiling / 60 * axis / 4), 10, recordsMuted)
        }
        Column(Modifier.weight(1f)) {
            Spacer(Modifier.height(7.dp))
            Box(Modifier.fillMaxWidth().height(106.dp)) {
                PlotLines(palette.divider, 4)
                RecordsColumns(
                    trend.map { it.minutes }, trend.indices.filter { trend[it].current || it == hovered }.toSet(), ceiling,
                    lerp(palette.control, palette.primary, 0.43f), palette.primary,
                    Modifier.fillMaxSize(), 8.dp, 34.dp, 0.7f, 3.dp,
                )
                ChartHover(trend.map { "${it.caption} · ${minutesText(it.minutes.roundToLong())}" }) { index, inside ->
                    if (inside) hovered = index else if (hovered == index) hovered = null
                }
            }
            Spacer(Modifier.height(7.dp))
            Row(Modifier.fillMaxWidth()) {
                trend.forEachIndexed { index, bar ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        if (trend.size <= 16 || index % 5 == 0 || bar.current) {
                            RecordText(bar.caption, 10, recordsMuted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DistributionChart(
    labels: List<Label>,
    names: List<String>,
    distribution: Map<String, Long>,
    total: Long,
    compact: Boolean,
) {
    val palette = LocalDesktopPalette.current
    val colors = names.map { name -> MaterialTheme.getLabelColor(labels.firstOrNull { it.name == name }?.colorIndex ?: Label.DEFAULT_LABEL_COLOR_INDEX) }
    val size = if (compact) 96.dp else 126.dp
    val ring = if (compact) 10.dp else 13.dp
    Row(
        Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val thickness = ring.toPx()
                val diameter = this.size.width - thickness
                val start = Offset(thickness / 2, thickness / 2)
                val bounds = Size(diameter, diameter)
                if (total == 0L) {
                    drawArc(palette.control, 0f, 360f, false, start, bounds, style = Stroke(thickness))
                } else {
                    var angle = -90f
                    names.forEachIndexed { index, name ->
                        val portion = (distribution.getOrDefault(name, 0) * 360.0 / total).toFloat()
                        if (portion > 0f) drawArc(colors[index], angle, portion, false, start, bounds, style = Stroke(thickness))
                        angle += portion
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                RecordText(hoursText(total / 60.0), 22, lineHeight = 30)
                RecordText(desktopText("专注"), 11, recordsMuted)
            }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            names.forEachIndexed { index, name ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    LabelDot(colors[index])
                    RecordText(labelText(name), modifier = Modifier.weight(1f))
                    RecordText(minutesText(distribution.getOrDefault(name, 0L)), 11, palette.sub)
                }
            }
        }
    }
}

@Composable
internal fun LabelDot(color: Color) {
    Box(Modifier.size(8.dp).background(color, RoundedCornerShape(50)))
}

@Composable
private fun HourChart(values: List<Double>, peak: Double, highlights: Set<Int>, ratio: Double) {
    var hovered by remember { mutableStateOf<Int?>(null) }
    val palette = LocalDesktopPalette.current
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(72.dp)) {
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(1.dp).background(palette.divider))
            RecordsColumns(
                values, highlights + listOfNotNull(hovered), peak, lerp(palette.control, palette.primary, 0.46f), palette.primary,
                Modifier.fillMaxSize(), 4.dp, 100.dp, 1f, 2.dp,
            )
            ChartHover(values.mapIndexed { hour, value -> "%02d:00 · %s".format(hour, minutesText(value.roundToLong())) }) { index, inside ->
                if (inside) hovered = index else if (hovered == index) hovered = null
            }
        }
        Spacer(Modifier.height(7.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("00", "06", "12", "18", "24").forEach { RecordText(it, 10, recordsMuted) }
        }
        Spacer(Modifier.height(17.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            RecordText(desktopText("专注 / 休息"), 11, recordsMuted)
            Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(palette.control)) {
                Box(Modifier.fillMaxWidth(ratio.toFloat().coerceIn(0f, 1f)).height(6.dp).background(palette.primary))
            }
            RecordText("${(ratio * 100).roundToInt()}%", 11)
        }
    }
}

@Composable
private fun PlotLines(color: Color, intervals: Int) {
    Canvas(Modifier.fillMaxSize()) {
        (0..intervals).forEach {
            val y = 0.5.dp.toPx() + (size.height - 1.dp.toPx()) * it / intervals
            drawLine(color, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
        }
    }
}

@Composable
private fun ChartHover(descriptions: List<String>, onHover: (Int, Boolean) -> Unit) {
    Row(Modifier.fillMaxSize()) {
        descriptions.forEachIndexed { index, text ->
            val input = remember { MutableInteractionSource() }
            val hovered by input.collectIsHoveredAsState()
            LaunchedEffect(hovered) { onHover(index, hovered) }
            RecordsTooltip(text, modifier = Modifier.weight(1f).fillMaxSize().hoverable(input)) {
                Spacer(Modifier.fillMaxSize())
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RecordsTooltip(
    text: String,
    detail: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    TooltipArea(
        modifier = modifier,
        delayMillis = 0,
        tooltip = {
            val shape = RoundedCornerShape(6.dp)
            Column(
                Modifier.shadow(5.dp, shape).background(Color(0xFF1F1E20), shape)
                    .border(1.dp, Color(0xFF454347), shape).padding(horizontal = 11.dp, vertical = 8.dp),
            ) {
                RecordText(text, 11, Color(0xFFF0EFF1))
                if (detail != null) RecordText(detail, 13, Color(0xFFF0EFF1), FontWeight.Medium)
            }
        },
        content = content,
    )
}

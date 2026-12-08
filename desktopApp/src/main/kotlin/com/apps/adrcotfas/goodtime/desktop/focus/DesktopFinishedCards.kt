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

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apps.adrcotfas.goodtime.bl.DomainTimerData
import com.apps.adrcotfas.goodtime.bl.FinishedSessionFactory
import com.apps.adrcotfas.goodtime.bl.TimerManager
import com.apps.adrcotfas.goodtime.bl.isBreak
import com.apps.adrcotfas.goodtime.common.formatMillisToTime
import com.apps.adrcotfas.goodtime.data.model.Label
import com.apps.adrcotfas.goodtime.data.model.Session
import com.apps.adrcotfas.goodtime.data.settings.AppSettings
import com.apps.adrcotfas.goodtime.desktop.desktopText
import com.apps.adrcotfas.goodtime.desktop.DesktopAppScope
import com.apps.adrcotfas.goodtime.desktop.LocalDesktopPalette
import com.apps.adrcotfas.goodtime.main.finishedsession.finishedSessionWorkdayStart
import com.apps.adrcotfas.goodtime.main.finishedsession.summarizeFinishedSessions
import com.apps.adrcotfas.goodtime.ui.bodyFontFamily
import com.apps.adrcotfas.goodtime.ui.getLabelColor
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlin.math.roundToInt

private enum class Portion { Focus, Break, Pause, Idle }
private data class Segment(val kind: Portion, val millis: Long)
private data class DayRow(val kind: Portion, val prior: Long, val current: Long = 0, val pending: Long = 0) {
    val total get() = prior + current + pending
}

private data class CardColors(
    val background: Color,
    val ink: Color,
    val sub: Color,
    val muted: Color,
    val border: Color,
    val hair: Color,
    val track: Color,
    val primary: Color,
    val onPrimary: Color,
    val focus: Color,
    val rest: Color,
    val idle: Color,
) {
    fun color(portion: Portion) = when (portion) {
        Portion.Focus -> focus
        Portion.Break -> rest
        Portion.Pause -> Color(0xFF89938D)
        Portion.Idle -> idle
    }
}

private val Portion.title get() = when (this) {
    Portion.Focus -> desktopText("专注")
    Portion.Break -> desktopText("休息")
    Portion.Pause -> desktopText("中断")
    Portion.Idle -> desktopText("空闲")
}

private fun minutes(value: Long): String =
    if (value < 60) "${value}min" else "${value / 60}h ${value % 60}m"

private val timelineClockFormat = DateTimeFormatter.ofPattern("HH:mm")
private fun hhmm(epoch: Long): String = Instant.ofEpochMilli(epoch).atZone(ZoneId.systemDefault()).format(timelineClockFormat)

@Composable
internal fun DesktopFinishedCards(
    app: DesktopAppScope,
    data: DomainTimerData,
    settings: AppSettings,
    width: Dp,
    maxHeight: Dp,
    compact: Boolean,
    stacked: Boolean,
    modifier: Modifier,
) {
    val services = app.services
    val clock = services.timeProvider
    val runtime = data.runtime
    val work = !runtime.type.isBreak
    val current = if (work) Portion.Focus else Portion.Break
    val wallEnd = remember(runtime) { clock.now() - clock.elapsedRealtime() + runtime.endTime }
    val repo = services.localData
    val record by remember(repo, runtime, settings.lastInsertedSessionId) {
        if (settings.lastInsertedSessionId == Long.MAX_VALUE) flowOf<Session?>(null)
        else repo.selectSessionById(settings.lastInsertedSessionId)
            .map { session -> session.takeIf { it.isWork == work && kotlin.math.abs(it.timestamp - wallEnd) < 2_000 } }
            .catch { emit(null) }
    }.collectAsState(null)
    val visible = app.windowState.displaysContent
    val idle by produceState((clock.elapsedRealtime() - runtime.endTime).coerceAtLeast(0), runtime, visible) {
        while (visible) {
            val elapsed = (clock.elapsedRealtime() - runtime.endTime).coerceAtLeast(0)
            value = elapsed
            delay(1000 - elapsed % 1000)
        }
    }
    val workday = finishedSessionWorkdayStart(settings.workdayStart, clock.now())
    val today by remember(repo, workday) { repo.selectSessionsAfter(workday) }.collectAsState(emptyList())
    val chosen = app.finishedIdleSelection == runtime
    val action by rememberUpdatedState<(Boolean) -> Unit> { next ->
        services.timer.completeFinishedSession(runtime, record, chosen, next)
    }
    DisposableEffect(app, runtime) {
        val callback: (Boolean) -> Unit = { action(it) }
        app.finishedCardAction = callback
        onDispose { if (app.finishedCardAction === callback) app.finishedCardAction = null }
    }

    val base = record?.duration ?: data.completedMinutes
    val paused = if (work) record?.interruptions ?: (runtime.timeSpentPaused / 60_000) else 0
    val knownTiming = record?.timing
    val legacy = work && paused > 0 && record != null && knownTiming == null
    val end = record?.timestamp ?: wallEnd
    val start = (knownTiming?.start ?: (end - (runtime.endTime - runtime.startTime))).coerceAtMost(end)
    val pauses = if (work) knownTiming?.pauses ?: runtime.pauseIntervals else emptyList()
    val visibleIdle = idle.takeIf { it >= 1_000 } ?: 0
    val segments = remember(current, start, end, pauses, legacy, base, paused, visibleIdle) {
        buildList {
            fun addDuration(kind: Portion, millis: Long) {
                if (millis > 0) add(Segment(kind, millis))
            }
            if (legacy) {
                addDuration(current, base * 60_000)
                addDuration(Portion.Pause, paused * 60_000)
            } else {
                var cursor = start
                for (pause in pauses) {
                    val from = (start + pause.start).coerceIn(cursor, end)
                    val to = (start + pause.end).coerceIn(from, end)
                    addDuration(current, from - cursor)
                    addDuration(Portion.Pause, to - from)
                    cursor = to
                }
                addDuration(current, end - cursor)
            }
            addDuration(Portion.Idle, visibleIdle)
        }
    }
    val extra = if (chosen && record != null && idle < TimerManager.AUTOSTART_TIMEOUT) {
        FinishedSessionFactory.creditedIdleMinutes(runtime, idle)
    } else 0L
    val before = remember(today, record?.id) { summarizeFinishedSessions(today.filterNot { it.id == record?.id }) }
    val projectedToday = record?.let { it.timestamp + (if (chosen) idle else 0) > workday } == true
    val currentToday = if (projectedToday) base else 0
    val pendingToday = if (projectedToday) extra else 0
    val rows = listOf(
        DayRow(Portion.Focus, before.work, if (work) currentToday else 0, if (work) pendingToday else 0),
        DayRow(Portion.Break, before.breaks, if (work) 0 else currentToday, if (work) 0 else pendingToday),
        DayRow(Portion.Pause, before.interrupted + if (work && projectedToday) paused else 0),
    )
    val labelName = record?.label ?: data.getLabelName()
    val label by remember(repo, labelName) { repo.selectLabelByName(labelName) }.collectAsState(null)
    val focusColor = MaterialTheme.getLabelColor(label?.colorIndex ?: data.label.label.colorIndex)
    val restColor = MaterialTheme.getLabelColor(Label.BREAK_COLOR_INDEX)
    val theme = LocalDesktopPalette.current
    val dark = theme.ink == Color(0xFFDEE4DF)
    val colors = CardColors(
        if (dark) Color(0xFF171D1A) else Color(0xFFEFF5F0), theme.ink, theme.sub,
        if (dark) Color(0xFF89938D) else Color(0xFF626D66),
        if (dark) Color(0xFF303633) else Color(0xFFD3DDD5),
        theme.divider, theme.control, theme.primary, theme.onPrimary, focusColor, restColor,
        if (dark) Color(0xFF89938D) else Color(0xFF707974),
    )

    val appearance = remember(runtime) { Animatable(0f) }
    LaunchedEffect(runtime) { appearance.animateTo(1f, tween(190, easing = EaseOut)) }
    val cards = modifier.width(width).heightIn(max = maxHeight).graphicsLayer {
        alpha = appearance.value
        translationY = 8.dp.toPx() * (1f - appearance.value)
    }.verticalScroll(rememberScrollState())
    val left: @Composable (Modifier) -> Unit = { pane ->
        SessionCard(
            pane, colors, current, compact, stacked, start, segments, legacy, base + extra,
            if (paused > 0) minutes(paused) else pauses.sumOf { it.end - it.start }.takeIf { it > 0 }?.let(::formatMillisToTime),
            visibleIdle, record != null, chosen,
            { app.finishedIdleSelection = if (it) runtime else null },
            work && data.label.profile.isBreakEnabled && !data.isBreakBudgetDepleted(clock.elapsedRealtime()),
            action,
        )
    }
    val right: @Composable (Modifier) -> Unit = { pane ->
        TodayCard(pane, colors, rows, current, compact, stacked)
    }
    if (stacked) {
        Column(cards, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            left(Modifier.fillMaxWidth().height(184.dp))
            right(Modifier.fillMaxWidth().height(181.dp))
        }
    } else {
        Row(cards, horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp)) {
            val height = if (compact) 197.dp else 209.dp
            left(Modifier.weight(3f).height(height))
            right(Modifier.weight(2f).height(height))
        }
    }
}

@Composable
private fun SessionCard(
    modifier: Modifier,
    colors: CardColors,
    current: Portion,
    compact: Boolean,
    stacked: Boolean,
    start: Long,
    segments: List<Segment>,
    legacy: Boolean,
    value: Long,
    paused: String?,
    idle: Long,
    hasRecord: Boolean,
    chosen: Boolean,
    choose: (Boolean) -> Unit,
    nextBreak: Boolean,
    action: (Boolean) -> Unit,
) {
    val active = colors.color(current)
    Pane(modifier, colors, compact, stacked) {
        Row(Modifier.height(24.dp), horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(21.dp).background(lerp(colors.background, colors.primary, .13f), CircleShape), contentAlignment = Alignment.Center) {
                CardGlyph(Modifier.size(13.dp), colors.primary, check = true)
            }
            CardText(current.title + desktopText("完成"), if (compact) 14 else 15, colors.ink, strong = true)
            CardText(desktopText("本次"), 11, colors.muted)
            Spacer(Modifier.weight(1f))
            val hover = remember { MutableInteractionSource() }
            val hovered by hover.collectIsHoveredAsState()
            Box(
                Modifier.size(24.dp).cardFocusOutline(hover, colors.primary, 5.dp).clip(RoundedCornerShape(5.dp))
                    .background(if (hovered) colors.track else Color.Transparent).hoverable(hover)
                    .clickable(interactionSource = hover, indication = null, role = Role.Button) { action(false) }
                    .semantics { contentDescription = desktopText("关闭完成卡片") },
                contentAlignment = Alignment.Center,
            ) {
                CardGlyph(Modifier.size(16.dp), if (hovered) colors.ink else colors.muted, check = false)
            }
        }
        val timelineMargin = if (stacked) 0.dp else 10.dp
        Box(Modifier.fillMaxWidth().height(70.dp + timelineMargin).padding(top = timelineMargin)) {
            Canvas(Modifier.fillMaxWidth().offset(y = 23.dp).height(14.dp).clip(RoundedCornerShape(3.dp))) {
                drawRect(colors.track)
                val total = segments.sumOf(Segment::millis).coerceAtLeast(1)
                var offset = 0f
                for ((kind, millis) in segments) {
                    val span = size.width * (millis.toDouble() / total).toFloat()
                    when (kind) {
                        Portion.Idle -> {
                            val tint = if (chosen) active else colors.idle
                            if (chosen) drawRect(lerp(colors.background, tint, .22f), Offset(offset, 0f), Size(span, size.height))
                            hatch(offset, span, tint.copy(alpha = if (chosen) 1f else .70f))
                            outline(offset, span, tint)
                        }
                        Portion.Pause -> {
                            drawRect(if (legacy) colors.color(kind) else colors.background, Offset(offset, 0f), Size(span, size.height))
                            if (!legacy) outline(offset, span, colors.focus)
                        }
                        else -> drawRect(colors.color(kind), Offset(offset, 0f), Size(span, size.height))
                    }
                    offset += span
                }
            }
            if (legacy) CardText(desktopText("暂停位置未知 · 仅显示时长构成"), 10, colors.muted)
            else TimelineTicks(start, segments, colors)
            Row(
                Modifier.fillMaxWidth().offset(y = 45.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Legend(current, minutes(value), compact, colors)
                if (paused != null) Legend(Portion.Pause, paused, compact, colors, filledPause = legacy)
                if (idle > 0) Legend(Portion.Idle, formatMillisToTime(idle), compact, colors, picked = if (chosen) active else null)
            }
        }
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(colors.hair))
        Row(
            Modifier.fillMaxWidth().height(34.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (idle > 0 && hasRecord) {
                val interaction = remember { MutableInteractionSource() }
                Row(
                    Modifier.height(24.dp).cardFocusOutline(interaction, colors.primary, 3.dp).toggleable(
                        value = chosen, interactionSource = interaction, indication = null, role = Role.Checkbox, onValueChange = choose,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    val shape = RoundedCornerShape(3.dp)
                    Box(
                        Modifier.size(14.dp).background(if (chosen) colors.primary else Color.Transparent, shape)
                            .border(1.dp, if (chosen) colors.primary else colors.muted, shape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (chosen) CardGlyph(Modifier.size(12.dp), colors.onPrimary, check = true)
                    }
                    CardText(desktopText("将空闲计入本次"), if (compact) 11 else 12, colors.ink)
                }
            } else Spacer(Modifier.size(0.dp))
            val hover = remember { MutableInteractionSource() }
            val hovered by hover.collectIsHoveredAsState()
            Box(
                Modifier.height(34.dp).cardFocusOutline(hover, colors.primary, 6.dp).clip(RoundedCornerShape(6.dp))
                    .background(if (hovered) lerp(colors.primary, Color.White, .06f) else colors.primary)
                    .hoverable(hover).clickable(interactionSource = hover, indication = null, role = Role.Button) { action(true) }
                    .padding(horizontal = if (compact) 10.dp else 15.dp),
                contentAlignment = Alignment.Center,
            ) {
                CardText(if (nextBreak) desktopText("开始休息") else desktopText("开始专注"), if (compact) 11 else 12, colors.onPrimary, strong = true)
            }
        }
    }
}

@Composable
private fun TodayCard(
    modifier: Modifier,
    colors: CardColors,
    rows: List<DayRow>,
    active: Portion,
    compact: Boolean,
    stacked: Boolean,
) {
    val maximum = rows.maxOf(DayRow::total).coerceAtLeast(1)
    Pane(modifier, colors, compact, stacked) {
        Row(Modifier.height(24.dp), verticalAlignment = Alignment.CenterVertically) {
            CardText(desktopText("今日"), if (compact) 14 else 15, colors.ink, strong = true)
            Spacer(Modifier.weight(1f))
            if (rows.any { it.pending > 0 }) CardText(desktopText("含待计入空闲"), 10, colors.muted)
        }
        Column(verticalArrangement = Arrangement.spacedBy(if (stacked) 8.dp else 11.dp)) {
            rows.forEach { row ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        Modifier.fillMaxWidth().height(if (compact) 16.dp else 17.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Key(row.kind, colors, filledPause = true)
                        CardText(row.kind.title, if (compact) 11 else 12, colors.sub, Modifier.weight(1f))
                        CardText(minutes(row.total), if (compact) 12 else 13, colors.ink, strong = true)
                    }
                    Canvas(
                        Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(2.dp))
                            .semantics { contentDescription = desktopText("三项使用相同时间尺度，最长项 {0}", minutes(maximum)) },
                    ) {
                        drawRect(colors.track)
                        val tint = colors.color(row.kind)
                        val previous = size.width * (row.prior.toDouble() / maximum).toFloat()
                        val now = size.width * (row.current.toDouble() / maximum).toFloat()
                        val pending = size.width * (row.pending.toDouble() / maximum).toFloat()
                        val priorTint = if (row.kind == active) lerp(colors.track, tint, .49f) else tint
                        if (previous > 0) drawRect(priorTint, size = Size(previous, size.height))
                        if (now > 0) drawRect(tint, Offset(previous, 0f), Size(now, size.height))
                        if (pending > 0) {
                            drawRect(lerp(colors.background, tint, .32f), Offset(previous + now, 0f), Size(pending, size.height))
                            hatch(previous + now, pending, tint)
                        }
                    }
                    if (row.kind == active) {
                        val contributed = row.current + row.pending
                        val share = if (row.total > 0L) (100.0 * contributed / row.total).roundToInt() else 0
                        CardText(desktopText("此前 {0} · 本次 {1}（{2}%）", minutes(row.prior), minutes(contributed), share), 10, colors.muted)
                    }
                }
            }
        }
    }
}

@Composable
private fun Pane(
    modifier: Modifier, colors: CardColors, compact: Boolean, stacked: Boolean,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier.background(colors.background, shape).border(1.dp, colors.border, shape)
            .padding(horizontal = if (compact) 13.dp else 19.dp, vertical = if (compact) 14.dp else 17.dp),
        verticalArrangement = Arrangement.spacedBy(if (stacked) 9.dp else if (compact) 10.dp else 12.dp),
    ) { content() }
}

@Composable
private fun TimelineTicks(start: Long, segments: List<Segment>, colors: CardColors) {
    if (segments.isEmpty()) return
    val style = TextStyle(fontFamily = bodyFontFamily(), fontSize = 10.sp, lineHeight = 14.sp, color = colors.muted)
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val labels = listOf(hhmm(start)) + segments.runningFold(start) { time, segment -> time + segment.millis }
            .drop(1).mapIndexed { index, time -> if (segments[index].kind == Portion.Idle) desktopText("现在") else hhmm(time) }
        val marks = segments.runningFold(0L) { time, segment -> time + segment.millis }
        val final = marks.last().coerceAtLeast(1)
        val widths = labels.map { with(density) { measurer.measure(it, style, softWrap = false).size.width.toDp() } }
        val lastLeft = maxWidth - widths.last()
        var previous = widths.first()
        labels.forEachIndexed { index, label ->
            val x = maxWidth * (marks[index].toDouble() / final).toFloat()
            val left = when (index) {
                0 -> 1.dp
                labels.lastIndex -> lastLeft
                else -> x - widths[index] / 2
            }
            if (index == 0 || index == labels.lastIndex || left >= previous + 6.dp && left + widths[index] <= lastLeft - 6.dp) {
                BasicText(label, Modifier.offset(x = left, y = 1.dp), style = style, maxLines = 1, softWrap = false)
                previous = left + widths[index]
            }
            Spacer(Modifier.offset(x = x.coerceAtMost(maxWidth - 1.dp), y = 20.dp).size(1.dp, 20.dp).background(colors.background))
        }
    }
}

@Composable
private fun Legend(
    kind: Portion, value: String, compact: Boolean, colors: CardColors,
    filledPause: Boolean = false, picked: Color? = null,
) {
    val fontSize = if (compact) 10 else 11
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        Key(kind, colors, filledPause, picked)
        CardText(kind.title, fontSize, colors.sub)
        CardText(value, fontSize, colors.ink, strong = true)
    }
}

@Composable
private fun Key(kind: Portion, colors: CardColors, filledPause: Boolean, picked: Color? = null) {
    val shape = RoundedCornerShape(2.dp)
    val tint = picked ?: colors.color(kind)
    val key = Modifier.size(8.dp).clip(shape)
    when {
        kind == Portion.Idle -> Canvas(key.border(1.dp, tint, shape)) { hatch(0f, size.width, tint, step = 3.dp) }
        kind == Portion.Pause && !filledPause -> Spacer(key.border(1.dp, colors.focus, shape))
        else -> Spacer(key.background(tint))
    }
}

@Composable
private fun CardText(
    text: String, size: Int, color: Color, modifier: Modifier = Modifier, strong: Boolean = false,
) {
    BasicText(
        text, modifier, style = TextStyle(
            fontFamily = bodyFontFamily(), fontSize = size.sp, lineHeight = (size * 1.4f).sp,
            fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal, color = color,
        ), maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun Modifier.cardFocusOutline(interaction: MutableInteractionSource, color: Color, radius: Dp): Modifier {
    val focused by interaction.collectIsFocusedAsState()
    val input = LocalInputModeManager.current
    return drawWithContent {
        drawContent()
        if (focused && input.inputMode == InputMode.Keyboard) {
            val gap = 3.dp.toPx()
            drawRoundRect(
                color = color, topLeft = Offset(-gap, -gap), size = Size(size.width + gap * 2, size.height + gap * 2),
                cornerRadius = CornerRadius(radius.toPx() + gap), style = Stroke(2.dp.toPx()),
            )
        }
    }
}

@Composable
private fun CardGlyph(modifier: Modifier, color: Color, check: Boolean) {
    Canvas(modifier) {
        val unit = size.width / 16
        fun line(x: Float, y: Float, endX: Float, endY: Float) {
            drawLine(color, Offset(x * unit, y * unit), Offset(endX * unit, endY * unit), (if (check) 1.7f else 1.5f) * unit, StrokeCap.Round)
        }
        if (check) {
            line(3f, 8f, 6.2f, 11f)
            line(6.2f, 11f, 13f, 4f)
        } else {
            line(3f, 3f, 13f, 13f)
            line(13f, 3f, 3f, 13f)
        }
    }
}

private fun DrawScope.hatch(left: Float, width: Float, tint: Color, step: Dp = 4.dp) {
    clipRect(left = left, right = left + width) {
        var x = left - size.height
        while (x <= left + width) {
            drawLine(tint, Offset(x, size.height), Offset(x + size.height, 0f), 1.dp.toPx())
            x += step.toPx() * 1.4142f
        }
    }
}

private fun DrawScope.outline(left: Float, width: Float, tint: Color) {
    val line = minOf(1.dp.toPx(), width / 2)
    drawRect(tint, Offset(left, 0f), Size(width, line))
    drawRect(tint, Offset(left, size.height - line), Size(width, line))
    drawRect(tint, Offset(left, line), Size(line, size.height - 2 * line))
    drawRect(tint, Offset(left + width - line, line), Size(line, size.height - 2 * line))
}

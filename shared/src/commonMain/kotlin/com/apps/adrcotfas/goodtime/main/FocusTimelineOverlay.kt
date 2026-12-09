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
package com.apps.adrcotfas.goodtime.main

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apps.adrcotfas.goodtime.common.Time
import com.apps.adrcotfas.goodtime.common.formatLocalizedMinutes
import com.apps.adrcotfas.goodtime.common.secondsOfDayToTimerFormat
import com.apps.adrcotfas.goodtime.data.model.Label
import com.apps.adrcotfas.goodtime.ui.getLabelColor
import goodtime_productivity.shared.generated.resources.Res
import goodtime_productivity.shared.generated.resources.labels_default_label_name
import goodtime_productivity.shared.generated.resources.main_this_session
import goodtime_productivity.shared.generated.resources.stats_today
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val FocusTimelineTooltipBackground = Color(0xFF1F1E20)

@Composable
internal fun FocusTimelineOverlay(
    timeline: FocusTimeline,
    screensaverOffsetDp: () -> Float,
) {
    val segments = timeline.segments
    var selectedId by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    val selected = segments.firstOrNull { it.selectionKey == selectedId }
    val tooltipTransition = updateTransition(selected, label = "focus timeline tooltip")
    var selectionCount by remember { mutableIntStateOf(0) }
    val selectSegment: (FocusTimelineSegment) -> Unit = {
        if (selectedId == it.selectionKey) {
            selectedId = null
        } else {
            selectedId = it.selectionKey
            selectionCount++
        }
    }
    LaunchedEffect(selectionCount) {
        if (selectedId != null) {
            delay(5.seconds)
            selectedId = null
        }
    }

    val trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f)
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val segmentColors = segments.map { MaterialTheme.getLabelColor(it.colorIndex) }
    val pauseColors = timeline.pauseGaps.map { MaterialTheme.getLabelColor(it.colorIndex) }
    val defaultLabelName = stringResource(Res.string.labels_default_label_name)
    val actions =
        segments.distinctBy { it.sessionId }.map { segment ->
            val label = if (segment.label == Label.DEFAULT_LABEL_NAME) defaultLabelName else segment.label
            CustomAccessibilityAction("$label, ${segment.timeRange()}") {
                selectSegment(segment)
                true
            }
        }

    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout)) {
        val trackTop = maxHeight * 0.14f
        val trackHeight = maxHeight * 0.68f
        val trackBottom = trackTop + trackHeight
        val hitWidth = 48.dp
        val totalHeight = 32.dp
        val timerDriftRange = (abs(maxHeight.value - maxWidth.value) / 3f).coerceAtLeast(1f)
        val trackDriftRange = minOf(hitWidth / 3, maxWidth / 3)
        val horizontalDrift: Density.() -> Int = {
            // Move across the vertical rail so long sessions change pixel columns too.
            val fraction = (screensaverOffsetDp() / timerDriftRange).coerceIn(-1f, 1f)
            (trackDriftRange * fraction).roundToPx()
        }
        val motion = Modifier.absoluteOffset { IntOffset(horizontalDrift(), 0) }

        if (selected != null) {
            Box(
                Modifier.matchParentSize().pointerInput(Unit) {
                    detectTapGestures { selectedId = null }
                },
            )
        }

        Canvas(
            Modifier
                .align(AbsoluteAlignment.TopRight)
                .absoluteOffset(y = trackTop)
                .then(motion)
                .width(hitWidth)
                .height(trackHeight)
                .semantics { customActions = actions }
                .pointerInput(segments, timeline.pauseGaps) {
                    if (segments.isEmpty()) return@pointerInput
                    detectTapGestures { position ->
                        val fraction = position.y / size.height
                        val nearest =
                            segments.asReversed().minByOrNull {
                                distanceToSegment(fraction, it)
                            }
                        val distance = nearest?.let { distanceToSegment(fraction, it) } ?: Float.POSITIVE_INFINITY
                        val isPauseGap = timeline.pauseGaps.any { fraction in it.range }
                        if (nearest != null && (distance == 0f || (!isPauseGap && distance * size.height <= 20.dp.toPx()))) {
                            selectSegment(nearest)
                        } else {
                            selectedId = null
                        }
                    }
                },
        ) {
            val width = 3.dp.toPx()
            val x = (center.x - width / 2).roundToInt() + width / 2
            drawLine(trackColor, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
            timeline.pauseGaps.forEachIndexed { index, pause ->
                drawOutlinedTimelinePart(
                    x = x,
                    startY = pause.range.start * size.height,
                    endY = pause.range.endInclusive * size.height,
                    width = width,
                    color = pauseColors[index],
                )
            }
            segments.forEachIndexed { index, segment ->
                val startY = segment.top * size.height
                val endY = segment.bottom * size.height
                val length = endY - startY
                val labelColor = segmentColors[index]
                if (segment.hasUnknownPauses) {
                    // Preserve the label without implying where the old session was paused.
                    drawOutlinedTimelinePart(x, startY, endY, width, labelColor)
                    return@forEachIndexed
                }
                drawLine(
                    brush = segment.gradient?.brush(labelColor, dark, startY, endY) ?: SolidColor(labelColor),
                    start = Offset(x, startY),
                    end = Offset(x, endY),
                    strokeWidth = width,
                    cap = if (segment.hasPauseGaps || length < width) StrokeCap.Butt else StrokeCap.Round,
                )
            }
        }

        Box(
            modifier =
                Modifier
                    .align(AbsoluteAlignment.TopRight)
                    .absoluteOffset(x = -34.dp, y = trackBottom - totalHeight / 2)
                    .then(motion)
                    .height(totalHeight),
            contentAlignment = AbsoluteAlignment.CenterRight,
        ) {
            Text(
                text = timeline.totalMillis.milliseconds.formatLocalizedMinutes(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium,
            )
        }

        (selected ?: tooltipTransition.currentState)?.let { segment ->
            val center = trackTop + trackHeight * ((segment.top + segment.bottom) / 2)
            val label = if (segment.label == Label.DEFAULT_LABEL_NAME) defaultLabelName else segment.label
            val sessionDuration = segment.focusMillis.milliseconds.formatLocalizedMinutes()
            val todayDuration = timeline.totalMillisByLabel.getValue(segment.label).milliseconds.formatLocalizedMinutes()
            val labelColor = MaterialTheme.getLabelColor(segment.colorIndex)
            val pointerWidth = 7.dp
            var tooltipHeight by remember { mutableIntStateOf(0) }
            val tooltipTop: Density.() -> Int = {
                val available = (maxHeight.roundToPx() - tooltipHeight).coerceAtLeast(0)
                (center.roundToPx() - tooltipHeight / 2).coerceIn(0, available)
            }
            tooltipTransition.AnimatedVisibility(
                visible = { it != null },
                enter = EnterTransition.None,
                exit = fadeOut(animationSpec = tween(180)),
                modifier =
                    Modifier
                        .align(AbsoluteAlignment.TopRight)
                        .absoluteOffset {
                            IntOffset(
                                x = horizontalDrift() - (hitWidth / 2).roundToPx(),
                                y = tooltipTop(),
                            )
                        }.width((maxWidth * (2f / 3f) - hitWidth / 2).coerceIn(1.dp, 224.dp))
                        .onSizeChanged { tooltipHeight = it.height }
                        .pointerInput(Unit) { detectTapGestures { selectedId = null } }
                        .semantics { liveRegion = LiveRegionMode.Polite },
            ) {
                Box(
                    Modifier.drawBehind {
                        val halfHeight = minOf(6.dp.toPx(), size.height / 2)
                        val anchor = (center.roundToPx() - tooltipTop())
                            .toFloat()
                            .coerceIn(halfHeight, size.height - halfHeight)
                        val left = size.width - pointerWidth.toPx() - 1f
                        val pointer = Path().apply {
                            moveTo(left, anchor - halfHeight)
                            lineTo(size.width, anchor)
                            lineTo(left, anchor + halfHeight)
                            close()
                        }
                        drawPath(pointer, FocusTimelineTooltipBackground)
                    }.absolutePadding(right = pointerWidth),
                ) {
                    FocusTimelineTooltip(
                        label = label,
                        timeRange = segment.timeRange(),
                        sessionDuration = sessionDuration,
                        todayDuration = todayDuration,
                        labelColor = labelColor,
                    )
                }
            }
        }
    }
}

@Composable
private fun FocusTimelineTooltip(
    label: String,
    timeRange: String,
    sessionDuration: String,
    todayDuration: String,
    labelColor: Color,
) {
    val contentColor = Color(0xFFF0EFF1)
    Surface(
        color = FocusTimelineTooltipBackground,
        contentColor = contentColor,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, contentColor.copy(alpha = 0.12f)),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        drawRect(labelColor, size = Size(2.dp.toPx(), size.height))
                    }.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(Modifier.size(8.dp).background(labelColor, CircleShape))
                Text(
                    label,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    timeRange,
                    modifier = Modifier.weight(1.1f),
                    style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Ltr),
                    color = contentColor.copy(alpha = 0.76f),
                    textAlign = TextAlign.End,
                )
            }
            HorizontalDivider(color = contentColor.copy(alpha = 0.19f))
            FocusTimelineMetric(stringResource(Res.string.main_this_session), sessionDuration)
            FocusTimelineMetric(stringResource(Res.string.stats_today), todayDuration)
        }
    }
}

@Composable
private fun FocusTimelineMetric(label: String, duration: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
            color = LocalContentColor.current.copy(alpha = 0.76f),
        )
        Text(
            duration,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.End,
        )
    }
}

fun DrawScope.drawOutlinedTimelinePart(
    x: Float,
    startY: Float,
    endY: Float,
    width: Float,
    color: Color,
    borderWidth: Float = 1f,
) {
    val length = endY - startY
    val border = minOf(borderWidth, length / 2)
    drawRect(
        color = color,
        topLeft = Offset(x - (width - border) / 2, startY + border / 2),
        size = Size(width - border, length - border),
        style = Stroke(border),
    )
}

private fun distanceToSegment(fraction: Float, segment: FocusTimelineSegment): Float =
    maxOf(segment.top - fraction, fraction - segment.bottom, 0f)

private fun FocusTimelineSegment.timeRange(): String =
    "${secondsOfDayToTimerFormat(Time.toLocalDateTime(start).time.toSecondOfDay())}–" +
        secondsOfDayToTimerFormat(Time.toLocalDateTime(end).time.toSecondOfDay())

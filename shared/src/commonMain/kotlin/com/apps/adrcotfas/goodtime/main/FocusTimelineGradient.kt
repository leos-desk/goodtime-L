// SPDX-License-Identifier: GPL-3.0-or-later
package com.apps.adrcotfas.goodtime.main

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.apps.adrcotfas.goodtime.data.model.Session
import kotlin.time.Duration.Companion.minutes

data class FocusTimelineGradient(val strength: Float, val from: Float, val to: Float) {
    fun brush(color: Color, dark: Boolean, top: Float, bottom: Float): Brush =
        Brush.verticalGradient(listOf(shade(color, dark, from), shade(color, dark, to)), startY = top, endY = bottom)

    internal fun shade(color: Color, dark: Boolean, position: Float): Color {
        val offset = (-0.20f + 0.87f * position) * strength
        val target = if (offset < 0f) Color.White else Color.Black
        val amount = if (offset < 0f) -offset else offset * if (dark) 0.40f else 0.66f
        return lerp(color, target.copy(alpha = color.alpha), amount)
    }
}

private data class GradientRecord(
    val id: Long,
    val label: String,
    val start: Long,
    val end: Long,
    val net: Long,
    val visibleParts: List<Pair<Long, Long>>,
)

fun focusTimelineGradients(
    sessions: List<Session>,
    dayStart: Long,
    dayEnd: Long,
): Map<Long, Map<Long, FocusTimelineGradient>> {
    val groups = mutableMapOf<String, MutableList<GradientRecord>>()
    val result = mutableMapOf<Long, Map<Long, FocusTimelineGradient>>()
    val gapLimit = 30.minutes.inWholeMilliseconds

    fun paint(group: List<GradientRecord>) {
        val total = group.sumOf { it.net }
        val strength = ((total - 25.minutes.inWholeMilliseconds).toFloat() / 125.minutes.inWholeMilliseconds)
            .coerceIn(0f, 1f)
        if (strength == 0f) return
        var groupOffset = 0L
        for (record in group) {
            val offset = groupOffset
            groupOffset += record.net
            if (record.visibleParts.isEmpty()) continue
            val visibleMillis = record.visibleParts.sumOf { (start, end) -> end - start }
            var visibleOffset = 0L
            fun progress(): Float = ((offset + record.net * (visibleOffset.toDouble() / visibleMillis)) / total).toFloat()
            result[record.id] = record.visibleParts.associate { (start, end) ->
                val from = progress()
                visibleOffset += end - start
                start to FocusTimelineGradient(strength, from, progress())
            }
        }
    }

    for (record in sessions.mapNotNull { it.gradientRecord(dayStart, dayEnd) }.sortedBy { it.start }) {
        val group = groups.getOrPut(record.label) { mutableListOf() }
        val lastEnd = group.maxOfOrNull { it.end }
        if (lastEnd != null && record.start - lastEnd > gapLimit) {
            paint(group)
            group.clear()
        }
        group.add(record)
    }
    groups.values.forEach(::paint)
    return result
}

private fun Session.gradientRecord(dayStart: Long, dayEnd: Long): GradientRecord? {
    val start = startTimestamp
    val end = timestamp
    if (!isWork || duration <= 0 || end <= dayStart || start >= dayEnd) return null
    val timing = timing?.takeIf { it.start < end }
    val unknownPause = timing == null && interruptions > 0
    val parts = buildList {
        var cursor = start
        fun addVisiblePart(from: Long, to: Long) {
            val visibleStart = maxOf(from, dayStart)
            val visibleEnd = minOf(to, dayEnd)
            if (visibleStart < visibleEnd) add(visibleStart to visibleEnd)
        }
        for (pause in timing?.pauses.orEmpty().sortedBy { it.start }) {
            val pauseStart = (start + pause.start.coerceIn(0, end - start)).coerceAtLeast(cursor)
            val pauseEnd = start + pause.end.coerceIn(0, end - start)
            if (pauseEnd <= pauseStart) continue
            addVisiblePart(cursor, pauseStart)
            cursor = pauseEnd
        }
        addVisiblePart(cursor, end)
    }
    val savedMillis = duration.minutes.inWholeMilliseconds
    val net = if (start >= dayStart && end <= dayEnd) savedMillis
        else minOf(savedMillis, parts.sumOf { (from, to) -> to - from })
    if (net == 0L) return null
    return GradientRecord(id, label, maxOf(start, dayStart), minOf(end, dayEnd), net, if (unknownPause) emptyList() else parts)
}

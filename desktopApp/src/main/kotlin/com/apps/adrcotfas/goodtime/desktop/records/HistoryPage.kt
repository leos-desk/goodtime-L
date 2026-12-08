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

import goodtime_productivity.shared.generated.resources.Res
import goodtime_productivity.shared.generated.resources.stats_add_session
import goodtime_productivity.shared.generated.resources.stats_show_breaks
import goodtime_productivity.shared.generated.resources.stats_timeline
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.apps.adrcotfas.goodtime.data.local.LocalDataRepository
import com.apps.adrcotfas.goodtime.data.model.Label
import com.apps.adrcotfas.goodtime.data.model.Session
import com.apps.adrcotfas.goodtime.data.model.SessionSelection
import com.apps.adrcotfas.goodtime.desktop.desktopText
import com.apps.adrcotfas.goodtime.desktop.LocalDesktopPalette
import com.apps.adrcotfas.goodtime.records.RecordEntry
import com.apps.adrcotfas.goodtime.records.RecordsCalendar
import com.apps.adrcotfas.goodtime.records.RecordsPeriod
import com.apps.adrcotfas.goodtime.ui.getLabelColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter

@Composable
internal fun HistoryPage(
    entries: List<RecordEntry>,
    labels: List<Label>,
    calendar: RecordsCalendar,
    repository: LocalDataRepository,
    dialogBottomSpace: () -> Dp = { 0.dp },
) {
    val palette = LocalDesktopPalette.current
    var period by remember { mutableStateOf(RecordsPeriod.Week) }
    var label by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var showBreaks by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf(SessionSelection.Only()) }
    var editorOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<RecordEntry?>(null) }
    var deleting by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var busy by remember { mutableStateOf(false) }
    var operationError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    val labelsByName = remember(labels) { labels.associateBy { it.name } }
    val names = remember(labels, entries) {
        (labels.map { it.name } + entries.filter { it.session.isWork }.map { it.session.label }).distinct()
    }
    val selectedLabel = label?.takeIf { it in names }
    val firstDay = calendar.firstDay(period)
    val locale = com.apps.adrcotfas.goodtime.desktop.LocalDesktopLocale.current
    val filtered = remember(entries, firstDay, calendar.today, selectedLabel, query, showBreaks, locale) {
        val term = query.trim()
        entries.filter { entry ->
            val session = entry.session
            val name = if (session.isWork) labelText(session.label) else desktopText("休息")
            entry.day in firstDay..calendar.today &&
                (showBreaks || session.isWork) &&
                (selectedLabel == null || session.isWork && selectedLabel == session.label) &&
                (term.isEmpty() || name.contains(term, true) || session.notes.contains(term, true) ||
                    entry.day.toString().contains(term) || calendar.dateTime(entry.start).toLocalDate().toString().contains(term))
        }
    }

    val ids = remember(filtered) { filtered.mapTo(mutableSetOf()) { it.session.id } }
    val selection = remember(ids, chosen) { chosen.ids intersect ids }
    val focusMinutes = remember(filtered) { filtered.filter { it.session.isWork }.sumOf { it.session.duration } }
    val groups = remember(filtered) { filtered.groupBy { it.day }.toSortedMap(reverseOrder()) }
    val listState = rememberLazyListState()
    val horizontal = rememberScrollState()

    fun edit(entry: RecordEntry?) {
        editing = entry
        editorOpen = true
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxWidth < 896.dp
        val narrow = maxWidth < 676.dp
        val gutter = when {
            narrow -> 16.dp
            compact -> 26.dp
            else -> 40.dp
        }
        val available = (maxWidth - gutter * 2 - 10.dp).coerceAtLeast(0.dp)
        val tableWidth = maxOf(660.dp, available)
        val tableModifier = if (tableWidth > available) Modifier.fillMaxWidth().horizontalScroll(horizontal) else Modifier.fillMaxWidth()
        LazyColumn(
            Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(start = gutter, end = gutter + 10.dp, top = if (narrow) 20.dp else if (compact) 25.dp else 32.dp, bottom = 24.dp),
        ) {
            item("toolbar") {
                Row(Modifier.fillMaxWidth().height(36.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    RecordTitle(stringResource(Res.string.stats_timeline))
                    RecordButton(
                        stringResource(Res.string.stats_add_session), Modifier.height(34.dp).width(99.dp),
                        fill = palette.primary, hover = lerp(palette.primary, Color.White, 0.08f),
                        onClick = { edit(null) },
                    ) { RecordText("＋ " + stringResource(Res.string.stats_add_session), color = palette.onPrimary, weight = FontWeight.SemiBold) }
                }
                Spacer(Modifier.height(20.dp))
                val search: @Composable (Modifier) -> Unit = { modifier ->
                    RecordInput(
                        query, { query = it; chosen = SessionSelection.Only() }, desktopText("搜索记录"),
                        modifier.height(34.dp), palette.panel, desktopText("搜索标签或备注"), leading = RecordsIcon.Search,
                    )
                }
                val filters: @Composable () -> Unit = {
                    RecordSelect(
                        desktopText("记录范围"), period, listOf(RecordsPeriod.Week, RecordsPeriod.Today, RecordsPeriod.Month, RecordsPeriod.All),
                        { if (it == RecordsPeriod.All) desktopText("全部时间") else it.text }, Modifier.width(94.dp),
                        onChange = { period = it; chosen = SessionSelection.Only() },
                    )
                    RecordLabelSelect(desktopText("标签筛选"), selectedLabel, names, labelsByName, Modifier.width(94.dp)) {
                        label = it
                        chosen = SessionSelection.Only()
                    }
                    Row(
                        Modifier.padding(start = 5.dp).height(34.dp)
                            .clickable(interactionSource = null, indication = null, role = Role.Checkbox) {
                                showBreaks = !showBreaks
                                chosen = SessionSelection.Only()
                            },
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CheckGlyph(if (showBreaks) ToggleableState.On else ToggleableState.Off)
                        RecordText(stringResource(Res.string.stats_show_breaks), color = palette.sub)
                    }
                }
                if (available < 435.dp) {
                    search(Modifier.fillMaxWidth())
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), content = { filters() })
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        search(Modifier.width(minOf(270.dp, available - 300.dp)))
                        filters()
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(
                    Modifier.fillMaxWidth().height(31.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RecordText(desktopText("{0} 条记录", filtered.size), color = palette.sub)
                    RecordText(desktopText("专注 {0}", minutesText(focusMinutes)), weight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    if (selection.isNotEmpty()) RecordText(desktopText("已选 {0} 条", selection.size), color = palette.sub)
                    RecordButton(
                        desktopText("删除所选"), Modifier.width(66.dp).height(31.dp),
                        enabled = selection.isNotEmpty() && !busy,
                        onClick = { deleting = selection; operationError = null },
                    ) {
                        RecordText(desktopText("删除所选"), color = if (selection.isNotEmpty()) palette.error else recordsMuted.copy(alpha = 0.5f))
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            item("columns") {
                Box(tableModifier) {
                    Column(Modifier.width(tableWidth)) {
                        Hairline(palette.border)
                        TableRow(tableWidth, 41.dp) {
                            cell(0) { RecordCheck(
                                desktopText("全选当前筛选结果"),
                                when {
                                    selection.isEmpty() -> ToggleableState.Off
                                    selection.size == ids.size -> ToggleableState.On
                                    else -> ToggleableState.Indeterminate
                                },
                                enabled = ids.isNotEmpty(),
                            ) { chosen = SessionSelection.Only(if (selection.size == ids.size) emptySet() else ids) } }
                            listOf(desktopText("时间 ↓"), desktopText("标签"), desktopText("时长"), desktopText("暂停"), desktopText("备注")).forEachIndexed { index, title ->
                                cell(index + 1) { CellText(title, color = recordsMuted, weight = FontWeight.SemiBold) }
                            }
                        }
                        Hairline(palette.border)
                    }
                }
            }
            if (groups.isEmpty()) {
                item("empty") {
                    Box(Modifier.fillMaxWidth().height(107.dp), contentAlignment = Alignment.Center) {
                        RecordText(desktopText("暂无记录"), color = recordsMuted)
                    }
                    Hairline()
                }
            }
            groups.forEach { (day, rows) ->
                item("day-$day") {
                    val work = rows.filter { it.session.isWork }
                    Box(tableModifier) {
                        Column(Modifier.width(tableWidth)) {
                            Row(
                                Modifier.fillMaxWidth().height(35.dp).background(palette.panel).padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val relative = when (day) {
                                    calendar.today -> desktopText("今天")
                                    calendar.today.minusDays(1) -> desktopText("昨天")
                                    else -> null
                                }
                                if (relative != null) {
                                    RecordText(relative, 11, weight = FontWeight.SemiBold)
                                    Spacer(Modifier.width(11.dp))
                                }
                                RecordText(day.toString(), 11, weight = if (relative == null) FontWeight.SemiBold else FontWeight.Normal)
                                Spacer(Modifier.weight(1f))
                                RecordText(desktopText("{0} 轮 · {1}", work.size, minutesText(work.sumOf { it.session.duration })), 11, recordsMuted)
                            }
                            Hairline()
                        }
                    }
                }
                items(rows, key = { it.session.id }, contentType = { "record" }) { entry ->
                    Box(tableModifier) {
                        HistoryEntry(
                            entry, calendar, tableWidth, entry.session.id in selection,
                            labelsByName[entry.session.label]?.colorIndex,
                            { chosen = SessionSelection.Only(if (entry.session.id in selection) selection - entry.session.id else selection + entry.session.id) },
                            { edit(entry) },
                        )
                    }
                }
            }
            item("total") {
                Spacer(Modifier.height(16.dp))
                RecordText(if (groups.isEmpty()) desktopText("无符合条件的记录") else desktopText("共 {0} 天", groups.size), 11, recordsMuted)
            }
        }
        VerticalScrollbar(
            rememberScrollbarAdapter(listState), Modifier.align(Alignment.CenterEnd).padding(vertical = 4.dp),
            style = recordsScrollbar(),
        )
    }

    if (editorOpen) {
        HistoryEditor(
            editing, labels, calendar,
            save = { session ->
                val original = editing?.session
                runRecordWrite {
                    if (original == null) repository.insertSession(session)
                    else repository.updateSession(original.id, session)
                }
            },
            bottomSpace = dialogBottomSpace(),
            onClose = { editorOpen = false; editing = null },
        )
    }
    if (deleting.isNotEmpty()) {
        val request = deleting
        RecordsDialog(dialogBottomSpace(), onClose = { if (!busy) deleting = emptySet() }) {
            DialogTitle(desktopText("删除所选 {0} 条记录？", request.size))
            Spacer(Modifier.height(20.dp))
            operationError?.let { RecordText(it, color = palette.error); Spacer(Modifier.height(12.dp)) }
            DialogActions(desktopText("删除"), busy, onCancel = { deleting = emptySet() }) {
                busy = true
                scope.launch {
                    val success = runRecordWrite { repository.deleteSessions(SessionSelection.Only(request)) }
                    busy = false
                    if (success) {
                        chosen = SessionSelection.Only(chosen.ids - request)
                        deleting = emptySet()
                        operationError = null
                    } else operationError = desktopText("删除失败，请重试。")
                }
            }
        }
    }
}

internal suspend fun runRecordWrite(write: suspend () -> Unit): Boolean = try {
    write()
    true
} catch (error: CancellationException) {
    throw error
} catch (error: Exception) {
    System.getLogger("Goodtime-L.Records").log(System.Logger.Level.ERROR, "Room write failed", error)
    false
}

@Composable
private fun HistoryEntry(
    entry: RecordEntry,
    calendar: RecordsCalendar,
    width: Dp,
    selected: Boolean,
    labelColor: Int?,
    toggle: () -> Unit,
    edit: () -> Unit,
) {
    val palette = LocalDesktopPalette.current
    val session = entry.session
    val start = calendar.dateTime(entry.start)
    val end = calendar.dateTime(session.timestamp)
    val input = remember { MutableInteractionSource() }
    val hovered by input.collectIsHoveredAsState()
    val rowFill = when {
        selected -> lerp(palette.background, palette.primary, 0.1f)
        hovered -> palette.panel
        else -> Color.Transparent
    }
    val label = if (session.isWork) labelText(session.label) else desktopText("休息")
    Column(Modifier.width(width).background(rowFill).hoverable(input)) {
        TableRow(width, 43.dp, Modifier.clickable(interactionSource = null, indication = null, onClick = edit)) {
            cell(0) { RecordCheck(desktopText("选择记录"), if (selected) ToggleableState.On else ToggleableState.Off, onClick = toggle) }
            val nextDay = if (start.toLocalDate() != entry.day) " +1" else ""
            val endDay = if (end.toLocalDate() != start.toLocalDate()) " +${end.toLocalDate().toEpochDay() - start.toLocalDate().toEpochDay()}" else ""
            cell(1) { CellText("${start.format(recordTime)} – ${end.format(recordTime)}$endDay$nextDay") }
            cell(2) { Row(
                Modifier.fillMaxSize().padding(start = 10.dp, end = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LabelDot(MaterialTheme.getLabelColor(if (session.isWork) labelColor ?: Label.DEFAULT_LABEL_COLOR_INDEX else Label.BREAK_COLOR_INDEX))
                RecordText(label)
            } }
            cell(3) { CellText(minutesText(session.duration)) }
            val pauseText = if (session.interruptions > 0) minutesText(session.interruptions) else "—"
            cell(4) { RecordsTooltip(pauseDetails(entry, calendar), modifier = Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                    CellText(pauseText, palette.sub)
                }
            } }
            val notes: @Composable () -> Unit = {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                    CellText(session.notes.ifBlank { "—" }, palette.sub)
                }
            }
            cell(5) { if (session.notes.isBlank()) notes() else RecordsTooltip(session.notes, modifier = Modifier.fillMaxSize(), content = notes) }
            if (session.isWork) cell(6) {
                RecordButton(desktopText("编辑记录"), Modifier.size(27.dp, 24.dp), radius = 4.dp, tooltip = true, onClick = edit) {
                    RecordIcon(RecordsIcon.Edit, palette.sub, 15.dp)
                }
            }
        }
        Hairline()
    }
}

internal fun pauseDetails(entry: RecordEntry, calendar: RecordsCalendar): String {
    val pauses = entry.session.timing?.pauses.orEmpty()
    if (pauses.isEmpty()) {
        return if (entry.session.interruptions == 0L) desktopText("无暂停") else desktopText("暂停 {0} 分钟，位置未知", entry.session.interruptions)
    }
    val format = DateTimeFormatter.ofPattern("HH:mm:ss")
    return pauses.joinToString(" · ") {
        "${calendar.dateTime(entry.start + it.start).format(format)} – ${calendar.dateTime(entry.start + it.end).format(format)}"
    }
}

@Composable
private fun TableRow(width: Dp, height: Dp, modifier: Modifier = Modifier, content: @Composable RecordsTableRow.() -> Unit) {
    Row(modifier.width(width).height(height), verticalAlignment = Alignment.CenterVertically) {
        RecordsTableRow(this, width).content()
    }
}

private class RecordsTableRow(private val row: RowScope, private val width: Dp) {
    @Composable
    fun cell(index: Int, content: @Composable () -> Unit) = with(row) {
        val dimensions = listOf(36.dp, width * .22f, width * .19f, width * .13f, width * .11f, 0.dp, 48.dp)
        val modifier = if (index == 5) Modifier.weight(1f) else Modifier.width(dimensions[index])
        Box(modifier.height(43.dp), contentAlignment = if (index == 0 || index == 6) Alignment.Center else Alignment.CenterStart) {
            content()
        }
    }
}

@Composable
private fun CellText(text: String, color: Color = LocalDesktopPalette.current.ink, weight: FontWeight = FontWeight.Normal) {
    RecordText(text, color = color, weight = weight, modifier = Modifier.padding(start = 10.dp, end = 5.dp))
}

@Composable
private fun RecordCheck(label: String, state: ToggleableState, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.size(28.dp).triStateToggleable(state, enabled = enabled, role = Role.Checkbox, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { CheckGlyph(state) }
}

@Composable
private fun CheckGlyph(state: ToggleableState) {
    val palette = LocalDesktopPalette.current
    Canvas(Modifier.size(13.dp)) {
        val checked = state != ToggleableState.Off
        val radius = CornerRadius(2.dp.toPx())
        val outline = 1.dp.toPx()
        val inset = Offset(outline / 2, outline / 2)
        val bounds = Size(size.width - outline, size.height - outline)
        drawRoundRect(
            if (checked) palette.primary else if (palette.background == Color.Black) palette.control else Color.White,
            cornerRadius = radius,
        )
        if (!checked) drawRoundRect(recordsCheckBorder(palette.background), inset, bounds, radius, style = Stroke(outline))
        if (state == ToggleableState.On) {
            drawLine(palette.onPrimary, Offset(size.width * .21f, size.height * .50f), Offset(size.width * .43f, size.height * .72f), outline * 1.5f)
            drawLine(palette.onPrimary, Offset(size.width * .43f, size.height * .72f), Offset(size.width * .80f, size.height * .29f), outline * 1.5f)
        }
        if (state == ToggleableState.Indeterminate) {
            drawLine(palette.onPrimary, Offset(size.width * .22f, size.height / 2), Offset(size.width * .78f, size.height / 2), outline * 1.5f)
        }
    }
}

private fun recordsCheckBorder(background: Color) = if (background == Color.Black) Color(0xFF9A9A9A) else Color(0xFF767676)

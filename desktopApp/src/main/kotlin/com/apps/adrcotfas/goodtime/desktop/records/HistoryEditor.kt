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
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.apps.adrcotfas.goodtime.data.model.Label
import com.apps.adrcotfas.goodtime.data.model.Session
import com.apps.adrcotfas.goodtime.desktop.desktopText
import com.apps.adrcotfas.goodtime.desktop.LocalDesktopPalette
import com.apps.adrcotfas.goodtime.records.RecordEntry
import com.apps.adrcotfas.goodtime.records.RecordsCalendar
import com.apps.adrcotfas.goodtime.records.editedRecord
import com.apps.adrcotfas.goodtime.ui.DatePickerDialog
import com.apps.adrcotfas.goodtime.ui.TimePicker
import java.awt.Cursor
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.launch

private enum class RecordPicker { Date, Start, End }

private val formDate = DateTimeFormatter.ofPattern("uuuu/MM/dd")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HistoryEditor(
    original: RecordEntry?,
    labels: List<Label>,
    calendar: RecordsCalendar,
    save: suspend (Session) -> Boolean,
    bottomSpace: Dp,
    onClose: () -> Unit,
) {
    val palette = LocalDesktopPalette.current
    val session = original?.session
    val today = calendar.dateTime(calendar.now).toLocalDate()
    val start = original?.let { calendar.dateTime(it.start) } ?: calendar.today.atTime(18, 0)
    val end = session?.let { calendar.dateTime(it.timestamp) } ?: start.plusMinutes(25)
    val dayDifference = ChronoUnit.DAYS.between(start.toLocalDate(), end.toLocalDate())
    val isWork = session?.isWork ?: true
    val activeNames = labels.filterNot { it.isArchived }.map { it.name }
    val firstLabel = session?.label
        ?: activeNames.firstOrNull { it != Label.DEFAULT_LABEL_NAME }
        ?: Label.DEFAULT_LABEL_NAME

    var date by remember { mutableStateOf(start.toLocalDate().format(formDate)) }
    var begin by remember { mutableStateOf(start.format(recordTime)) }
    var finish by remember { mutableStateOf(end.format(recordTime)) }
    var label by remember { mutableStateOf(firstLabel) }
    var pause by remember { mutableStateOf((session?.interruptions ?: 0).toString()) }
    var notes by remember { mutableStateOf(session?.notes.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    var picker by remember { mutableStateOf<RecordPicker?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }

    fun submit() {
        if (busy) return
        val day = parseDate(date)
        val from = parseTime(begin)
        val until = parseTime(finish)
        val minutes = pause.toLongOrNull()
        val validPause = minutes != null && (minutes in 0..1439 || minutes == session?.interruptions)
        val value = if (day != null && from != null && until != null && validPause && day <= today) {
            editedRecord(original, calendar, day.atTime(from), day.plusDays(dayDifference).atTime(until), minutes, label, notes)
        } else null
        if (value == null) {
            error = desktopText("结束时间须晚于开始时间，暂停须短于本轮时长。")
        } else {
            busy = true
            scope.launch {
                if (save(value)) onClose()
                else {
                    error = desktopText("保存失败，请重试。")
                    busy = false
                }
            }
        }
    }

    RecordsDialog(bottomSpace, onClose = { if (!busy) onClose() }) {
        DialogTitle(if (original == null) stringResource(Res.string.stats_add_session) else desktopText("编辑记录"))
        Spacer(Modifier.height(20.dp))
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            EditorField(desktopText("日期")) {
                EditorInputWithPicker(
                    date, { date = it }, desktopText("日期"), RecordsIcon.Calendar, 38.dp,
                    Modifier.focusRequester(focus), selectPrefix = 4, onSubmit = ::submit,
                ) {
                    picker = RecordPicker.Date
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                EditorField(desktopText("开始时间"), Modifier.weight(1f)) {
                    EditorInputWithPicker(begin, { begin = it }, desktopText("开始时间"), RecordsIcon.Clock, 38.6.dp, onSubmit = ::submit) { picker = RecordPicker.Start }
                }
                EditorField(desktopText("结束时间"), Modifier.weight(1f)) {
                    EditorInputWithPicker(finish, { finish = it }, desktopText("结束时间"), RecordsIcon.Clock, 38.6.dp, onSubmit = ::submit) { picker = RecordPicker.End }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                EditorField(desktopText("标签"), Modifier.weight(1f)) {
                    if (isWork) {
                        RecordSelect(
                            desktopText("标签"), label, (activeNames + firstLabel).distinct(), ::labelText,
                            Modifier.fillMaxWidth(), fill = palette.background, height = 38.dp, outlineFocus = true, onChange = { label = it },
                        )
                    } else {
                        RecordInput(desktopText("休息"), {}, desktopText("标签"), Modifier.fillMaxWidth().height(38.dp), palette.background, readOnly = true, outlineFocus = true)
                    }
                }
                EditorField(desktopText("暂停（分钟）"), Modifier.weight(1f)) {
                    PauseInput(pause, { pause = it }, ::submit)
                }
            }
            EditorField(desktopText("备注")) {
                NotesInput(notes) { if (it.length <= 300 || it.length < notes.length) notes = it }
            }
            if (error == null) {
                Spacer(Modifier.height(0.dp))
            } else {
                RecordText(checkNotNull(error), color = palette.error, lineHeight = 17)
            }
            DialogActions(desktopText("保存"), busy, onCancel = onClose, onConfirm = ::submit)
        }
        LaunchedEffect(Unit) { focus.requestFocus() }
    }

    when (picker) {
        RecordPicker.Date -> {
            val chosen = parseDate(date) ?: today
            val state = rememberDatePickerState(initialSelectedDateMillis = chosen.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
            DatePickerDialog(
                onConfirm = { date = Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC).toLocalDate().format(formDate) },
                onDismiss = { picker = null }, datePickerState = state,
            )
        }
        RecordPicker.Start, RecordPicker.End -> {
            val editingStart = picker == RecordPicker.Start
            val time = parseTime(if (editingStart) begin else finish) ?: LocalTime.NOON
            TimePicker(
                title = if (editingStart) desktopText("开始时间") else desktopText("结束时间"),
                onConfirm = {
                    val picked = LocalTime.of(it.hour, it.minute).format(recordTime)
                    if (editingStart) begin = picked else finish = picked
                    picker = null
                },
                onDismiss = { picker = null },
                timePickerState = rememberTimePickerState(time.hour, time.minute, is24Hour = true),
            )
        }
        null -> Unit
    }
}

private fun parseDate(text: String) = runCatching { LocalDate.parse(text.trim().replace('/', '-')) }.getOrNull()
private fun parseTime(text: String) = runCatching { LocalTime.parse(text.trim()) }.getOrNull()

@Composable
private fun EditorField(label: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier) {
        Box(Modifier.height(16.75.dp), contentAlignment = Alignment.CenterStart) {
            RecordText(label, color = LocalDesktopPalette.current.sub, lineHeight = 17)
        }
        Spacer(Modifier.height(6.dp))
        content()
    }
}

@Composable
private fun EditorInputWithPicker(
    text: String,
    onChange: (String) -> Unit,
    label: String,
    icon: RecordsIcon,
    height: Dp,
    modifier: Modifier = Modifier,
    selectPrefix: Int = 0,
    onSubmit: () -> Unit,
    onPick: () -> Unit,
) {
    val palette = LocalDesktopPalette.current
    RecordInput(
        text, onChange, label, modifier.fillMaxWidth().height(height), palette.background,
        outlineFocus = true, selectPrefix = selectPrefix, onSubmit = onSubmit,
        trailingButton = {
            RecordButton(desktopText("选择{0}", label), Modifier.size(16.dp, 24.dp), tooltip = true, onClick = onPick) {
                RecordIcon(icon, palette.ink, 14.dp)
            }
        },
    )
}

@Composable
private fun PauseInput(value: String, onChange: (String) -> Unit, onSubmit: () -> Unit) {
    val palette = LocalDesktopPalette.current
    fun step(delta: Int) {
        onChange(((value.toIntOrNull() ?: 0).coerceIn(0, 1439) + delta).coerceIn(0, 1439).toString())
    }
    RecordInput(
        value, { if (it.all { char -> char in '0'..'9' }) onChange(it) }, desktopText("暂停（分钟）"),
        Modifier.fillMaxWidth().padding(top = 1.dp).height(37.dp).onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (event.key) {
                Key.DirectionUp -> step(1)
                Key.DirectionDown -> step(-1)
                else -> return@onPreviewKeyEvent false
            }
            true
        },
        palette.background,
        outlineFocus = true, onSubmit = onSubmit,
        trailingOnHover = true,
        trailingButton = {
            Column {
                RecordButton(desktopText("增加暂停分钟"), Modifier.size(15.dp, 10.dp), radius = 2.dp, tooltip = true, onClick = { step(1) }) {
                    RecordIcon(RecordsIcon.Up, palette.ink, 8.dp)
                }
                RecordButton(desktopText("减少暂停分钟"), Modifier.size(15.dp, 10.dp), radius = 2.dp, tooltip = true, onClick = { step(-1) }) {
                    RecordIcon(RecordsIcon.Down, palette.ink, 8.dp)
                }
            }
        },
    )
}

@Composable
private fun NotesInput(text: String, onChange: (String) -> Unit) {
    val palette = LocalDesktopPalette.current
    BoxWithConstraints {
        var height by remember { mutableStateOf(55.dp) }
        val maxHeight = maxHeight.coerceAtLeast(55.dp)
        Box(Modifier.fillMaxWidth().height(height.coerceAtMost(maxHeight))) {
            RecordInput(
                text, onChange, desktopText("备注"), Modifier.matchParentSize(),
                palette.background, singleLine = false, outlineFocus = true,
            )
            Canvas(
                Modifier.align(Alignment.BottomEnd).size(12.dp)
                    .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.S_RESIZE_CURSOR)))
                    .pointerInput(maxHeight) {
                        detectVerticalDragGestures { change, amount ->
                            change.consume()
                            height = (height + amount.toDp()).coerceIn(55.dp, maxHeight)
                        }
                    },
            ) {
                val edge = 3.dp.toPx()
                val diagonal = 6.dp.toPx()
                drawLine(palette.sub, Offset(size.width - edge - diagonal, size.height - edge), Offset(size.width - edge, size.height - edge - diagonal), 1.dp.toPx())
                drawLine(palette.sub, Offset(size.width - edge - diagonal / 2, size.height - edge), Offset(size.width - edge, size.height - edge - diagonal / 2), 1.dp.toPx())
            }
        }
    }
}

@Composable
internal fun DialogTitle(title: String) {
    Box(Modifier.height(26.dp), contentAlignment = Alignment.CenterStart) {
        RecordText(title, 18, weight = FontWeight.Medium, lineHeight = 26)
    }
}

@Composable
internal fun RecordsDialog(bottomSpace: Dp, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val palette = LocalDesktopPalette.current
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false,
            scrimColor = Color.Black.copy(alpha = 0.6f),
        ),
    ) {
        // Compose centers in the client area. Balance the system caption when it is present.
        BoxWithConstraints(Modifier.padding(bottom = bottomSpace)) {
            val shape = RoundedCornerShape(10.dp)
            Column(
                Modifier.width((maxWidth - 24.dp).coerceIn(0.dp, 440.dp))
                    .heightIn(max = maxHeight * 0.9f)
                    .dropShadow(shape, Shadow(radius = 30.dp, color = Color.Black.copy(alpha = 0.533f), offset = DpOffset(0.dp, 24.dp)))
                    .background(palette.raisedPanel, shape)
                    .border(1.dp, palette.border, shape)
                    .verticalScroll(rememberScrollState())
                    .padding(23.dp),
                content = content,
            )
        }
    }
}

@Composable
internal fun DialogActions(confirm: String, busy: Boolean, onCancel: () -> Unit, onConfirm: () -> Unit) {
    val palette = LocalDesktopPalette.current
    Row(Modifier.fillMaxWidth().padding(top = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
        RecordButton(desktopText("取消"), Modifier.size(60.dp, 37.dp), enabled = !busy, border = palette.border, onClick = onCancel) {
            RecordText(desktopText("取消"), 13)
        }
        RecordButton(
            confirm, Modifier.size(60.dp, 37.dp), enabled = !busy,
            fill = palette.primary, hover = lerp(palette.primary, Color.White, 0.08f), border = palette.primary, onClick = onConfirm,
        ) { RecordText(confirm, 13, palette.onPrimary, FontWeight.SemiBold) }
    }
}

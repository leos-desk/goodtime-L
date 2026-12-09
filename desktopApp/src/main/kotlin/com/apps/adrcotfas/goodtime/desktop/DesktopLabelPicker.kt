// SPDX-License-Identifier: GPL-3.0-or-later
package com.apps.adrcotfas.goodtime.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.defaultScrollbarStyle
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.window.DialogModalityType
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.WindowDecoration
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberDialogState
import com.apps.adrcotfas.goodtime.data.settings.DesktopWindowBounds
import com.apps.adrcotfas.goodtime.ui.bodyFontFamily
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import kotlin.math.roundToInt

internal data class LabelPickerOption(val key: String?, val title: String, val color: Color?)

internal enum class LabelPickerPlacement {
    AboveCentered, BelowRight, OutsideAboveCentered, OutsideBelowCentered;

    val outside get() = this == OutsideAboveCentered || this == OutsideBelowCentered
}

@Composable
internal fun DesktopLabelPicker(
    options: List<LabelPickerOption>,
    activeCount: Int,
    selectedKey: String?,
    placement: LabelPickerPlacement,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
    onCreate: (() -> Unit)? = null,
    clearHeightAbove: Dp = Dp.Unspecified,
    nativeAnchor: DesktopWindowBounds? = null,
    nativeAlwaysOnTop: Boolean = false,
    onExpandedChange: ((Boolean) -> Unit)? = null,
    trigger: @Composable (open: () -> Unit) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    if (expanded && onExpandedChange != null) {
        DisposableEffect(Unit) {
            onDispose { onExpandedChange(false) }
        }
    }
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize

    Box(modifier.onGloballyPositioned { bounds = it.boundsInWindow() }) {
        trigger {
            expanded = true
            onExpandedChange?.invoke(true)
        }
        if (expanded) {
            val above = placement == LabelPickerPlacement.AboveCentered
            val geometry = with(density) {
                LabelPickerPosition(placement, (if (above || placement.outside) 7.dp else 6.dp).roundToPx(), 6.dp.roundToPx())
            }
            val viewportHeight = if (window.height > 0) {
                val before = bounds.top.roundToInt() - geometry.gap - geometry.inset
                val after = window.height - bounds.bottom.roundToInt() - geometry.gap - geometry.inset
                // Above the timer label is the only side that leaves the digits unobstructed.
                val usable = if (above) before else maxOf(before, after)
                with(density) { usable.coerceAtLeast(1).toDp() }
            } else 360.dp
            val searchable = activeCount > 8
            val safeHeight = when {
                placement.outside && clearHeightAbove != Dp.Unspecified -> clearHeightAbove.coerceAtLeast(1.dp)
                above && clearHeightAbove != Dp.Unspecified -> timerLabelPickerHeight(
                    viewportHeight, clearHeightAbove, searchable, onCreate != null,
                )
                else -> viewportHeight
            }
            val dismiss = { expanded = false }
            val availableWidth = with(density) {
                (window.width - geometry.inset * 2).coerceAtLeast(0).toDp()
            }
            val width = (if (searchable) 236.dp else 196.dp).let { if (availableWidth > 0.dp) minOf(it, availableWidth) else it }
            val content: @Composable (Modifier) -> Unit = { modifierForSize ->
                LabelPickerContent(
                    options, selectedKey, searchable, safeHeight, onCreate?.let { { dismiss(); it() } },
                    onSelect = { key -> dismiss(); onSelect(key) },
                    modifier = modifierForSize.width(width).heightIn(max = safeHeight),
                )
            }
            if (placement.outside && nativeAnchor != null) {
                MiniLabelPickerWindow(
                    nativeAnchor, width, safeHeight, placement == LabelPickerPlacement.OutsideAboveCentered,
                    nativeAlwaysOnTop, dismiss, content,
                )
            } else {
                Popup(
                    popupPositionProvider = geometry,
                    onDismissRequest = dismiss,
                    properties = PopupProperties(focusable = true),
                ) { content(Modifier) }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun MiniLabelPickerWindow(
    owner: DesktopWindowBounds,
    width: Dp,
    maximumHeight: Dp,
    above: Boolean,
    alwaysOnTop: Boolean,
    dismiss: () -> Unit,
    content: @Composable (Modifier) -> Unit,
) {
    var menuHeight by remember { mutableStateOf(maximumHeight) }
    val x = (owner.x + (owner.width - width.value) / 2).dp
    val y = if (above) owner.y.dp - 7.dp - menuHeight else (owner.y + owner.height).dp + 7.dp
    val position = WindowPosition(x, y)
    val state = rememberDialogState(position = position, size = DpSize(width, Dp.Unspecified))
    LaunchedEffect(position) { state.position = position }
    val onDismiss by rememberUpdatedState(dismiss)
    DialogWindow(
        onCloseRequest = dismiss,
        state = state,
        title = desktopText("Goodtime-L · 标签选择"),
        decoration = WindowDecoration.Undecorated(),
        transparent = true,
        resizable = false,
        alwaysOnTop = alwaysOnTop,
        modalityType = DialogModalityType.Modeless,
        onPreviewKeyEvent = { event ->
            if (event.key == Key.Escape && event.type == KeyEventType.KeyDown) {
                dismiss()
                true
            } else false
        },
    ) {
        val density = LocalDensity.current
        DisposableEffect(window) {
            val listener = object : WindowAdapter() {
                override fun windowLostFocus(event: WindowEvent) = onDismiss()
            }
            window.addWindowFocusListener(listener)
            onDispose { window.removeWindowFocusListener(listener) }
        }
        content(Modifier.onSizeChanged { menuHeight = with(density) { it.height.toDp() } })
    }
}

internal data class LabelPickerPosition(
    val placement: LabelPickerPlacement,
    val gap: Int,
    val inset: Int,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val above = placement == LabelPickerPlacement.AboveCentered
        val x = if (above) {
            anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2
        } else {
            anchorBounds.right - popupContentSize.width
        }
        val below = anchorBounds.bottom + gap
        val before = anchorBounds.top - gap - popupContentSize.height
        val y = if (!above && below + popupContentSize.height <= windowSize.height - inset) below else before
        val maxX = (windowSize.width - popupContentSize.width - inset).coerceAtLeast(inset)
        val maxY = (windowSize.height - popupContentSize.height - inset).coerceAtLeast(inset)
        return IntOffset(x.coerceIn(inset, maxX), y.coerceIn(inset, maxY))
    }
}

@Composable
private fun LabelPickerContent(
    options: List<LabelPickerOption>,
    selectedKey: String?,
    searchable: Boolean,
    heightLimit: Dp,
    onCreate: (() -> Unit)?,
    onSelect: (String?) -> Unit,
    modifier: Modifier,
) {
    val palette = LocalDesktopPalette.current
    val dark = palette.background == Color.Black
    val surface = if (dark) palette.raisedPanel else palette.panel
    val selectedFill = if (dark) Color(0xFF213B31) else Color(0xFFCEE9DC)
    val style = TextStyle(color = palette.ink, fontFamily = bodyFontFamily(), fontSize = 13.sp)
    val menuShape = RoundedCornerShape(8.dp)
    val focus = remember { FocusRequester() }
    val contentLimit = (heightLimit - pickerPadding * 2).coerceAtLeast(0.dp)
    val searchHeight = if (searchable) pickerSectionHeight else 0.dp
    val createHeight = if (onCreate != null) pickerSectionHeight else 0.dp
    val normalListHeight = roundedPickerListHeight((contentLimit - searchHeight - createHeight).coerceAtLeast(0.dp))
    val compactViewport = normalListHeight == 0.dp
    var query by remember { mutableStateOf("") }
    val visible = remember(options, query) {
        val term = query.trim()
        options.filter { it.key == null || it.title.contains(term, ignoreCase = true) }
    }
    val list = rememberLazyListState()
    var highlighted by remember(visible) {
        mutableIntStateOf(visible.indexOfFirst { it.key == selectedKey }.coerceAtLeast(0))
    }
    var usingKeys by remember { mutableStateOf(false) }
    val count = visible.size + if (onCreate != null) 1 else 0

    LaunchedEffect(searchable) {
        withFrameNanos { }
        focus.requestFocus()
    }
    LaunchedEffect(highlighted, visible, usingKeys) {
        if (usingKeys || !compactViewport) {
            val offset = if (compactViewport && searchable) 1 else 0
            val target = highlighted + offset
            val inList = highlighted in visible.indices ||
                compactViewport && onCreate != null && highlighted == visible.size
            val layout = list.layoutInfo
            val fullyVisible = layout.visibleItemsInfo.any {
                it.index == target && it.offset >= layout.viewportStartOffset &&
                    it.offset + it.size <= layout.viewportEndOffset
            }
            if (inList && !fullyVisible) list.scrollToItem(target)
        }
    }

    val changeQuery: (String) -> Unit = { query = it; usingKeys = false }
    val rows: @Composable (Int, LabelPickerOption) -> Unit = { index, option ->
        PickerRow(
            option.title, option.color, option.key == selectedKey, usingKeys && index == highlighted,
            selectedFill, style,
        ) { onSelect(option.key) }
    }
    val createRow: @Composable () -> Unit = {
        if (onCreate != null) {
            PickerSeparator()
            PickerRow(
                desktopText("新建标签"), null, false, usingKeys && highlighted == visible.size,
                selectedFill, style.copy(color = palette.primary), prefix = "+", action = onCreate,
            )
        }
    }

    Column(
        modifier.clip(menuShape)
            .background(surface)
            .border(1.dp, palette.border, menuShape)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || count == 0) {
                    false
                } else when (event.key) {
                    Key.DirectionDown, Key.DirectionUp -> {
                        usingKeys = true
                        val step = if (event.key == Key.DirectionDown) 1 else -1
                        highlighted = (highlighted + step + count) % count
                        true
                    }
                    Key.Enter, Key.NumPadEnter -> {
                        if (highlighted in visible.indices) onSelect(visible[highlighted].key)
                        else onCreate?.invoke()
                        true
                    }
                    else -> false
                }
            }
            .then(if (searchable) Modifier else Modifier.focusRequester(focus).focusable())
            .padding(pickerPadding),
    ) {
        if (compactViewport) {
            LabelPickerList(list, Modifier.heightIn(max = contentLimit)) {
                if (searchable) item { PickerSearch(query, changeQuery, focus, style) }
                if (visible.isEmpty()) item { EmptyTagSearch(style) }
                itemsIndexed(visible, key = { _, option -> option.key ?: "" }) { index, option -> rows(index, option) }
                if (onCreate != null) item { createRow() }
            }
        } else {
            if (searchable) PickerSearch(query, changeQuery, focus, style)
            if (visible.isEmpty()) {
                EmptyTagSearch(style)
            } else {
                LabelPickerList(list, Modifier.weight(1f, fill = false).heightIn(max = normalListHeight)) {
                    itemsIndexed(visible, key = { _, option -> option.key ?: "" }) { index, option -> rows(index, option) }
                }
            }
            createRow()
        }
    }
}

@Composable
private fun LabelPickerList(list: LazyListState, modifier: Modifier, content: LazyListScope.() -> Unit) {
    val scrollable = list.canScrollForward || list.canScrollBackward
    Box(modifier) {
        LazyColumn(
            Modifier.fillMaxWidth().padding(end = if (scrollable) 8.dp else 0.dp),
            state = list,
            verticalArrangement = Arrangement.spacedBy(2.dp),
            flingBehavior = rememberSnapFlingBehavior(list, SnapPosition.Start),
            content = content,
        )
        if (scrollable) {
            val palette = LocalDesktopPalette.current
            Box(Modifier.matchParentSize()) {
                VerticalScrollbar(
                    rememberScrollbarAdapter(list),
                    Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                    style = defaultScrollbarStyle().copy(
                        thickness = 6.dp,
                        unhoverColor = palette.sub.copy(alpha = .55f),
                        hoverColor = palette.sub,
                    ),
                )
            }
        }
    }
}

private val pickerPadding = 6.dp
private val pickerRowHeight = 32.dp
private val pickerSectionHeight = pickerRowHeight + 9.dp

internal fun timerLabelPickerHeight(viewport: Dp, clearAboveDigits: Dp, searchable: Boolean, hasCreateRow: Boolean): Dp {
    var minimum = pickerPadding * 2 + pickerRowHeight
    if (searchable) minimum += pickerSectionHeight
    if (hasCreateRow) minimum += pickerSectionHeight
    return minOf(viewport, maxOf(clearAboveDigits, minimum))
}

private fun roundedPickerListHeight(available: Dp): Dp {
    val rowAndGap = pickerRowHeight.value + 2f
    val rows = ((available.value + 2f) / rowAndGap).toInt()
    return if (rows == 0) 0.dp else (rows * rowAndGap - 2f).dp
}

@Composable
private fun PickerSearch(
    query: String,
    onChange: (String) -> Unit,
    focus: FocusRequester,
    style: TextStyle,
) {
    val palette = LocalDesktopPalette.current
    val shape = RoundedCornerShape(5.dp)
    BasicTextField(
        value = query,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().height(pickerRowHeight)
            .focusRequester(focus)
            .clip(shape).background(palette.background)
            .border(1.dp, palette.border, shape)
            .semantics { contentDescription = desktopText("搜索标签") },
        singleLine = true,
        textStyle = style,
        cursorBrush = SolidColor(palette.primary),
        decorationBox = { field ->
            Box(Modifier.fillMaxWidth().padding(horizontal = 9.dp), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) Text(desktopText("搜索标签"), style = style.copy(color = palette.sub))
                field()
            }
        },
    )
    PickerSeparator()
}

@Composable
private fun EmptyTagSearch(style: TextStyle) {
    val palette = LocalDesktopPalette.current
    Box(Modifier.fillMaxWidth().height(pickerRowHeight).padding(horizontal = 9.dp), contentAlignment = Alignment.CenterStart) {
        Text(desktopText("没有匹配的标签"), style = style.copy(color = palette.sub))
    }
}

@Composable
private fun PickerSeparator() {
    Spacer(Modifier.height(4.dp))
    Spacer(Modifier.fillMaxWidth().height(1.dp).background(LocalDesktopPalette.current.divider))
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun PickerRow(
    title: String,
    color: Color?,
    chosen: Boolean,
    highlighted: Boolean,
    selectedFill: Color,
    style: TextStyle,
    prefix: String? = null,
    action: () -> Unit,
) {
    val palette = LocalDesktopPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        Modifier.fillMaxWidth().height(pickerRowHeight).clip(RoundedCornerShape(5.dp))
            .background(when {
                chosen -> selectedFill
                hovered || highlighted -> palette.control
                else -> Color.Transparent
            })
            .hoverable(interaction)
            .clickable(interaction, indication = null, role = Role.Button, onClick = action)
            .semantics { if (prefix == null) selected = chosen }
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        if (prefix == null) {
            Spacer(Modifier.size(8.dp).background(color ?: Color.Transparent, CircleShape))
        } else {
            Text(prefix, style = style, modifier = Modifier.width(8.dp), maxLines = 1, softWrap = false)
        }
        Text(title, Modifier.weight(1f), style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (chosen) {
            Canvas(Modifier.size(14.dp)) {
                val elbow = Offset(size.width * .40f, size.height * .71f)
                drawLine(palette.primary, Offset(size.width * .18f, size.height * .49f), elbow, 1.65.dp.toPx(), StrokeCap.Round)
                drawLine(palette.primary, elbow, Offset(size.width * .83f, size.height * .27f), 1.65.dp.toPx(), StrokeCap.Round)
            }
        }
    }
}

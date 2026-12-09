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

import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.State
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.ApplicationScope
import com.apps.adrcotfas.goodtime.bl.DomainTimerData
import com.apps.adrcotfas.goodtime.bl.EventListener
import com.apps.adrcotfas.goodtime.bl.FinishActionType
import com.apps.adrcotfas.goodtime.bl.TimeProvider
import com.apps.adrcotfas.goodtime.bl.TimerRuntimeState
import com.apps.adrcotfas.goodtime.main.PauseDurationText
import com.apps.adrcotfas.goodtime.main.currentPauseMillis
import com.apps.adrcotfas.goodtime.bl.TimerManager
import com.apps.adrcotfas.goodtime.bl.TimerState
import com.apps.adrcotfas.goodtime.bl.TimerType
import com.apps.adrcotfas.goodtime.bl.getBaseTime
import com.apps.adrcotfas.goodtime.bl.isBreak
import com.apps.adrcotfas.goodtime.bl.isRunning
import com.apps.adrcotfas.goodtime.common.formatMillisToTime
import com.apps.adrcotfas.goodtime.data.model.Label
import com.apps.adrcotfas.goodtime.data.model.isDefault
import com.apps.adrcotfas.goodtime.data.settings.DesktopWindowPreferences
import com.apps.adrcotfas.goodtime.data.settings.DesktopWindowBounds
import com.apps.adrcotfas.goodtime.data.settings.TimerStyleData
import com.apps.adrcotfas.goodtime.desktop.desktopText
import com.apps.adrcotfas.goodtime.desktop.DesktopAppScope
import com.apps.adrcotfas.goodtime.desktop.DesktopLabelPicker
import com.apps.adrcotfas.goodtime.desktop.LabelPickerOption
import com.apps.adrcotfas.goodtime.desktop.LabelPickerPlacement
import com.apps.adrcotfas.goodtime.desktop.DesktopWindowScope
import com.apps.adrcotfas.goodtime.desktop.LocalDesktopPalette
import com.apps.adrcotfas.goodtime.desktop.desktopDefaults
import com.apps.adrcotfas.goodtime.main.CurrentStatusSection
import com.apps.adrcotfas.goodtime.main.TimerTextView
import com.apps.adrcotfas.goodtime.ui.getLabelColor
import com.apps.adrcotfas.goodtime.ui.timerFontRobotoMap
import goodtime_productivity.shared.generated.resources.Res
import goodtime_productivity.shared.generated.resources.main_skip
import goodtime_productivity.shared.generated.resources.main_stop
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.map
import org.koin.core.Koin

internal fun desktopFocusEventListeners(koin: Koin): List<EventListener> = listOf(DesktopFocusAlerts())

@Composable
internal fun ApplicationScope.FocusApplication(scope: DesktopAppScope) {
    val windows = remember(scope) { focusWindows(scope) }
    ObserveFocusWindows(scope, windows)
    GlobalFocusShortcutBindings(scope, windows)
    DesktopPlatformServices(scope, windows)
    UltraToolsWindow(scope, windows)
    LaunchedEffect(scope) {
        // The app owns the expiry observer so navigation or closing a native window cannot stop it.
        val timer = scope.services.timer
        timer.awaitReady()
        val clock = scope.services.timeProvider
        timer.timerData.map { it.runtime }.distinctUntilChanged().collectLatest { runtime ->
            windows.onTimerRuntimeChanged(runtime)
            if (runtime.state != TimerState.FINISHED) scope.finishedIdleSelection = null
            while (runtime.state.isRunning && !timer.catchUpIfExpired()) delay(250)
            if (runtime.state == TimerState.FINISHED) {
                delay((TimerManager.AUTOSTART_TIMEOUT - (clock.elapsedRealtime() - runtime.endTime)).coerceAtLeast(0))
                timer.completeFinishedSession(runtime, session = null, includeIdle = false, startNext = false)
            }
        }
    }
}

@Composable
internal fun FocusFeature(scope: DesktopWindowScope, immersive: Boolean = false) {
    val services = scope.app.services
    val settings by services.settings.settings.collectAsState(desktopDefaults)
    val windowSettings by services.windowSettings.settings.collectAsState(DesktopWindowPreferences())
    val timer = services.timer
    val data by timer.timerData.collectAsState()
    val restored by produceState(false, timer) {
        timer.awaitReady()
        value = true
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = maxWidth.value
        val compact = width <= 820
        val innerWidth = when {
            width <= 520 -> width * 0.68f
            compact -> (width * 0.52f).coerceAtLeast(200f)
            else -> (width * 0.44f).coerceIn(240f, 560f)
        }
        val referenceSize = if (width <= 520) {
            (innerWidth * 0.28f).coerceIn(44f, 105f)
        } else {
            (innerWidth * 0.30f).coerceIn(72f, 148f)
        }

        val timerAreaWidth = (maxWidth - 96.dp).coerceAtLeast(1.dp)
        // Roboto Mono advances 0.6 em per character, including the colon. Five cells match Android.
        val fontSize = minOf(referenceSize * windowSettings.timerScalePercent.coerceIn(75, 125) / 100, timerAreaWidth.value / 3f)
        val digitHeight = (fontSize * 1.33f).dp
        val finished = restored && data.runtime.state == TimerState.FINISHED
        val narrowCards = width <= 740
        val stackedCards = width <= 570
        val cardsBottom = if (stackedCards) 44.dp else 48.dp
        val naturalCardsHeight = when {
            stackedCards -> 373.dp
            narrowCards -> 197.dp
            else -> 209.dp
        }
        // Preserve the ordinary timer position wherever its visible digits fit above the cards.
        val timerHalfInk = digitHeight * .32f
        val reservedTimer = (timerHalfInk * 2 + 22.dp).coerceAtMost(maxHeight / 2)
        val maxCardsHeight = (maxHeight - cardsBottom - reservedTimer).coerceAtLeast(1.dp)
        val cardTop = maxHeight - cardsBottom - minOf(naturalCardsHeight, maxCardsHeight)
        val timerCenter = maxHeight / 2
        val timerShift = if (finished) (cardTop - timerCenter - timerHalfInk - 8.dp).coerceAtMost(0.dp) else 0.dp
        FocusTimerFace(
            timer, services.timeProvider, data, restored, settings.timerStyle, fontSize, digitHeight,
            Modifier.align(Alignment.Center).offset(y = timerShift).width((fontSize * 3.3f).dp.coerceAtMost(timerAreaWidth)),
            scope.app.windowState.displaysContent, completed = finished,
            onToggleFinished = { scope.app.finishedCardAction?.invoke(true) },
        )
        if (LocalFocusLabelVisible.current) {
            val labelMenuHeight = timerCenter - timerHalfInk - 12.dp - 24.dp - 7.dp
            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp)) {
                TimerLabel(
                    scope.app, data, MaterialTheme.getLabelColor(data.label.label.colorIndex), 15, 24, 7.dp, 8.dp,
                    clearHeightAbove = labelMenuHeight,
                )
            }
        }
        FocusTimeline(
            services, settings.workdayStart, compact, minimal = true, immersive = immersive,
            onCompletionHome = finished,
        )
        if (finished) {
            val cardWidth = when {
                stackedCards -> maxWidth - 44.dp
                narrowCards -> maxWidth - 62.dp
                else -> minOf(800.dp, maxWidth - 84.dp)
            }
            DesktopFinishedCards(
                scope.app, data, settings, cardWidth.coerceAtLeast(1.dp), maxCardsHeight,
                narrowCards, stackedCards, Modifier.align(Alignment.BottomCenter).padding(bottom = cardsBottom),
            )
        }
    }
}

@Composable
internal fun FocusTimerFace(
    timer: TimerManager,
    clock: TimeProvider,
    data: DomainTimerData,
    restored: Boolean,
    style: TimerStyleData,
    fontSize: Float,
    digitHeight: Dp,
    modifier: Modifier,
    displaysContent: Boolean,
    sideSlotHeight: Dp = 44.dp,
    actionSize: Dp = 32.dp,
    allowHoverActions: Boolean = true,
    statusOffset: Dp = 0.dp,
    completed: Boolean = false,
    onToggleFinished: () -> Unit = {},
) {
    val type = data.runtime.type
    val state = data.runtime.state
    val active = state == TimerState.RUNNING || state == TimerState.PAUSED
    val canToggle = restored && (state != TimerState.RUNNING || data.canPause())
    val hover = remember { MutableInteractionSource() }
    val hovering by hover.collectIsHoveredAsState()
    val millis = timerDisplayMillis(data, clock, displaysContent)
    val labelColor = MaterialTheme.getLabelColor(data.label.label.colorIndex)

    Column(modifier.hoverable(hover), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.height(sideSlotHeight), contentAlignment = Alignment.BottomCenter) {
            CurrentStatusSection(
                modifier = Modifier.offset(y = statusOffset),
                color = labelColor,
                isBreak = type.isBreak,
                isActive = active,
                isPaused = state == TimerState.PAUSED,
                isCountdown = data.label.profile.isCountdown,
                streak = data.longBreakData.streak,
                sessionsBeforeLongBreak = data.inUseSessionsBeforeLongBreak(),
                breakBudget = data.getBreakBudget(clock.elapsedRealtime()).inWholeMinutes,
                showStatus = style.showStatus && state != TimerState.PAUSED,
                showStreak = style.showStreak,
                showBreakBudget = style.showBreakBudget && data.label.profile.isBreakEnabled && !type.isBreak,
            )
        }
        Box(Modifier.height(digitHeight), contentAlignment = Alignment.Center) {
            TimerTextView(
                modifier = Modifier.clickable(
                    interactionSource = null,
                    indication = null,
                    enabled = canToggle,
                    role = Role.Button,
                    onClickLabel = focusToggleLabel(state, type.isBreak),
                ) { if (completed) onToggleFinished() else toggleFocusTimer(timer, clock) },
                millis = { millis.value },
                color = focusTimerColor(data).let { if (completed) it.copy(alpha = .60f) else it },
                timerStyle = style,
                isPaused = state == TimerState.PAUSED,
                fontSize = fontSize.sp,
                steadyPause = true,
            )
        }
        Box(Modifier.height(sideSlotHeight), contentAlignment = Alignment.Center) {
            val paused = state == TimerState.PAUSED
            val compact = sideSlotHeight <= 26.dp
            if (paused && restored) {
                val pauseMillis = desktopPauseMillis(data.runtime, clock, displaysContent)
                PauseDurationText(
                    { pauseMillis.value },
                    Modifier.align(Alignment.TopCenter),
                    compact = compact,
                    fontSize = if (compact) 12.sp else 15.sp,
                )
            }
            if (allowHoverActions && hovering && restored && active) {
                val actionsModifier = if (paused) {
                    Modifier.align(Alignment.BottomCenter).offset(y = if (compact) 12.dp else 5.dp)
                } else Modifier
                Row(actionsModifier, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    TimerAuxiliaryButton(desktopText("重置计时"), FocusSymbol.Reset, actionSize) {
                        timer.reset(FinishActionType.MANUAL_DO_NOTHING)
                    }
                    // The break budget can become sufficient while the pointer stays still.
                    val canSkip = remember(data, millis.value) { data.canSkip(clock.elapsedRealtime()) }
                    if (canSkip) {
                        TimerAuxiliaryButton(stringResource(Res.string.main_skip), FocusSymbol.Finish, actionSize) {
                            if (timer.timerData.value.canSkip(clock.elapsedRealtime())) timer.skip()
                        }
                    }
                    if (data.canAddMinute()) {
                        TimerAuxiliaryButton(desktopText("+1 分钟"), FocusSymbol.AddMinute, actionSize, timer::addOneMinute)
                    }
                    TimerAuxiliaryButton(stringResource(Res.string.main_stop), FocusSymbol.Close, actionSize) {
                        timer.reset()
                    }
                }
            }
        }
    }
}

@Composable
internal fun desktopPauseMillis(runtime: TimerRuntimeState, clock: TimeProvider, displaysContent: Boolean): State<Long> =
    produceState(runtime.currentPauseMillis(clock.elapsedRealtime()), runtime.lastPauseTime, displaysContent) {
        do {
            value = runtime.currentPauseMillis(clock.elapsedRealtime())
            if (!displaysContent) break
            delay(1000L - value % 1000L)
        } while (true)
    }

@Composable
private fun TimerAuxiliaryButton(label: String, symbol: FocusSymbol, size: Dp, action: () -> Unit) {
    val palette = LocalDesktopPalette.current
    FocusButton(
        label, symbol, Modifier.size(size), CircleShape,
        palette.control, palette.sub, palette.border, palette.ink,
        minOf(16.dp, size * 0.56f), action = action,
    )
}

internal fun toggleFocusTimer(timer: TimerManager, clock: TimeProvider) {
    val data = timer.timerData.value
    when (data.runtime.state) {
        TimerState.RESET -> timer.start()
        TimerState.RUNNING, TimerState.PAUSED -> timer.toggle()
        TimerState.FINISHED -> if (data.isBreakBudgetDepleted(clock.elapsedRealtime())) {
            timer.reset(FinishActionType.MANUAL_DO_NOTHING)
            timer.start()
        } else {
            timer.next()
        }
    }
}

internal fun focusToggleLabel(state: TimerState, isBreak: Boolean): String = when (state) {
    TimerState.RESET -> if (isBreak) desktopText("开始休息") else desktopText("开始专注")
    TimerState.RUNNING -> desktopText("暂停")
    TimerState.PAUSED, TimerState.FINISHED -> desktopText("继续")
}

@Composable
internal fun focusTimerColor(data: DomainTimerData): Color =
    MaterialTheme.getLabelColor(if (data.runtime.type.isBreak) Label.BREAK_COLOR_INDEX else data.label.label.colorIndex)

@Composable
internal fun TimerLabel(
    app: DesktopAppScope,
    data: DomainTimerData,
    color: Color,
    size: Int,
    height: Int,
    dot: Dp,
    gap: Dp,
    clearHeightAbove: Dp = Dp.Unspecified,
    pickerPlacement: LabelPickerPlacement = LabelPickerPlacement.AboveCentered,
    nativeAnchor: DesktopWindowBounds? = null,
) {
    val type = data.runtime.type
    val mode = focusWindows(app).mode
    val floating = mode == FocusWindowMode.Standard || mode == FocusWindowMode.Mini
    val label = if (floating) focusLabelName(data.getLabelName()) else when (type) {
        TimerType.BREAK -> desktopText("短休息")
        TimerType.LONG_BREAK -> desktopText("长休息")
        TimerType.FOCUS -> focusLabelName(data.getLabelName())
    }
    val palette = LocalDesktopPalette.current
    val hover = remember { MutableInteractionSource() }
    val hovering by hover.collectIsHoveredAsState()
    val caption: @Composable (Modifier) -> Unit = { action ->
        Row(
            Modifier.height(height.dp).then(action),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (floating) Spacer(Modifier.width(12.dp))
            Spacer(Modifier.size(dot).background(color, CircleShape))
            FocusText(label, size, palette.sub, line = height)
            if (floating) {
                FocusIcon(FocusSymbol.ChevronDown, if (hovering) palette.sub else Color.Transparent, 12.dp)
            }
        }
    }
    if (!floating && type != TimerType.FOCUS) {
        caption(Modifier)
        return
    }

    val repo = app.services.localData
    val coroutine = rememberCoroutineScope()
    val labels by remember(repo) { repo.selectLabelsByArchived(false) }.collectAsState(emptyList())
    val active = labels.filterNot(Label::isDefault)
    val options = listOf(
        LabelPickerOption(Label.DEFAULT_LABEL_NAME, focusLabelName(Label.DEFAULT_LABEL_NAME),
            MaterialTheme.getLabelColor(Label.DEFAULT_LABEL_COLOR_INDEX)),
    ) + active.map { item ->
        LabelPickerOption(item.name, item.name, MaterialTheme.getLabelColor(item.colorIndex))
    }
    val select: (String?) -> Unit = { name ->
        if (name != null) coroutine.launch {
            if (repo.selectLabelByName(name).first()?.isArchived == false) {
                app.services.settings.update { it.copy(labelName = name) }
            }
        }
    }
    val create = {
        focusWindows(app).changeMode(FocusWindowMode.Standard)
        app.navigator.requestTimerLabel()
    }
    val anchor: @Composable (() -> Unit) -> Unit = { open ->
        caption(
            Modifier.then(if (floating) Modifier.hoverable(hover) else Modifier)
                .clickable(role = Role.Button, onClickLabel = desktopText("切换标签"), onClick = open),
        )
    }
    if (floating) {
        DesktopLabelPicker(
            options, active.size, data.getLabelName(), pickerPlacement,
            onSelect = select, onCreate = create, clearHeightAbove = clearHeightAbove,
            nativeAnchor = nativeAnchor, nativeAlwaysOnTop = app.windowState.alwaysOnTop,
            onExpandedChange = { app.focusLabelPickerOpen = it },
            trigger = anchor,
        )
    } else {
        CompactLabelMenu(options, data.getLabelName(), select, create, { app.focusLabelPickerOpen = it }, anchor)
    }
}

@Composable
internal fun TimerDigits(
    clock: TimeProvider,
    data: DomainTimerData,
    timerStyle: TimerStyleData,
    fontSize: Float,
    availableWidth: Float,
    color: Color,
    modifier: Modifier,
    displaysContent: Boolean,
    lineHeight: Float = 1.13f,
    shadow: Shadow? = null,
) {
    val time by timerDisplayMillis(data, clock, displaysContent)
    val displayTime = if (timerStyle.minutesOnly) {
        (time / 60000).toString().padStart(2, '0')
    } else {
        formatMillisToTime(time)
    }
    val fonts = timerFontRobotoMap()
    val weight = timerStyle.fontWeight.takeIf { it in fonts } ?: 200
    val baseStyle = TextStyle(
        fontFamily = fonts.getValue(weight),
        fontWeight = FontWeight(weight),
        fontSize = fontSize.sp,
        color = color,
        shadow = shadow,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )
    // Measure the complete format to fit hours without changing the timer's center as it ticks.
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val maxWidth = with(density) { availableWidth.dp.toPx() }
    val measured = measurer.measure("0".repeat(displayTime.length), baseStyle, maxLines = 1).size.width.toFloat()
    val size = fontSize * (maxWidth / measured.coerceAtLeast(1f)).coerceIn(0.1f, 1f)
    val style = baseStyle.copy(fontSize = size.sp, lineHeight = (size * lineHeight).sp)
    val textModifier = Modifier.graphicsLayer { translationY = (size * 0.027f).dp.toPx() }
    Box(Modifier.height((size * lineHeight).dp).then(modifier), contentAlignment = Alignment.Center) {
        BasicText(
            displayTime,
            modifier = textModifier.wrapContentWidth(unbounded = true),
            style = style,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun timerDisplayMillis(data: DomainTimerData, clock: TimeProvider, displaysContent: Boolean): State<Long> {
    val tick = displaysContent && data.runtime.state.isRunning
    return produceState(displayMillis(data, clock), data, clock, tick) {
        do {
            value = displayMillis(data, clock)
            if (tick) delay(1000 - clock.elapsedRealtime() % 1000)
        } while (tick)
    }
}

private fun displayMillis(data: DomainTimerData, clock: TimeProvider): Long =
    if (data.runtime.state == TimerState.FINISHED) 0 else data.getBaseTime(clock).coerceAtLeast(0)

internal fun focusLabelName(name: String): String = if (name == Label.DEFAULT_LABEL_NAME) desktopText("无标签") else name

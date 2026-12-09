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

package com.apps.adrcotfas.goodtime.desktop.management

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.defaultScrollbarStyle
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apps.adrcotfas.goodtime.backup.BackupPromptResult
import com.apps.adrcotfas.goodtime.backup.BackupType
import com.apps.adrcotfas.goodtime.bl.DomainTimerData
import com.apps.adrcotfas.goodtime.data.settings.AppSettings
import com.apps.adrcotfas.goodtime.data.settings.SoundData
import kotlinx.serialization.json.Json
import com.apps.adrcotfas.goodtime.data.settings.DesktopLanguage
import com.apps.adrcotfas.goodtime.data.settings.DesktopShortcutAction
import com.apps.adrcotfas.goodtime.data.settings.DesktopTimerWindowSwitch
import com.apps.adrcotfas.goodtime.data.settings.DesktopWindowPreferences
import com.apps.adrcotfas.goodtime.data.settings.ProductivityReminderSettings
import com.apps.adrcotfas.goodtime.data.settings.ThemePreference
import com.apps.adrcotfas.goodtime.data.settings.TimerStyleData
import com.apps.adrcotfas.goodtime.data.settings.UiSettings
import com.apps.adrcotfas.goodtime.data.settings.UltraMiniStyle
import com.apps.adrcotfas.goodtime.data.settings.UltraMiniTone
import com.apps.adrcotfas.goodtime.data.settings.updateBackupSettings
import com.apps.adrcotfas.goodtime.desktop.desktopText
import com.apps.adrcotfas.goodtime.desktop.globalShortcutLocalConflict
import com.apps.adrcotfas.goodtime.desktop.supportsGlobalShortcuts
import com.apps.adrcotfas.goodtime.desktop.DesktopAppScope
import com.apps.adrcotfas.goodtime.desktop.ManagementTab
import com.apps.adrcotfas.goodtime.desktop.DesktopWindowScope
import com.apps.adrcotfas.goodtime.desktop.LocalDesktopPalette
import com.apps.adrcotfas.goodtime.desktop.LocalDesktopRailWidth
import com.apps.adrcotfas.goodtime.desktop.focusNavigationBackground
import com.apps.adrcotfas.goodtime.desktop.displayName
import com.apps.adrcotfas.goodtime.desktop.desktopDefaults
import com.apps.adrcotfas.goodtime.main.CurrentStatusSection
import com.apps.adrcotfas.goodtime.main.NavigationIcons
import com.apps.adrcotfas.goodtime.main.TimerTextView
import com.apps.adrcotfas.goodtime.ui.getLabelColor
import org.jetbrains.compose.resources.stringResource
import goodtime_productivity.shared.generated.resources.Res
import goodtime_productivity.shared.generated.resources.about_and_feedback_title
import goodtime_productivity.shared.generated.resources.backup_and_restore_title
import goodtime_productivity.shared.generated.resources.settings_user_interface
import goodtime_productivity.shared.generated.resources.settings_title
import goodtime_productivity.shared.generated.resources.settings_general_title
import goodtime_productivity.shared.generated.resources.settings_timer_durations_title
import goodtime_productivity.shared.generated.resources.settings_timer_durations_desc
import goodtime_productivity.shared.generated.resources.settings_auto_start_focus_title
import goodtime_productivity.shared.generated.resources.settings_auto_start_focus_desc
import goodtime_productivity.shared.generated.resources.settings_auto_start_break_title
import goodtime_productivity.shared.generated.resources.settings_auto_start_break_desc
import goodtime_productivity.shared.generated.resources.settings_custom_start_of_day_title
import goodtime_productivity.shared.generated.resources.settings_start_of_the_week
import goodtime_productivity.shared.generated.resources.settings_theme
import goodtime_productivity.shared.generated.resources.settings_true_black_mode_title
import goodtime_productivity.shared.generated.resources.settings_true_black_mode_desc
import goodtime_productivity.shared.generated.resources.settings_timer_style_title
import goodtime_productivity.shared.generated.resources.settings_hide_seconds
import goodtime_productivity.shared.generated.resources.settings_show_status_title
import goodtime_productivity.shared.generated.resources.settings_show_sessions_long_break_title
import goodtime_productivity.shared.generated.resources.settings_focus_complete_sound
import goodtime_productivity.shared.generated.resources.settings_break_complete_sound
import goodtime_productivity.shared.generated.resources.settings_sound_volume
import goodtime_productivity.shared.generated.resources.settings_screen_flash_title
import goodtime_productivity.shared.generated.resources.settings_insistent_notification_title
import goodtime_productivity.shared.generated.resources.settings_insistent_notification_desc
import goodtime_productivity.shared.generated.resources.settings_productivity_reminder_title
import goodtime_productivity.shared.generated.resources.settings_reminder_time
import goodtime_productivity.shared.generated.resources.settings_days_of_the_week
import goodtime_productivity.shared.generated.resources.settings_keep_the_screen_on
import goodtime_productivity.shared.generated.resources.backup_auto_backup
import goodtime_productivity.shared.generated.resources.backup_restore_backup
import goodtime_productivity.shared.generated.resources.backup_last_backup
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.io.path.name
import kotlin.math.roundToInt

private enum class SettingsCategory(val desktopIcon: String? = null) {
    General("clock"),
    Appearance,
    Notifications("notification"),
    Window("window"),
    Backup,
    About;

    @Composable
    fun displayName(navigation: Boolean = false): String = when (this) {
        Appearance -> stringResource(Res.string.settings_user_interface)
        Backup -> if (navigation) desktopText("备份和恢复") else stringResource(Res.string.backup_and_restore_title)
        About -> if (navigation) desktopText("关于和反馈") else stringResource(Res.string.about_and_feedback_title)
        General -> stringResource(Res.string.settings_general_title)
        Notifications -> desktopText("通知与提醒")
        Window -> desktopText("桌面与窗口")
    }

    val sharedIcon: ImageVector?
        get() = when (this) {
            Appearance -> NavigationIcons.appearance
            Backup -> NavigationIcons.backup
            About -> NavigationIcons.about
            else -> null
        }
}

@Composable
internal fun SettingsPage(scope: DesktopWindowScope, backup: DesktopBackup) {
    val services = scope.app.services
    val settings by services.settings.settings.collectAsState(desktopDefaults)
    val window by services.windowSettings.settings.collectAsState(DesktopWindowPreferences())
    val coroutine = rememberCoroutineScope()
    var category by remember(scope.app) { mutableStateOf(SettingsCategory.General) }
    var settingsError by remember { mutableStateOf("") }
    val update: ((AppSettings) -> AppSettings) -> Unit = { transform ->
        coroutine.launch {
            try {
                services.settings.update(transform)
                settingsError = ""
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                settingsError = desktopText("设置保存失败，请重试。")
            }
        }
    }
    val updateWindow: ((DesktopWindowPreferences) -> DesktopWindowPreferences) -> Unit = { transform ->
        coroutine.launch {
            try {
                services.windowSettings.update(transform)
                settingsError = ""
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                settingsError = desktopText("设置保存失败，请重试。")
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val available = maxWidth + LocalDesktopRailWidth.current
        val narrow = available <= 760.dp
        val compact = available <= 910.dp
        val horizontal = if (compact) 24.dp else 40.dp
        val start = horizontal - if (available <= 820.dp) 10.dp else 0.dp
        val top = if (compact) 23.dp else 32.dp
        val navWidth = if (narrow) 122.dp else if (compact) 155.dp else 182.dp
        val gutter = if (narrow) 13.dp else if (compact) 20.dp else 28.dp
        Column(Modifier.fillMaxSize().padding(start = start, end = horizontal)
            .padding(top = top, bottom = if (compact) 18.dp else 24.dp)) {
            DText(stringResource(Res.string.settings_title), 26, weight = FontWeight.SemiBold)
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(gutter)) {
                Row(Modifier.width(navWidth)) {
                    Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState())
                            .padding(end = if (narrow) 7.dp else 15.dp, bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        SettingsCategory.entries.forEach { item ->
                            SettingsNav(item.displayName(navigation = true), item.desktopIcon, category == item, narrow, item.sharedIcon) { category = item }
                        }
                    }
                    Spacer(Modifier.fillMaxHeight().width(1.dp).background(LocalDesktopPalette.current.divider))
                }
                val detailScroll = key(category) { rememberScrollState() }
                val palette = LocalDesktopPalette.current
                Box(Modifier.weight(1f, fill = false).widthIn(max = 760.dp).fillMaxHeight()) {
                    Column(Modifier.fillMaxSize().verticalScroll(detailScroll).padding(end = 20.dp, bottom = 14.dp)) {
                        DText(category.displayName(), 19, weight = FontWeight.SemiBold)
                        Spacer(Modifier.height(if (category == SettingsCategory.Appearance) 12.dp else 17.dp))
                        when (category) {
                            SettingsCategory.General -> GeneralSettings(scope.app, settings, update, window, updateWindow, narrow)
                            SettingsCategory.Appearance -> {
                                val timer by services.timer.timerData.collectAsState()
                                AppearanceSettings(settings, window, timer, update, updateWindow, narrow)
                            }
                            SettingsCategory.Notifications -> NotificationSettings(scope, settings, window, update, updateWindow, narrow)
                            SettingsCategory.Window -> WindowSettings(settings, window, update, updateWindow, narrow)
                            SettingsCategory.Backup -> BackupSettingsPanel(scope, backup, settings)
                            SettingsCategory.About -> AboutSettings()
                        }
                        if (settingsError.isNotEmpty()) {
                            DText(settingsError, 12, palette.error, Modifier.padding(top = 12.dp))
                        }
                    }
                    if (detailScroll.maxValue > 0) {
                        VerticalScrollbar(
                            adapter = rememberScrollbarAdapter(detailScroll),
                            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                            style = defaultScrollbarStyle().copy(thickness = 8.dp, unhoverColor = palette.border, hoverColor = palette.sub),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsNav(
    label: String,
    icon: String?,
    active: Boolean,
    narrow: Boolean,
    sharedIcon: ImageVector? = null,
    click: () -> Unit,
) {
    val palette = LocalDesktopPalette.current
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    Box(
        Modifier.fillMaxWidth().height(42.dp).clip(ControlShape)
            .background(palette.focusNavigationBackground(active, hovered))
            .hoverable(source)
            .clickable(source, null, role = Role.Tab, onClick = click),
    ) {
        if (active) Spacer(Modifier.align(Alignment.CenterStart).size(2.dp, 22.dp)
            .background(palette.primary, RoundedCornerShape(1.dp)))
        Row(
            Modifier.fillMaxSize().padding(horizontal = if (narrow) 5.dp else 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (narrow) 6.dp else 10.dp),
        ) {
            val tint = if (active) palette.primary else palette.sub
            if (sharedIcon != null) {
                Icon(sharedIcon, contentDescription = null, modifier = Modifier.size(17.dp), tint = tint)
            } else if (icon != null) {
                DIcon(icon, tint, 17.dp)
            }
            DText(label, if (narrow) 12 else 13, if (active) palette.ink else palette.sub,
                weight = if (active) FontWeight.SemiBold else FontWeight.Normal, lines = 1)
        }
    }
}

@Composable
private fun SettingGroup(title: String, first: Boolean = false, compact: Boolean = false) {
    if (!first) Spacer(Modifier.height(if (compact) 13.dp else 23.dp))
    DText(title, 12, LocalDesktopPalette.current.primary, weight = FontWeight.SemiBold)
    Spacer(Modifier.height(if (compact) 4.dp else 5.dp))
}

@Composable
private fun SettingRow(
    title: String,
    subtitle: String = "",
    compact: Boolean = false,
    narrow: Boolean = false,
    control: @Composable RowScope.() -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = if (compact) 36.dp else 47.dp)
            .padding(vertical = if (compact) 6.dp else 12.dp),
        horizontalArrangement = Arrangement.spacedBy(if (narrow) 8.dp else 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            DText(title, weight = FontWeight.Medium)
            if (subtitle.isNotEmpty()) DText(subtitle, if (narrow) 10 else 11, softText, lines = 2)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = control)
    }
    DDivider()
}

@Composable
private fun SettingSwitch(
    title: String, subtitle: String, checked: Boolean, narrow: Boolean,
    compact: Boolean = false, onChange: (Boolean) -> Unit,
) {
    SettingRow(title, subtitle, compact, narrow) {
        DSwitch(title, checked, onChange, settings = true)
    }
}

@Composable
private fun GeneralSettings(
    app: DesktopAppScope,
    settings: AppSettings,
    update: ((AppSettings) -> AppSettings) -> Unit,
    window: DesktopWindowPreferences,
    updateWindow: ((DesktopWindowPreferences) -> DesktopWindowPreferences) -> Unit,
    narrow: Boolean,
) {
    SettingRow(desktopText("语言"), narrow = narrow) {
        DChoice(
            desktopText("语言"),
            window.language,
            listOf(
                DesktopLanguage.System to desktopText("跟随系统"),
                DesktopLanguage.SimplifiedChinese to "简体中文",
                DesktopLanguage.English to "English",
            ),
            { language -> updateWindow { it.copy(language = language) } },
            Modifier.width(if (narrow) 118.dp else 155.dp),
        )
    }
    SettingGroup(desktopText("计时规则"))
    SettingRow(
        stringResource(Res.string.settings_timer_durations_title),
        stringResource(Res.string.settings_timer_durations_desc),
        narrow = narrow,
    ) {
        SettingsLink(desktopText("管理配置"), { app.navigator.openManagement(ManagementTab.Profiles) }, arrow = true)
    }
    SettingSwitch(stringResource(Res.string.settings_auto_start_focus_title), stringResource(Res.string.settings_auto_start_focus_desc), settings.autoStartFocus, narrow) { next ->
        update { it.copy(autoStartFocus = next) }
    }
    SettingSwitch(stringResource(Res.string.settings_auto_start_break_title), stringResource(Res.string.settings_auto_start_break_desc), settings.autoStartBreak, narrow) { next ->
        update { it.copy(autoStartBreak = next) }
    }
    SettingGroup(desktopText("统计周期"))
    SettingRow(stringResource(Res.string.settings_custom_start_of_day_title), desktopText("影响今日时间线及每日统计"), narrow = narrow) {
        SettingsTime(stringResource(Res.string.settings_custom_start_of_day_title), settings.workdayStart) { seconds -> update { it.copy(workdayStart = seconds) } }
    }
    SettingRow(stringResource(Res.string.settings_start_of_the_week), desktopText("影响周统计及热力图"), narrow = narrow) {
        DChoice(stringResource(Res.string.settings_start_of_the_week), settings.firstDayOfWeek,
            listOf(1, 7, 6).plus((2..5).filter { it == settings.firstDayOfWeek }).map { day ->
                day to desktopText(FullWeekdays[day - 1])
            },
            { day -> update { it.copy(firstDayOfWeek = day) } })
    }
    SettingGroup(desktopText("窗口内快捷键"))
    DesktopShortcutAction.entries.forEach { action ->
        SettingRow(action.displayName, narrow = narrow) {
            ShortcutSetting(app, action, window, updateWindow)
        }
    }
    if (supportsGlobalShortcuts) {
        SettingGroup(desktopText("全局快捷键"))
        SettingSwitch(desktopText("启用全局快捷键"), desktopText("Goodtime-L 在后台运行时也可操作"), window.globalShortcutsEnabled, narrow) { enabled ->
            updateWindow { it.copy(globalShortcutsEnabled = enabled) }
        }
        val status by app.globalShortcutStatus.collectAsState()
        DesktopShortcutAction.entries.forEach { action ->
            val conflict = if (window.globalShortcutsEnabled) {
                window.globalShortcutLocalConflict(action)?.let { desktopText("与窗口内「{0}」冲突。", it.displayName) }
                    ?: status.failures[action].orEmpty()
            } else ""
            SettingRow(action.displayName, conflict, narrow = narrow) {
                ShortcutSetting(app, action, window, updateWindow, global = true)
            }
        }
    }
}

@Composable
private fun AppearanceSettings(
    settings: AppSettings, window: DesktopWindowPreferences, timer: DomainTimerData,
    update: ((AppSettings) -> AppSettings) -> Unit, updateWindow: ((DesktopWindowPreferences) -> DesktopWindowPreferences) -> Unit,
    narrow: Boolean,
) {
    val ui = settings.uiSettings
    val style = settings.timerStyle
    val setUi: ((UiSettings) -> UiSettings) -> Unit = { transform -> update { it.copy(uiSettings = transform(it.uiSettings)) } }
    val setStyle: ((TimerStyleData) -> TimerStyleData) -> Unit = { transform -> update { it.copy(timerStyle = transform(it.timerStyle)) } }
    SettingGroup(stringResource(Res.string.settings_theme), first = true, compact = true)
    SettingRow(stringResource(Res.string.settings_theme), desktopText("应用界面及计时器的主题"), compact = true, narrow = narrow) {
        DChoice(stringResource(Res.string.settings_theme), ui.themePreference,
            listOf(ThemePreference.DARK to desktopText("深色"), ThemePreference.LIGHT to desktopText("浅色"), ThemePreference.SYSTEM to desktopText("跟随系统")),
            { theme -> setUi { it.copy(themePreference = theme) } })
    }
    SettingSwitch(stringResource(Res.string.settings_true_black_mode_title), stringResource(Res.string.settings_true_black_mode_desc), ui.trueBlackMode, narrow, compact = true) { next ->
        setUi { it.copy(trueBlackMode = next) }
    }
    SettingGroup(stringResource(Res.string.settings_timer_style_title), compact = true)
    var scalePreview by remember { mutableStateOf<Int?>(null) }
    TimerPreview(style, scalePreview ?: window.timerScalePercent, timer)
    SettingRow(desktopText("数字字重"), desktopText("沿用原版字体的三种字重"), compact = true, narrow = narrow) {
        DChoice(desktopText("数字字重"), style.fontWeight, listOf(100 to desktopText("极细 · 100"), 200 to desktopText("纤细 · 200"), 300 to desktopText("细 · 300")), { weight ->
            setStyle { it.copy(fontWeight = weight) }
        })
    }
    SettingRow(desktopText("数字大小"), desktopText("根据窗口自适应"), compact = true, narrow = narrow) {
        SettingSlider(desktopText("数字大小"), window.timerScalePercent, 75, 125, narrow, { scalePreview = it }) { scale ->
            updateWindow { it.copy(timerScalePercent = scale) }
        }
    }
    SettingSwitch(stringResource(Res.string.settings_hide_seconds), "", style.minutesOnly, narrow, compact = true) { next ->
        setStyle { it.copy(minutesOnly = next) }
    }
    SettingSwitch(stringResource(Res.string.settings_show_status_title), "", style.showStatus, narrow, compact = true) { next ->
        setStyle { it.copy(showStatus = next) }
    }
    SettingSwitch(stringResource(Res.string.settings_show_sessions_long_break_title), "", style.showStreak, narrow, compact = true) { next ->
        setStyle { it.copy(showStreak = next) }
    }
    SettingSwitch(desktopText("显示休息预算"), "", style.showBreakBudget, narrow, compact = true) { next ->
        setStyle { it.copy(showBreakBudget = next) }
    }
}

@Composable
private fun TimerPreview(style: TimerStyleData, scalePercent: Int, timer: DomainTimerData) {
    val palette = LocalDesktopPalette.current
    val color = MaterialTheme.getLabelColor(timer.label.label.colorIndex)
    val fontSize = (52f * scalePercent.coerceIn(75, 125) / 100f).sp
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier.fillMaxWidth().padding(top = 3.dp, bottom = 6.dp).height(148.dp)
            .clip(shape).background(palette.focusBackground)
            .border(1.dp, if (palette.background == Color.Black) palette.divider else palette.border, shape),
        contentAlignment = Alignment.Center,
    ) {
        TimerTextView(
            modifier = Modifier,
            millis = { 1_476_000L },
            color = color,
            timerStyle = style,
            isPaused = false,
            fontSize = fontSize,
        )
        CurrentStatusSection(
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 5.dp),
            color = color,
            isBreak = false,
            isActive = true,
            isPaused = false,
            isCountdown = timer.label.profile.isCountdown,
            streak = 1,
            sessionsBeforeLongBreak = timer.inUseSessionsBeforeLongBreak(),
            breakBudget = 5,
            showStatus = style.showStatus,
            showStreak = style.showStreak,
            showBreakBudget = style.showBreakBudget && timer.label.profile.isBreakEnabled,
        )
        Canvas(Modifier.align(Alignment.CenterEnd).padding(end = 14.dp).size(4.dp, 82.dp)) {
            val x = center.x
            drawLine(palette.ink.copy(alpha = .12f), Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
            drawLine(
                color, Offset(x, size.height * .20f), Offset(x, size.height * .53f),
                strokeWidth = 2f, cap = StrokeCap.Round,
            )
        }
    }
}

private val Weekdays = listOf("一", "二", "三", "四", "五", "六", "日")
private val FullWeekdays = listOf("星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日")

@Composable
private fun NotificationSettings(
    scope: DesktopWindowScope,
    settings: AppSettings, window: DesktopWindowPreferences,
    update: ((AppSettings) -> AppSettings) -> Unit, updateWindow: ((DesktopWindowPreferences) -> DesktopWindowPreferences) -> Unit,
    narrow: Boolean,
) {
    val reminder = settings.productivityReminderSettings
    val enabled = window.reminderEnabled ?: reminder.days.isNotEmpty()
    val days = window.reminderDays ?: reminder.days
    fun updateReminder(transform: (ProductivityReminderSettings) -> ProductivityReminderSettings) {
        update { it.copy(productivityReminderSettings = transform(it.productivityReminderSettings)) }
    }
    SettingGroup(desktopText("计时完成提醒"), first = true)
    val focusSound = stringResource(Res.string.settings_focus_complete_sound)
    val breakSound = stringResource(Res.string.settings_break_complete_sound)
    val volumeLabel = stringResource(Res.string.settings_sound_volume)
    NotificationSoundChoice(scope, focusSound, settings.workFinishedSound, settings.userSounds, settings.notificationSoundVolume) { sound, added ->
        update { settings ->
            settings.copy(
                workFinishedSound = if (sound == SoundData()) "" else Json.encodeToString(sound),
                userSounds = settings.userSounds + added,
            )
        }
    }
    NotificationSoundChoice(scope, breakSound, settings.breakFinishedSound, settings.userSounds, settings.notificationSoundVolume) { sound, added ->
        update { settings ->
            settings.copy(
                breakFinishedSound = if (sound == SoundData()) "" else Json.encodeToString(sound),
                userSounds = settings.userSounds + added,
            )
        }
    }
    SettingRow(volumeLabel, narrow = narrow) {
        SettingSlider(volumeLabel, settings.notificationSoundVolume, 0, 100, narrow) { volume ->
            update { it.copy(notificationSoundVolume = volume) }
        }
    }
    SettingSwitch(stringResource(Res.string.settings_screen_flash_title), desktopText("计时结束时进行视觉提示"), settings.flashScreen, narrow) { next ->
        update { it.copy(flashScreen = next) }
    }
    SettingSwitch(stringResource(Res.string.settings_insistent_notification_title), stringResource(Res.string.settings_insistent_notification_desc), settings.insistentNotification, narrow) { next ->
        update { it.copy(insistentNotification = next) }
    }
    SettingGroup(stringResource(Res.string.settings_productivity_reminder_title))
    SettingSwitch(desktopText("定时提醒"), desktopText("在指定时间提醒开始专注"), enabled, narrow) { next ->
        updateWindow { it.copy(reminderEnabled = next, reminderDays = days) }
        updateReminder { it.copy(days = if (next) days else emptyList()) }
    }
    SettingRow(stringResource(Res.string.settings_reminder_time), narrow = narrow) {
        SettingsTime(stringResource(Res.string.settings_reminder_time), reminder.secondOfDay) { seconds -> updateReminder { it.copy(secondOfDay = seconds) } }
    }
    SettingRow(stringResource(Res.string.settings_days_of_the_week), narrow = narrow) {
        Row(horizontalArrangement = Arrangement.spacedBy(if (narrow) 2.dp else 5.dp)) {
            val palette = LocalDesktopPalette.current
            Weekdays.forEachIndexed { index, day ->
                val label = desktopText(day)
                val day = index + 1
                val selected = day in days
                Box(
                    Modifier.size(if (narrow) 23.dp else 28.dp, 28.dp).clip(ControlShape)
                        .background(if (selected) palette.primary else palette.panel)
                        .border(1.dp, if (selected) palette.primary else palette.border, ControlShape)
                        .semantics { contentDescription = desktopText("星期{0}", label); this.selected = selected }
                        .clickable(role = Role.Checkbox) {
                            val next = if (selected) days - day else (days + day).sorted()
                            updateWindow { it.copy(reminderDays = next) }
                            if (enabled) updateReminder { it.copy(days = next) }
                        },
                    contentAlignment = Alignment.Center,
                ) { DText(label, 11, if (selected) palette.onPrimary else palette.sub) }
            }
        }
    }
}

@Composable
private fun WindowSettings(
    settings: AppSettings, window: DesktopWindowPreferences,
    update: ((AppSettings) -> AppSettings) -> Unit, updateWindow: ((DesktopWindowPreferences) -> DesktopWindowPreferences) -> Unit,
    narrow: Boolean,
) {
    SettingGroup(desktopText("窗口行为"), first = true)
    SettingSwitch(desktopText("关闭到系统托盘"), desktopText("关闭窗口后仍保留计时任务"), window.closeToTray, narrow) { next ->
        updateWindow { it.copy(closeToTray = next) }
    }
    SettingSwitch(desktopText("迷你窗口默认置顶"), desktopText("切换迷你窗口后保持在其他窗口上方"), window.miniAlwaysOnTop, narrow) { next ->
        updateWindow { it.copy(miniAlwaysOnTop = next) }
    }
    val timerWindowSwitch = desktopText("计时窗口自动切换")
    SettingRow(timerWindowSwitch, desktopText("开始计时时缩小窗口，计时结束后恢复默认窗口"), narrow = narrow) {
        DChoice(
            timerWindowSwitch,
            window.timerWindowSwitch,
            listOf(
                DesktopTimerWindowSwitch.Off to desktopText("关闭自动切换"),
                DesktopTimerWindowSwitch.Mini to "Mini",
                DesktopTimerWindowSwitch.UltraMini to desktopText("超 Mini"),
            ),
            { next -> updateWindow { it.copy(timerWindowSwitch = next) } },
        )
    }
    SettingSwitch(desktopText("记住窗口位置及尺寸"), desktopText("再次打开时恢复上次窗口状态"), window.rememberWindow, narrow) { next ->
        updateWindow { it.copy(rememberWindow = next) }
    }
    SettingSwitch(stringResource(Res.string.settings_keep_the_screen_on), desktopText("防止设备在专注过程中自动休眠"), settings.uiSettings.keepScreenOn, narrow) { next ->
        update { it.copy(uiSettings = it.uiSettings.copy(keepScreenOn = next)) }
    }
    SettingGroup(desktopText("超 Mini"))
    SettingRow(desktopText("超 Mini 外观"), desktopText("无边框哑光为默认；透明模式只显示数字"), narrow = narrow) {
        DChoice(desktopText("超 Mini 外观"), window.ultraMiniStyle, listOf(UltraMiniStyle.Matte to desktopText("无边框哑光"), UltraMiniStyle.Transparent to desktopText("纯数字")),
            { style -> updateWindow { it.copy(ultraMiniStyle = style) } })
    }
    SettingRow(desktopText("透明模式数字颜色"), desktopText("无标签时可按桌面背景选择，有标签时跟随标签色"), narrow = narrow) {
        DChoice(desktopText("透明模式数字颜色"), window.ultraMiniTone, listOf(
            UltraMiniTone.LightDigits to desktopText("浅色数字（深背景）"), UltraMiniTone.DarkDigits to desktopText("深色数字（浅背景）"),
        ), { tone -> updateWindow { it.copy(ultraMiniTone = tone) } }, Modifier.width(if (narrow) 120.dp else 155.dp))
    }

}

@Composable
private fun BackupSettingsPanel(scope: DesktopWindowScope, service: DesktopBackup, settings: AppSettings) {
    val repository = scope.app.services.settings
    val config = settings.backupSettings
    val folder = service.folder(config)
    val automaticError by service.automaticError.collectAsState()
    val coroutine = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var confirmation by remember { mutableStateOf<DConfirmation?>(null) }
    fun act(block: suspend () -> String?) {
        if (busy) return
        busy = true
        status = ""
        failed = false
        coroutine.launch {
            try {
                status = block().orEmpty()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failed = true
                status = desktopText("操作失败，请检查文件和访问权限。")
            } finally {
                busy = false
            }
        }
    }
    fun export(type: BackupType) = act {
        val destination = DesktopBackupDialogs.save(scope.nativeWindow, service.suggestedName(type), type)
            ?: return@act null
        val result = service.export(type, destination)
        failed = result != BackupPromptResult.SUCCESS
        if (failed) desktopText("导出失败，请检查目标位置及写入权限。") else desktopText("已导出 {0}", destination.name)
    }

    SettingGroup(desktopText("本地备份"), first = true)
    SettingSwitch(stringResource(Res.string.backup_auto_backup), desktopText("定期在本机保存备份"), config.autoBackupEnabled, narrow = false) { next ->
        act { repository.updateBackupSettings { it.copy(autoBackupEnabled = next) }; null }
    }
    SettingRow(desktopText("备份位置"), folder.toString()) {
        DButton(desktopText("选择位置"), {
            act {
                val next = DesktopBackupDialogs.folder(scope.nativeWindow, folder) ?: return@act null
                repository.updateBackupSettings {
                    if (it.path == next.toString()) it else it.copy(path = next.toString(), localLastBackupTimestamp = 0)
                }
                null
            }
        }, enabled = !busy, size = 12)
    }
    SettingRow(stringResource(Res.string.backup_last_backup)) {
        DText(
            if (config.localLastBackupTimestamp == 0L) desktopText("暂无备份")
            else Instant.ofEpochMilli(config.localLastBackupTimestamp).atZone(ZoneId.systemDefault()).format(BackupTime),
            12, softText,
        )
    }
    SettingRow(desktopText("导出备份"), desktopText("用于恢复专注记录、标签和计时方案")) {
        DButton(desktopText("导出"), { export(BackupType.DB) }, enabled = !busy, size = 12)
    }
    val restoreTitle = stringResource(Res.string.backup_restore_backup)
    SettingRow(restoreTitle, desktopText("选择备份文件，恢复前需确认")) {
        DButton(desktopText("选择文件"), {
            act {
                val source = DesktopBackupDialogs.open(scope.nativeWindow, folder) ?: return@act null
                confirmation = DConfirmation(restoreTitle, desktopText("从「{0}」恢复备份？当前专注记录、标签和计时方案将被替换。", source.name), desktopText("恢复")) {
                    act {
                        val result = service.restore(source)
                        failed = result != BackupPromptResult.SUCCESS
                        if (failed) desktopText("恢复失败。请选择可读取且与当前版本兼容的 Goodtime 数据库备份。") else desktopText("已恢复 {0}", source.name)
                    }
                }
                null
            }
        }, enabled = !busy, size = 12)
    }
    SettingGroup(desktopText("数据导出"))
    SettingRow(desktopText("导出专注记录"), desktopText("适合电子表格或其他数据分析工具")) {
        DButton("CSV", { export(BackupType.CSV) }, enabled = !busy, size = 12)
        DButton("JSON", { export(BackupType.JSON) }, enabled = !busy, size = 12)
    }
    if (busy || status.isNotEmpty() || automaticError != null) {
        DText(if (busy) desktopText("正在处理…") else status.ifEmpty { automaticError.orEmpty() }, 12,
            if (failed || status.isEmpty() && automaticError != null) LocalDesktopPalette.current.error else softText,
            Modifier.padding(top = 12.dp))
    }
    confirmation?.let { DConfirm(it) { confirmation = null } }
}

@Composable
private fun AboutSettings() {
    val browser = LocalUriHandler.current
    val version = System.getProperty("goodtime.version").orEmpty()
    Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Image(
            painter = androidx.compose.ui.res.painterResource("goodtime-launcher.png"),
            contentDescription = "Goodtime-L",
            modifier = Modifier.size(52.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            DText("Goodtime-L", 19, weight = FontWeight.Medium)
            DText(if (version.isBlank()) desktopText("桌面端") else desktopText("桌面端 · {0}", version), color = softText)
        }
    }
    DDivider()
    SettingGroup(desktopText("项目"))
    SettingRow(desktopText("源代码"), desktopText("基于 Goodtime 的开源定制项目")) {
        SettingsLink("GitHub ↗", { browser.openUri("https://github.com/leos-desk/goodtime-L") })
    }
    SettingRow(desktopText("上游项目"), "Goodtime Productivity") {
        SettingsLink("GitHub ↗", { browser.openUri("https://github.com/adrcotfas/goodtime") })
    }
    SettingRow(desktopText("开源许可证"), desktopText("保留原作者版权和第三方许可")) {
        SettingsLink("GPL-3.0 ↗", { browser.openUri("https://github.com/leos-desk/goodtime-L/blob/develop/COPYING.md") })
    }
}

@Composable
private fun SettingsLink(label: String, onClick: () -> Unit, arrow: Boolean = false) {
    val palette = LocalDesktopPalette.current
    Row(
        Modifier.clickable(role = Role.Button, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        DText(label, 12, palette.primary)
        if (arrow) DIcon("right", palette.primary, 14.dp)
    }
}

private val ClockFormat = DateTimeFormatter.ofPattern("HH:mm")
private val BackupTime = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

@Composable
private fun SettingsTime(label: String, seconds: Int, change: (Int) -> Unit) {
    val time = LocalTime.ofSecondOfDay(seconds.toLong().coerceIn(0, 86_399)).format(ClockFormat)
    var editor by remember { mutableStateOf(time) }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(time, focused) { if (!focused) editor = time }
    DInput(label, editor, { candidate ->
        editor = candidate.filter { it.isDigit() || it == ':' }.take(5)
        val input = if (editor.length == 4 && ':' !in editor) editor.take(2) + ":" + editor.takeLast(2) else editor
        if (input.length == 5) {
            val hour = input.take(2).toIntOrNull()
            val minute = input.takeLast(2).toIntOrNull()
            if (hour != null && hour in 0..23 && input[2] == ':' && minute != null && minute in 0..59) {
                change(hour * 3600 + minute * 60)
            }
        }
    }, Modifier.width(104.dp).onFocusChanged { focused = it.isFocused }, align = TextAlign.Center)
}

@Composable
private fun SettingSlider(
    label: String,
    value: Int,
    minimum: Int,
    maximum: Int,
    narrow: Boolean,
    preview: (Int?) -> Unit = {},
    change: (Int) -> Unit,
) {
    val palette = LocalDesktopPalette.current
    val currentChanged by rememberUpdatedState(change)
    val currentPreview by rememberUpdatedState(preview)
    var dragValue by remember { mutableStateOf<Int?>(null) }
    val displayed = (dragValue ?: value).coerceIn(minimum, maximum)
    val update: (Float) -> Unit = { fraction ->
        dragValue = (minimum + ((maximum - minimum) * fraction.coerceIn(0f, 1f) / 5f).roundToInt() * 5).coerceIn(minimum, maximum)
    }
    LaunchedEffect(dragValue) { currentPreview(dragValue) }
    val width = if (narrow) 78.dp else 120.dp
    Canvas(
        Modifier.size(width, 24.dp)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(displayed.toFloat(), minimum.toFloat()..maximum.toFloat(), (maximum - minimum) / 5 - 1)
                setProgress { next -> currentChanged((next / 5).roundToInt().times(5).coerceIn(minimum, maximum)); true }
            }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionLeft, Key.DirectionDown -> currentChanged((value - 5).coerceAtLeast(minimum))
                    Key.DirectionRight, Key.DirectionUp -> currentChanged((value + 5).coerceAtMost(maximum))
                    else -> return@onKeyEvent false
                }
                true
            }
            .focusable()
            .pointerInput(minimum, maximum) {
                detectTapGestures { point ->
                    update(point.x / size.width)
                    dragValue?.let(currentChanged)
                    dragValue = null
                }
            }
            .pointerInput(minimum, maximum) {
                detectDragGestures(
                    onDragStart = { point -> update(point.x / size.width) },
                    onDragEnd = { dragValue?.let(currentChanged); dragValue = null },
                    onDragCancel = { dragValue = null },
                ) { event, _ -> event.consume(); update(event.position.x / size.width) }
            },
    ) {
        val start = 5.dp.toPx()
        val end = size.width - start
        val x = start + (end - start) * (displayed - minimum) / (maximum - minimum)
        drawLine(palette.border, Offset(start, center.y), Offset(end, center.y), 4.dp.toPx(), cap = StrokeCap.Round)
        drawLine(palette.primary, Offset(start, center.y), Offset(x, center.y), 4.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(palette.primary, 6.dp.toPx(), Offset(x, center.y))
    }
    DText("$displayed%", 13, softText, Modifier.width(37.dp), lines = 1, align = TextAlign.End)
}

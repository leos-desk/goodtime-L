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

import goodtime_productivity.shared.generated.resources.Res
import goodtime_productivity.shared.generated.resources.labels_title
import goodtime_productivity.shared.generated.resources.labels_add_label
import goodtime_productivity.shared.generated.resources.settings_create_profile
import goodtime_productivity.shared.generated.resources.settings_timer_durations_title
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.defaultScrollbarStyle
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.apps.adrcotfas.goodtime.data.local.DatabaseHolder
import com.apps.adrcotfas.goodtime.data.local.saveDesktopProfile
import com.apps.adrcotfas.goodtime.data.model.Label
import com.apps.adrcotfas.goodtime.data.model.Session
import com.apps.adrcotfas.goodtime.data.model.TimerProfile
import com.apps.adrcotfas.goodtime.data.model.isDefault
import com.apps.adrcotfas.goodtime.desktop.desktopText
import com.apps.adrcotfas.goodtime.desktop.DesktopPage
import com.apps.adrcotfas.goodtime.desktop.DesktopWindowScope
import com.apps.adrcotfas.goodtime.desktop.LocalDesktopPalette
import com.apps.adrcotfas.goodtime.desktop.LocalDesktopRailWidth
import com.apps.adrcotfas.goodtime.desktop.ManagementTab
import com.apps.adrcotfas.goodtime.ui.darkPalette
import com.apps.adrcotfas.goodtime.ui.lightPalette
import com.apps.adrcotfas.goodtime.ui.palette
import com.apps.adrcotfas.goodtime.ui.toColorInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch

@Composable
internal fun ManagementFeature(page: DesktopPage, scope: DesktopWindowScope) {
    val backup = remember(scope.app) { scope.app.services.koin.get<DesktopBackup>() }
    when (page) {
        DesktopPage.Management -> ManagementPage(scope)
        DesktopPage.Settings -> SettingsPage(scope, backup)
        else -> Unit
    }
}

@Composable
private fun ManagementPage(scope: DesktopWindowScope) {
    val nav = scope.app.navigator
    val services = scope.app.services
    val repo = services.localData
    val holder = remember(services) { services.koin.get<DatabaseHolder>() }
    val labels by remember(repo) { repo.selectAllLabels() }.collectAsState(emptyList())
    val profiles by remember(repo) { flow { emitAll(repo.selectAllTimerProfiles()) } }.collectAsState(emptyList())
    val sessions by remember(repo) { repo.selectAllSessions() }.collectAsState(emptyList())
    val stats = remember(sessions) { sessions.filter(Session::isWork).groupingBy(Session::label).fold(FocusTotals()) { total, session -> total.add(session) } }
    val defaultLabel = labels.firstOrNull(Label::isDefault) ?: Label.defaultLabel()
    val defaultProfile = defaultLabel.timerProfile
    val namedDefault = defaultProfile.name ?: TimerProfile.DEFAULT_PROFILE_NAME.takeIf {
        defaultProfile == TimerProfile.default()
    }
    val labelTab = nav.managementTab == ManagementTab.Labels
    var archived by remember { mutableStateOf(false) }
    var labelKey by remember { mutableStateOf<String?>(null) }
    var profileKey by remember { mutableStateOf<String?>(null) }
    var new by remember(nav.managementTab) { mutableStateOf(false) }
    var creatingForTimer by remember { mutableStateOf(false) }
    LaunchedEffect(nav) {
        if (nav.takeTimerLabelRequest()) {
            creatingForTimer = true
            new = true
        }
    }
    var reset by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var confirmation by remember { mutableStateOf<DConfirmation?>(null) }
    val coroutine = rememberCoroutineScope()
    val visibleLabels = labels.filter { it.isArchived == archived && !it.isDefault() }
    val visibleProfiles = remember(profiles, namedDefault, defaultProfile) {
        if (namedDefault == null) listOf(defaultProfile) + profiles else profiles
    }
    val selectedLabel = visibleLabels.firstOrNull { it.name == labelKey } ?: visibleLabels.firstOrNull()
    val selectedProfile = visibleProfiles.firstOrNull { profileId(it) == profileKey }
        ?: visibleProfiles.firstOrNull { it.name == namedDefault } ?: visibleProfiles.firstOrNull()
    val selectedIndex = visibleLabels.indexOf(selectedLabel)
    val palette = LocalDesktopPalette.current
    val scroll = rememberScrollState()
    fun resetForm() { error = ""; reset++ }
    fun mutate(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = ""
        coroutine.launch {
            try {
                action()
                resetForm()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message ?: desktopText("保存失败，请重试。")
            } finally {
                busy = false
            }
        }
    }
    fun move(offset: Int) = mutate {
        val reordered = visibleLabels.toMutableList()
        val label = reordered.removeAt(selectedIndex)
        reordered.add(selectedIndex + offset, label)
        repo.bulkUpdateLabelOrderIndex(reordered.mapIndexed { i, item -> item.name to (i + 1L) })
        labelKey = label.name
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // CSS breakpoints use the outer reference canvas, which leaves 20 px per side until 820 px.
        val availableWindow = maxWidth + LocalDesktopRailWidth.current
        val narrow = availableWindow <= 740.dp
        val compact = availableWindow <= 960.dp
        val horizontal = if (narrow) 16.dp else if (compact) 26.dp else 40.dp
        val start = horizontal - if (availableWindow <= 820.dp) 10.dp else 0.dp
        val top = if (narrow) 20.dp else if (compact) 25.dp else 32.dp
        val gap = if (compact) 22.dp else 32.dp
        val gridWidth = maxWidth - start - horizontal
        val columnWidth = gridWidth - gap
        val minimumList = if (compact) 205.dp else 245.dp
        val minimumForm = if (compact) 270.dp else 345.dp
        val leftWidth = (columnWidth * if (compact) .4f else .395f)
            .coerceIn(minimumList, (columnWidth - minimumForm).coerceAtLeast(minimumList))
        val inputWidth = (if (narrow) gridWidth else columnWidth - leftWidth).times(.6f).coerceIn(100.dp, 252.dp)
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(start = start, end = horizontal, top = top, bottom = 24.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                DText(if (labelTab) stringResource(Res.string.labels_title) else stringResource(Res.string.settings_timer_durations_title), 26, weight = FontWeight.SemiBold)
                DButton(if (labelTab) "＋ " + stringResource(Res.string.labels_add_label) else "＋ " + stringResource(Res.string.settings_create_profile), {
                    creatingForTimer = false
                    new = true
                    if (labelTab) archived = false
                    resetForm()
                }, style = ButtonStyle.Primary, enabled = !busy)
            }
            Spacer(Modifier.height(12.dp))
            Box {
                DDivider(Modifier.align(Alignment.BottomCenter))
                Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    ManagementTab.entries.forEach { tab ->
                        val current = tab == nav.managementTab
                        Box(
                            Modifier.height(44.dp).clickable(enabled = !busy, role = Role.Tab) {
                                creatingForTimer = false
                                nav.openManagement(tab)
                                resetForm()
                            },
                            contentAlignment = Alignment.Center,
                        ) {
                            DText(if (tab == ManagementTab.Labels) stringResource(Res.string.labels_title) else stringResource(Res.string.settings_timer_durations_title), color = if (current) palette.primary else palette.sub,
                                weight = if (current) FontWeight.SemiBold else FontWeight.Medium)
                            if (current) Spacer(Modifier.align(Alignment.BottomCenter).matchParentSize().padding(top = 42.dp)
                                .background(palette.primary, RoundedCornerShape(1.dp)))
                        }
                    }
                }
            }
            Spacer(Modifier.height(26.dp))
            val listContent: @Composable () -> Unit = {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    DText(if (labelTab) desktopText("全部标签") else desktopText("全部方案"), 14, weight = FontWeight.SemiBold)
                    DText(if (labelTab) desktopText("{0} 个标签", visibleLabels.size) else desktopText("{0} 个方案", visibleProfiles.size), 11, softText)
                }
                Spacer(Modifier.height(14.dp))
                if (labelTab) {
                    DSegments(listOf(desktopText("使用中"), desktopText("已归档")), if (archived) 1 else 0, { index ->
                        if (!busy) {
                            archived = index == 1
                            new = false
                            labelKey = null
                            resetForm()
                        }
                    }, compact = true)
                    Spacer(Modifier.height(14.dp))
                    if (visibleLabels.isEmpty()) DEmpty(desktopText("暂无标签"))
                    visibleLabels.forEach { label ->
                        val color = (if (palette.background == Color.Black) darkPalette else lightPalette)
                            .getOrElse(label.colorIndex) { darkPalette.last() }
                        ManageRow(
                            label.name,
                            when {
                                label.useDefaultTimeProfile -> desktopText("跟随默认方案")
                                label.timerProfile.name != null -> label.timerProfile.name.orEmpty()
                                else -> profileSummary(label.timerProfile)
                            },
                            !new && label == selectedLabel,
                            totals = stats[label.name]?.formatted() ?: "0m",
                            swatch = Color(color.toColorInt()),
                        ) { if (!busy) { new = false; labelKey = label.name; resetForm() } }
                    }
                    if (!archived) {
                        Spacer(Modifier.height(15.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) {
                            DButton(desktopText("↑ 上移"), { move(-1) }, style = ButtonStyle.QuietOutline, enabled = !busy && !new && selectedIndex > 0, color = palette.sub, size = 11, height = 29.dp)
                            DButton(desktopText("↓ 下移"), { move(1) }, style = ButtonStyle.QuietOutline, enabled = !busy && !new && selectedIndex in 0 until visibleLabels.lastIndex, color = palette.sub, size = 11, height = 29.dp)
                        }
                    }
                } else {
                    if (visibleProfiles.isEmpty()) DEmpty(desktopText("暂无方案"))
                    visibleProfiles.forEach { profile ->
                        ManageRow(profile.name ?: desktopText(INLINE_DEFAULT_NAME), profileSummary(profile), !new && profile == selectedProfile,
                            badge = profile.name == namedDefault) {
                            if (!busy) { new = false; profileKey = profileId(profile); resetForm() }
                        }
                    }
                }
            }
            val detailContent: @Composable () -> Unit = {
                if (labelTab && (new || selectedLabel != null)) {
                    val original = selectedLabel.takeUnless { new }
                    key(original, new, reset) {
                        LabelForm(original, profiles, defaultProfile, namedDefault, stats[original?.name] ?: FocusTotals(),
                            compact, narrow, inputWidth, busy, error, {
                                new = false
                                resetForm()
                                if (creatingForTimer) nav.navigate(DesktopPage.Focus)
                            },
                            save = { revised ->
                                when {
                                    revised.name.isBlank() || revised.name in ReservedLabelNames || labels.any { it.name == revised.name && it.name != original?.name } ->
                                        error = desktopText("请输入不重复且有效的标签名称。")
                                    else -> mutate {
                                        if (original == null) {
                                            val existing = labels.filterNot(Label::isDefault)
                                            repo.insertLabelAndBulkRearrange(
                                                revised.copy(orderIndex = existing.size + 1L),
                                                existing.mapIndexed { index, label -> label.name to (index + 1L) },
                                            )
                                        } else {
                                            repo.updateLabel(original.name, revised)
                                            if (original.name != revised.name) {
                                                services.settings.update {
                                                    if (it.labelName == original.name) it.copy(labelName = revised.name) else it
                                                }
                                            }
                                        }
                                        new = false
                                        labelKey = revised.name
                                        if (original == null && creatingForTimer) {
                                            services.settings.update { it.copy(labelName = revised.name) }
                                            creatingForTimer = false
                                            nav.navigate(DesktopPage.Focus)
                                        }
                                    }
                                }
                            },
                            archive = {
                                if (original != null) mutate {
                                    repo.updateLabelIsArchived(original.name, !original.isArchived)
                                    if (!original.isArchived) services.settings.update {
                                        if (it.labelName == original.name) it.copy(labelName = Label.DEFAULT_LABEL_NAME) else it
                                    }
                                    labelKey = null
                                }
                            },
                            delete = {
                                if (original != null) confirmation = DConfirmation(desktopText("删除标签"), desktopText("删除标签「{0}」？已有记录将保留并归入无标签。", original.name), desktopText("删除")) {
                                    mutate {
                                        repo.deleteLabel(original.name)
                                        services.settings.update {
                                            if (it.labelName == original.name) it.copy(labelName = Label.DEFAULT_LABEL_NAME) else it
                                        }
                                        labelKey = null
                                    }
                                }
                            },
                        )
                    }
                } else if (!labelTab && (new || selectedProfile != null)) {
                    val original = selectedProfile.takeUnless { new }
                    val isDefault = original != null && original.name == namedDefault
                    key(original, new, reset) {
                        ProfileForm(original, isDefault, inputWidth, busy, error, { new = false; resetForm() },
                            save = { revised ->
                                when {
                                    revised.name.isNullOrBlank() || profiles.any { it.name == revised.name && it.name != original?.name } ->
                                        error = desktopText("请输入不重复的方案名称。")
                                    else -> mutate {
                                        holder.saveDesktopProfile(original?.name, revised, makeDefault = isDefault)
                                        new = false
                                        profileKey = profileId(revised)
                                    }
                                }
                            },
                            invalid = { error = desktopText("请输入范围内的有效时长、轮次或比例。") },
                            makeDefault = {
                                if (original != null) mutate { repo.insertTimerProfileAndSetDefault(original) }
                            },
                            delete = {
                                if (original?.name != null) confirmation = DConfirmation(desktopText("删除方案"), desktopText("删除方案「{0}」？关联标签将改为跟随默认方案。", original.name), desktopText("删除")) {
                                    mutate {
                                        // Persist the implicit preset before switches to “follow default” are made.
                                        if (defaultProfile.name == null && namedDefault != null) {
                                            profiles.firstOrNull { it.name == namedDefault }?.let { repo.insertTimerProfileAndSetDefault(it) }
                                        }
                                        repo.deleteTimerProfile(requireNotNull(original.name))
                                        profileKey = null
                                    }
                                }
                            },
                        )
                    }
                } else {
                    DEmpty(desktopText("选择一项查看详情"))
                }
            }
            if (narrow) {
                Column(Modifier.fillMaxWidth()) {
                    listContent()
                    Spacer(Modifier.height(gap))
                    DDivider()
                    Spacer(Modifier.height(16.dp))
                    detailContent()
                }
            } else {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    Row(Modifier.width(leftWidth)) {
                        Column(Modifier.weight(1f).padding(end = if (compact) 17.dp else 25.dp)) { listContent() }
                        Spacer(Modifier.fillMaxHeight().width(1.dp).background(palette.divider))
                    }
                    Column(Modifier.weight(1f)) { detailContent() }
                }
            }
        }
        if (scroll.maxValue > 0) {
            VerticalScrollbar(
                adapter = rememberScrollbarAdapter(scroll),
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                style = defaultScrollbarStyle().copy(thickness = 8.dp, unhoverColor = palette.border, hoverColor = palette.sub),
            )
        }
    }
    confirmation?.let { DConfirm(it) { confirmation = null } }
}

private const val INLINE_DEFAULT_NAME = "自定义默认方案"
private val ReservedLabelNames = setOf(Label.DEFAULT_LABEL_NAME, Label.OTHERS_LABEL_NAME, "无标签", "休息", "all")
private fun profileId(profile: TimerProfile): String = profile.name ?: ""

private data class FocusTotals(val minutes: Long = 0, val count: Int = 0) {
    fun add(session: Session) = FocusTotals(minutes + session.duration, count + 1)
    fun formatted(): String {
        return if (minutes >= 60) "${minutes / 60}h ${minutes % 60}m" else "${minutes}m"
    }
}

private fun profileSummary(profile: TimerProfile): String = when {
    profile.isCountdown -> desktopText("{0} 分钟专注", profile.workDuration) + if (profile.isBreakEnabled) desktopText(" · {0} 分钟休息", profile.breakDuration) else ""
    profile.isBreakEnabled -> desktopText("正计时 · 休息预算 {0}:1", profile.workBreakRatio)
    else -> desktopText("正计时")
}

@Composable
private fun DEmpty(value: String) {
    DText(value, color = softText, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 38.dp), align = TextAlign.Center)
}

@Composable
private fun ManageRow(
    label: String,
    summary: String,
    selected: Boolean,
    totals: String? = null,
    swatch: Color? = null,
    badge: Boolean = false,
    onClick: () -> Unit,
) {
    val palette = LocalDesktopPalette.current
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    Box(
        Modifier.fillMaxWidth().height(68.dp).clip(ControlShape)
            .background(if (hover || selected) palette.raisedPanel else Color.Transparent)
            .hoverable(source).clickable(source, null, role = Role.Button, onClick = onClick),
    ) {
        if (selected) {
            Spacer(Modifier.matchParentSize().border(1.dp, palette.border, ControlShape))
            Spacer(Modifier.align(Alignment.CenterStart).size(2.dp, 43.dp).background(palette.primary, RoundedCornerShape(1.dp)))
        } else {
            DDivider(Modifier.align(Alignment.BottomCenter))
        }
        Row(
            Modifier.fillMaxSize().padding(horizontal = 13.dp),
            horizontalArrangement = Arrangement.spacedBy(11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (swatch == null) DIcon("clock", if (selected) palette.primary else softText, 19.dp)
            else Spacer(Modifier.size(10.dp).background(swatch, CircleShape))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                DText(label, 14, weight = FontWeight.SemiBold, lines = 1)
                DText(summary, 11, softText, lines = 1)
            }
            if (totals != null) DText(totals, 11, palette.sub, lines = 1)
            if (badge) {
                DText(desktopText("默认"), 11, palette.primary, Modifier.background(palette.control, RoundedCornerShape(4.dp)).padding(horizontal = 7.dp, vertical = 4.dp))
            }
        }
    }
}

@Composable
private fun DetailTitle(title: String, state: String, compact: Boolean = false) {
    Row(Modifier.fillMaxWidth().heightIn(min = 29.dp).padding(bottom = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        DText(title, 14, weight = FontWeight.SemiBold)
        DText(state, 11, softText)
    }
    DDivider()
    if (!compact) Spacer(Modifier.height(5.dp))
}

@Composable
private fun DetailField(title: String, compact: Boolean = false, control: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = if (compact) 42.dp else 49.dp).padding(vertical = if (compact) 7.dp else 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DText(title, modifier = Modifier.weight(1f))
        control()
    }
    DDivider()
}

@Composable
private fun LabelForm(
    original: Label?,
    profiles: List<TimerProfile>,
    default: TimerProfile,
    namedDefault: String?,
    totals: FocusTotals,
    compact: Boolean,
    narrow: Boolean,
    inputWidth: Dp,
    busy: Boolean,
    error: String,
    cancel: () -> Unit,
    save: (Label) -> Unit,
    archive: () -> Unit,
    delete: () -> Unit,
) {
    val paletteColors = palette
    val desktopPalette = LocalDesktopPalette.current
    var name by remember { mutableStateOf(original?.name.orEmpty()) }
    var colorIndex by remember { mutableIntStateOf(original?.colorIndex ?: 10) }
    var binding by remember { mutableStateOf(
        when {
            original == null || original.useDefaultTimeProfile -> Binding.Default
            original.timerProfile.name == null -> Binding.Legacy
            else -> Binding.Named(original.timerProfile.name.orEmpty())
        },
    ) }
    val choices = buildList {
        add(Binding.Default to desktopText("跟随默认方案 · {0}", namedDefault ?: desktopText(INLINE_DEFAULT_NAME)))
        if (original != null && !original.useDefaultTimeProfile && original.timerProfile.name == null) add(Binding.Legacy to desktopText("标签自定义方案"))
        profiles.forEach { p -> p.name?.let { add(Binding.Named(it) to it) } }
    }
    val profile = when (val choice = binding) {
        Binding.Default -> default
        Binding.Legacy -> original?.timerProfile ?: default
        is Binding.Named -> profiles.firstOrNull { it.name == choice.name } ?: default
    }
    DetailTitle(if (original == null) stringResource(Res.string.labels_add_label) else desktopText("标签详情"), if (original == null) "" else if (original.isArchived) desktopText("已归档") else desktopText("使用中"))
    DetailField(desktopText("标签名称")) {
        DInput(desktopText("标签名称"), name, { name = it.take(Label.LABEL_NAME_MAX_LENGTH) },
            Modifier.width(inputWidth), desktopText("输入标签名称"))
    }
    Column(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 18.dp)) {
        DText(desktopText("标签颜色"))
        Spacer(Modifier.height(14.dp))
        Column(
            Modifier.align(if (narrow) Alignment.Start else Alignment.End)
                .widthIn(max = if (narrow) 340.dp else 410.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp),
        ) {
            paletteColors.indices.chunked(if (compact) 8 else 12).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                    row.forEach { index ->
                        val marked = index == colorIndex
                        Box(
                            Modifier.size(25.dp)
                                .semantics { contentDescription = desktopText("色板 {0}", index + 1) }
                                .clip(CircleShape)
                                .border(1.dp, if (marked) desktopPalette.ink else Color.Transparent, CircleShape)
                                .clickable(role = Role.RadioButton) { colorIndex = index }
                                .padding(3.dp)
                                .background(Color(paletteColors[index].toColorInt()), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (marked) DIcon("check", Color.White, 11.dp)
                        }
                    }
                }
            }
        }
    }
    DDivider()
    DetailField(stringResource(Res.string.settings_timer_durations_title)) {
        DChoice(stringResource(Res.string.settings_timer_durations_title), binding, choices, { binding = it }, Modifier.width(inputWidth))
    }
    DetailField(desktopText("专注时长")) { DText(profileSummary(profile), color = desktopPalette.sub, align = TextAlign.End) }
    if (original != null) DetailField(desktopText("累计专注")) { DText(desktopText("{0} · {1} 轮", totals.formatted(), totals.count)) }
    if (error.isNotEmpty()) DText(error, 12, desktopPalette.error, Modifier.padding(top = 9.dp))
    ManageActions(busy, cancel, {
        val next = (original ?: Label(name.trim())).copy(
            name = name.trim(), colorIndex = colorIndex, useDefaultTimeProfile = binding == Binding.Default,
            timerProfile = if (binding == Binding.Default) TimerProfile.default() else profile,
        )
        save(next)
    }) {
        if (original != null) {
            DButton(if (original.isArchived) desktopText("恢复标签") else desktopText("归档标签"), archive, style = ButtonStyle.Subtle, enabled = !busy, color = desktopPalette.sub, size = 12)
            DButton(desktopText("删除"), delete, style = ButtonStyle.Subtle, enabled = !busy, color = desktopPalette.error, size = 12)
        }
    }
}

private sealed interface Binding {
    data object Default : Binding
    data object Legacy : Binding
    data class Named(val name: String) : Binding
}

@Composable
private fun ProfileForm(
    original: TimerProfile?,
    default: Boolean,
    inputWidth: Dp,
    busy: Boolean,
    error: String,
    cancel: () -> Unit,
    save: (TimerProfile) -> Unit,
    invalid: () -> Unit,
    makeDefault: () -> Unit,
    delete: () -> Unit,
) {
    val palette = LocalDesktopPalette.current
    val initial = original ?: TimerProfile.default()
    var name by remember { mutableStateOf(if (original == null) "" else original.name ?: desktopText(INLINE_DEFAULT_NAME)) }
    var countdown by remember { mutableStateOf(initial.isCountdown) }
    var breakOn by remember { mutableStateOf(initial.isBreakEnabled) }
    var longOn by remember { mutableStateOf(initial.isLongBreakEnabled) }
    var work by remember { mutableStateOf(initial.workDuration.toString()) }
    var rest by remember { mutableStateOf(initial.breakDuration.toString()) }
    var longRest by remember { mutableStateOf(initial.longBreakDuration.toString()) }
    var rounds by remember { mutableStateOf(initial.sessionsBeforeLongBreak.toString()) }
    var ratio by remember { mutableStateOf(initial.workBreakRatio.toString()) }
    DetailTitle(if (original == null) desktopText("新建方案") else desktopText("方案详情"), if (default) desktopText("默认方案") else "", compact = true)
    DetailField(desktopText("方案名称"), compact = true) {
        DInput(desktopText("方案名称"), name, { name = it.take(32) }, Modifier.width(inputWidth), desktopText("输入方案名称"), 30.dp)
    }
    DetailField(desktopText("计时方式"), compact = true) {
        DSegments(listOf(desktopText("倒计时"), desktopText("正计时")), if (countdown) 0 else 1, { countdown = it == 0 })
    }
    if (countdown) NumberField(desktopText("专注时长"), work, { work = it }, desktopText("分钟"))
    val breakLabel = if (countdown) desktopText("启用休息") else desktopText("启用休息预算")
    DetailField(breakLabel, compact = true) { DSwitch(breakLabel, breakOn, { breakOn = it }) }
    if (countdown && breakOn) {
        NumberField(desktopText("短休息时长"), rest, { rest = it }, desktopText("分钟"))
        DetailField(desktopText("启用长休息"), compact = true) { DSwitch(desktopText("启用长休息"), longOn, { longOn = it }) }
        if (longOn) {
            NumberField(desktopText("长休息时长"), longRest, { longRest = it }, desktopText("分钟"))
            NumberField(desktopText("每几轮进入长休息"), rounds, { rounds = it }, desktopText("轮"))
        }
    }
    if (!countdown && breakOn) NumberField(desktopText("专注与休息比例"), ratio, { ratio = it }, ": 1")
    if (error.isNotEmpty()) DText(error, 12, palette.error, Modifier.padding(top = 9.dp))
    ManageActions(busy, cancel, {
        fun String.duration(maximum: Int) = toIntOrNull()?.takeIf { it in 1..maximum }
        val workMinutes = if (countdown) work.duration(720) else initial.workDuration
        val shortMinutes = if (countdown && breakOn) rest.duration(180) else initial.breakDuration
        val hasLongBreak = countdown && breakOn && longOn
        val longMinutes = if (hasLongBreak) longRest.duration(180) else initial.longBreakDuration
        val roundsCount = if (hasLongBreak) rounds.duration(20) else initial.sessionsBeforeLongBreak
        val budget = if (!countdown && breakOn) ratio.duration(30) else initial.workBreakRatio
        if (workMinutes == null || shortMinutes == null || longMinutes == null || roundsCount == null || budget == null) {
            invalid()
        } else {
            save(TimerProfile(name.trim(), countdown, workMinutes, breakOn, shortMinutes, hasLongBreak, longMinutes, roundsCount, budget))
        }
    }, compact = true) {
        if (original != null && !default) {
            DButton(desktopText("设为默认"), makeDefault, style = ButtonStyle.Subtle, enabled = !busy, color = palette.primary, size = 12)
            DButton(desktopText("删除"), delete, style = ButtonStyle.Subtle, enabled = !busy, color = palette.error, size = 12)
        }
    }
}

@Composable
private fun NumberField(title: String, value: String, change: (String) -> Unit, unit: String) {
    DetailField(title, compact = true) {
        DInput(title, value, { change(it.filter { c -> c in '0'..'9' }.take(3)) }, Modifier.width(76.dp), height = 30.dp, align = TextAlign.End)
        DText(unit, 12, softText)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ManageActions(
    busy: Boolean,
    cancel: () -> Unit,
    save: () -> Unit,
    compact: Boolean = false,
    start: @Composable FlowRowScope.() -> Unit,
) {
    FlowRow(
        Modifier.fillMaxWidth().padding(top = if (compact) 14.dp else 20.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        start()
        Spacer(Modifier.weight(1f))
        DButton(desktopText("取消"), cancel, enabled = !busy)
        DButton(desktopText("保存"), save, style = ButtonStyle.Primary, enabled = !busy)
    }
}

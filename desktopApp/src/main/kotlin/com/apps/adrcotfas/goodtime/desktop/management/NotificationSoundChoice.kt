// SPDX-License-Identifier: GPL-3.0-or-later
package com.apps.adrcotfas.goodtime.desktop.management

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.apps.adrcotfas.goodtime.data.settings.SoundData
import com.apps.adrcotfas.goodtime.desktop.desktopText
import com.apps.adrcotfas.goodtime.desktop.DesktopWindowScope
import com.apps.adrcotfas.goodtime.desktop.LocalDesktopPalette
import com.apps.adrcotfas.goodtime.desktop.focus.DesktopSounds
import com.apps.adrcotfas.goodtime.desktop.focus.desktopSoundData
import com.apps.adrcotfas.goodtime.desktop.focus.playDesktopSound
import com.apps.adrcotfas.goodtime.settings.notifications.AddCustomSoundButton
import com.apps.adrcotfas.goodtime.settings.notifications.NotificationSoundItem
import com.apps.adrcotfas.goodtime.settings.notifications.NotificationSoundPickerDialogContent
import com.apps.adrcotfas.goodtime.ui.PreferenceGroupTitle
import goodtime_productivity.shared.generated.resources.Res
import goodtime_productivity.shared.generated.resources.settings_add_custom_sound
import goodtime_productivity.shared.generated.resources.settings_default
import goodtime_productivity.shared.generated.resources.settings_silent
import goodtime_productivity.shared.generated.resources.settings_your_sounds
import java.awt.FileDialog
import java.io.File
import javax.sound.sampled.AudioSystem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun NotificationSoundChoice(
    scope: DesktopWindowScope,
    label: String,
    raw: String,
    userSounds: Set<SoundData>,
    volume: Int,
    onSelect: (SoundData, Set<SoundData>) -> Unit,
) {
    val saved = remember(raw) { desktopSoundData(raw) }
    val defaultLabel = stringResource(Res.string.settings_default)
    val silentLabel = stringResource(Res.string.settings_silent)
    val name = when {
        saved.isSilent -> silentLabel
        else -> saved.name.ifBlank { defaultLabel }
    }
    var open by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().heightIn(min = 47.dp).clickable(role = Role.Button) { open = true }
            .padding(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        DText(label, weight = FontWeight.Medium)
        DText(name, 11, softText)
    }
    DDivider()
    if (!open) return

    val coroutine = rememberCoroutineScope()
    var preview by remember { mutableStateOf<Job?>(null) }
    var candidate by remember { mutableStateOf(saved) }
    var added by remember { mutableStateOf(emptySet<SoundData>()) }
    var importing by remember { mutableStateOf(false) }
    var invalid by remember { mutableStateOf(false) }
    val importLabel = stringResource(Res.string.settings_add_custom_sound)
    val custom = remember(userSounds, added) {
        (userSounds + added).filterNot { it.uriString.startsWith("content:") }.sortedBy { it.name.lowercase() }
    }
    val builtIn = remember(saved, custom) {
        DesktopSounds.notifications.toMutableSet().apply {
            if (saved.uriString.isNotBlank() && !saved.isSilent && saved !in custom &&
                DesktopSounds.notifications.none { it.uriString == saved.uriString }
            ) add(saved)
        }
    }
    fun select(sound: SoundData) {
        candidate = sound
        preview?.cancel()
        preview = coroutine.launch { playDesktopSound(sound, volume) }
    }
    NotificationSoundPickerDialogContent(
        title = label,
        selectedItem = candidate,
        items = builtIn,
        onSelected = ::select,
        onSave = {
            if (!importing) {
                onSelect(it, added)
                open = false
            }
        },
        onDismiss = { if (!importing) open = false },
    ) {
        item("custom sounds") { PreferenceGroupTitle(text = stringResource(Res.string.settings_your_sounds)) }
        items(custom, key = { "custom:${it.uriString}" }) { sound ->
            NotificationSoundItem(
                name = sound.name,
                isCustomSound = true,
                isSelected = candidate == sound,
                onSelected = { select(sound) },
                content = {},
            )
        }
        item("add sound") {
            AddCustomSoundButton {
                if (importing) return@AddCustomSoundButton
                preview?.cancel()
                importing = true
                invalid = false
                coroutine.launch {
                    try {
                        val file = pickSound(scope, importLabel) ?: return@launch
                        val canPlay = withContext(Dispatchers.IO) {
                            runCatching { AudioSystem.getAudioInputStream(file).use { } }.isSuccess
                        }
                        if (!canPlay) {
                            invalid = true
                            return@launch
                        }
                        val sound = SoundData(name = file.nameWithoutExtension, uriString = file.toURI().toString())
                        added = added + sound
                        select(sound)
                    } finally {
                        importing = false
                    }
                }
            }
            if (invalid) {
                DText(desktopText("请选择可播放的 WAV、AIFF 或 AU 音频。"), 11, LocalDesktopPalette.current.error,
                    Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
            }
        }
    }
}

private suspend fun pickSound(scope: DesktopWindowScope, title: String): File? = withContext(Dispatchers.Swing) {
    val dialog = FileDialog(scope.nativeWindow, title, FileDialog.LOAD).apply {
        file = "*.wav;*.aif;*.aiff;*.au"
    }
    try {
        dialog.isVisible = true
        dialog.files.firstOrNull()
    } finally {
        dialog.dispose()
    }
}

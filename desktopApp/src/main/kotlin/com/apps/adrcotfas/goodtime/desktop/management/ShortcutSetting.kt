// SPDX-License-Identifier: GPL-3.0-or-later
package com.apps.adrcotfas.goodtime.desktop.management

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.apps.adrcotfas.goodtime.data.settings.DesktopShortcutAction
import com.apps.adrcotfas.goodtime.data.settings.DesktopWindowPreferences
import com.apps.adrcotfas.goodtime.desktop.desktopText
import com.apps.adrcotfas.goodtime.desktop.DesktopAppScope
import com.apps.adrcotfas.goodtime.desktop.LocalDesktopPalette
import com.apps.adrcotfas.goodtime.desktop.displayName
import com.apps.adrcotfas.goodtime.desktop.displayText
import com.apps.adrcotfas.goodtime.desktop.isSupportedKey
import com.apps.adrcotfas.goodtime.desktop.parseDesktopShortcut
import com.apps.adrcotfas.goodtime.desktop.shortcutConflict
import com.apps.adrcotfas.goodtime.desktop.toDesktopShortcut
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ShortcutSetting(
    app: DesktopAppScope,
    action: DesktopShortcutAction,
    preferences: DesktopWindowPreferences,
    update: ((DesktopWindowPreferences) -> DesktopWindowPreferences) -> Unit,
    global: Boolean = false,
) {
    var editing by remember { mutableStateOf(false) }
    val default = if (global) action.defaultGlobalShortcut else action.defaultShortcut
    val original = if (global) preferences.globalShortcut(action) else preferences.shortcut(action)
    DButton(original.displayText(), { editing = true }, height = 29.dp)
    if (!editing) return
    DisposableEffect(app) {
        app.editingDesktopShortcut = true
        onDispose { app.editingDesktopShortcut = false }
    }

    val palette = LocalDesktopPalette.current
    val scope = rememberCoroutineScope()
    val capture = remember { FocusRequester() }
    var entry by remember(original) { mutableStateOf(original.displayText()) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var pressedKey by remember { mutableStateOf<Int?>(null) }
    val shape = RoundedCornerShape(12.dp)
    Dialog(
        onDismissRequest = { if (!busy) editing = false },
        properties = DialogProperties(dismissOnBackPress = false),
    ) {
        Column(
            Modifier.widthIn(max = 400.dp).fillMaxWidth()
                .clip(shape).background(palette.panel).border(1.dp, palette.border, shape)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DText(if (global) desktopText("设置全局快捷键 · {0}", action.displayName) else desktopText("设置快捷键 · {0}", action.displayName), 17, weight = FontWeight.SemiBold)
            DText(desktopText("按下新快捷键，或在下方输入组合，例如 Ctrl+Alt+F9。"), 12, softText)
            DText(
                desktopText("按键捕获"), 12,
                modifier = Modifier.fillMaxWidth().focusRequester(capture)
                    .onPreviewKeyEvent { event ->
                        val shortcut = event.toDesktopShortcut()
                        if (!busy && shortcut.isSupportedKey()) {
                            when (event.type) {
                                KeyEventType.KeyDown -> {
                                    pressedKey = shortcut.key
                                    entry = shortcut.displayText()
                                    error = null
                                }
                                KeyEventType.KeyUp -> {
                                    if (pressedKey != shortcut.key) {
                                        // Some Windows input methods deliver only the release to Compose.
                                        entry = shortcut.displayText()
                                        error = null
                                    }
                                    pressedKey = null
                                }
                            }
                        }
                        true
                    }.focusable().border(1.dp, palette.primary, ControlShape).padding(10.dp),
            )
            DInput(desktopText("快捷键组合"), entry, { entry = it; error = null }, Modifier.fillMaxWidth())
            error?.let { DText(it, 12, palette.error) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, androidx.compose.ui.Alignment.End)) {
                DButton(desktopText("恢复默认"), {
                    entry = default.displayText()
                    error = null
                    capture.requestFocus()
                }, enabled = !busy)
                DButton(desktopText("取消"), { editing = false }, enabled = !busy)
                DButton(desktopText("保存"), save@{
                    val chosen = parseDesktopShortcut(entry)
                    if (chosen == null) {
                        error = desktopText("请输入有效的快捷键，例如 Ctrl+Alt+F9。")
                        return@save
                    }
                    busy = true
                    scope.launch {
                        error = if (chosen == original) null else withContext(Dispatchers.IO) {
                            shortcutConflict(preferences, action, chosen, global)
                        }
                        busy = false
                        if (error == null) {
                            update { current ->
                                val bindings = if (global) current.globalShortcuts else current.shortcuts
                                val saved = if (chosen == default) bindings - action else bindings + (action to chosen)
                                if (global) current.copy(globalShortcuts = saved) else current.copy(shortcuts = saved)
                            }
                            editing = false
                        } else {
                            capture.requestFocus()
                        }
                    }
                }, style = ButtonStyle.Primary, enabled = !busy)
            }
        }
        LaunchedEffect(Unit) { capture.requestFocus() }
    }
}

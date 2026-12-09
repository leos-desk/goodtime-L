// SPDX-License-Identifier: GPL-3.0-or-later
package com.apps.adrcotfas.goodtime.desktop

import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import com.apps.adrcotfas.goodtime.data.settings.DesktopShortcut
import com.apps.adrcotfas.goodtime.data.settings.DesktopShortcutAction
import com.apps.adrcotfas.goodtime.data.settings.DesktopWindowPreferences
import com.sun.jna.Native
import com.sun.jna.Platform
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinError
import com.sun.jna.platform.win32.WinUser
import java.awt.event.KeyEvent as AwtKey

internal val DesktopShortcutAction.displayName: String
    get() = when (this) {
        DesktopShortcutAction.ToggleTimer -> desktopText("开始 / 暂停")
        DesktopShortcutAction.ToggleMini -> desktopText("迷你窗口")
        DesktopShortcutAction.ToggleFull -> desktopText("全屏专注")
        DesktopShortcutAction.RestoreStandard -> desktopText("恢复标准窗口")
    }

internal fun KeyEvent.toDesktopShortcut() =
    DesktopShortcut(key.nativeKeyCode, isCtrlPressed, isAltPressed, isShiftPressed, isMetaPressed)

internal fun DesktopShortcut.displayText(): String = buildList {
    if (ctrl) add("Ctrl")
    if (alt) add("Alt")
    if (shift) add("Shift")
    if (win) add("Win")
    add(keyNames.entries.firstOrNull { it.value == key }?.key ?: AwtKey.getKeyText(key))
}.joinToString(" + ")

private val keyNames = buildMap {
    for (key in 'A'..'Z') put(key.toString(), key.code)
    for (key in '0'..'9') put(key.toString(), key.code)
    for (number in 1..24) {
        put("F$number", if (number <= 12) AwtKey.VK_F1 + number - 1 else AwtKey.VK_F13 + number - 13)
    }
    for (number in 0..9) put("NumPad$number", AwtKey.VK_NUMPAD0 + number)
    put("Space", AwtKey.VK_SPACE)
    put("Esc", AwtKey.VK_ESCAPE)
    put("Enter", AwtKey.VK_ENTER)
    put("Tab", AwtKey.VK_TAB)
    put("Backspace", AwtKey.VK_BACK_SPACE)
    put("Delete", AwtKey.VK_DELETE)
    put("Insert", AwtKey.VK_INSERT)
    put("Home", AwtKey.VK_HOME)
    put("End", AwtKey.VK_END)
    put("Page Up", AwtKey.VK_PAGE_UP)
    put("Page Down", AwtKey.VK_PAGE_DOWN)
    put("Left", AwtKey.VK_LEFT)
    put("Right", AwtKey.VK_RIGHT)
    put("Up", AwtKey.VK_UP)
    put("Down", AwtKey.VK_DOWN)
    put("NumPad Add", AwtKey.VK_ADD)
    put("NumPad Subtract", AwtKey.VK_SUBTRACT)
    put("NumPad Multiply", AwtKey.VK_MULTIPLY)
    put("NumPad Divide", AwtKey.VK_DIVIDE)
    put("NumPad Decimal", AwtKey.VK_DECIMAL)
}

internal fun parseDesktopShortcut(text: String): DesktopShortcut? {
    val parts = text.split('+').map(String::trim)
    val modifiers = parts.dropLast(1).map { it.lowercase() }
    if (modifiers.toSet().size != modifiers.size || modifiers.any { it !in setOf("ctrl", "alt", "shift", "win") }) {
        return null
    }
    val key = keyNames.entries.firstOrNull { it.key.equals(parts.last(), ignoreCase = true) }?.value ?: return null
    return DesktopShortcut(key, "ctrl" in modifiers, "alt" in modifiers, "shift" in modifiers, "win" in modifiers)
}

internal fun DesktopShortcut.windowsKey(): Int? = when (key) {
    in AwtKey.VK_A..AwtKey.VK_Z, in AwtKey.VK_0..AwtKey.VK_9,
    in AwtKey.VK_F1..AwtKey.VK_F12, in AwtKey.VK_NUMPAD0..AwtKey.VK_NUMPAD9,
    AwtKey.VK_SPACE, AwtKey.VK_ESCAPE, AwtKey.VK_BACK_SPACE, AwtKey.VK_TAB,
    AwtKey.VK_LEFT, AwtKey.VK_RIGHT, AwtKey.VK_UP, AwtKey.VK_DOWN,
    AwtKey.VK_HOME, AwtKey.VK_END, AwtKey.VK_PAGE_UP, AwtKey.VK_PAGE_DOWN,
    AwtKey.VK_MULTIPLY, AwtKey.VK_ADD, AwtKey.VK_SUBTRACT, AwtKey.VK_DECIMAL, AwtKey.VK_DIVIDE -> key
    in AwtKey.VK_F13..AwtKey.VK_F24 -> key - AwtKey.VK_F13 + 0x7C
    AwtKey.VK_ENTER -> 0x0D
    AwtKey.VK_DELETE -> 0x2E
    AwtKey.VK_INSERT -> 0x2D
    else -> null
}

internal fun DesktopShortcut.isSupportedKey(): Boolean = windowsKey() != null

internal fun DesktopWindowPreferences.globalShortcutLocalConflict(action: DesktopShortcutAction): DesktopShortcutAction? =
    DesktopShortcutAction.entries.firstOrNull { it != action && shortcut(it) == globalShortcut(action) }

internal val supportsGlobalShortcuts: Boolean get() = Platform.isWindows()

internal fun DesktopShortcut.windowsModifiers(): Int =
    (if (ctrl) WinUser.MOD_CONTROL else 0) or
        (if (alt) WinUser.MOD_ALT else 0) or
        (if (shift) WinUser.MOD_SHIFT else 0)

internal fun shortcutConflict(
    preferences: DesktopWindowPreferences,
    action: DesktopShortcutAction,
    shortcut: DesktopShortcut,
    global: Boolean = false,
): String? {
    val duplicate = DesktopShortcutAction.entries.firstOrNull { other ->
        if (global) {
            (other != action && preferences.globalShortcut(other) == shortcut) ||
                preferences.shortcut(other) == shortcut
        } else {
            (other != action && preferences.shortcut(other) == shortcut) ||
                (supportsGlobalShortcuts && preferences.globalShortcutsEnabled && preferences.globalShortcut(other) == shortcut)
        }
    }
    if (duplicate != null) return desktopText("快捷键已分配给 Goodtime-L 的「{0}」。", duplicate.displayName)
    val key = shortcut.windowsKey() ?: return desktopText("请选择字母、数字、方向键或功能键。")
    val constraint = shortcutConstraint(shortcut, global)
    if (constraint != null || !supportsGlobalShortcuts) return constraint

    return try {
        val user32 = User32.INSTANCE
        // Probe on this thread and immediately release the registration.
        if (user32.RegisterHotKey(null, 1, shortcut.windowsModifiers(), key)) {
            user32.UnregisterHotKey(null, 1)
            null
        } else if (!global && shortcut.key == AwtKey.VK_F12 && Native.getLastError() != WinError.ERROR_HOTKEY_ALREADY_REGISTERED) {
            null
        } else {
            hotkeyRegistrationError(Native.getLastError())
        }
    } catch (_: LinkageError) {
        desktopText("无法调用 Windows 快捷键检查，请重试。")
    }
}

internal fun shortcutConstraint(shortcut: DesktopShortcut, global: Boolean): String? {
    val key = shortcut.key
    val systemShortcut = when {
        shortcut.win -> desktopText("Windows 键组合")
        shortcut.alt && !shortcut.ctrl && key == AwtKey.VK_TAB -> desktopText("切换应用")
        shortcut.alt && !shortcut.ctrl && key == AwtKey.VK_ESCAPE -> desktopText("切换窗口")
        shortcut.alt && !shortcut.ctrl && key == AwtKey.VK_F4 -> desktopText("关闭窗口")
        shortcut.alt && !shortcut.ctrl && key == AwtKey.VK_SPACE -> desktopText("窗口系统菜单")
        shortcut.ctrl && !shortcut.alt && key == AwtKey.VK_ESCAPE -> desktopText("打开开始菜单")
        shortcut.ctrl && shortcut.alt && key == AwtKey.VK_DELETE -> desktopText("Windows 安全选项")
        shortcut.ctrl && shortcut.shift && key == AwtKey.VK_ESCAPE -> desktopText("任务管理器")
        global && key == AwtKey.VK_F12 -> desktopText("调试器保留键")
        else -> null
    }
    if (supportsGlobalShortcuts && systemShortcut != null) return desktopText("快捷键由 Windows 使用（{0}）。", systemShortcut)
    if (key == AwtKey.VK_TAB && !shortcut.alt && !shortcut.ctrl) return desktopText("快捷键用于焦点导航。")
    val functionKey = key in AwtKey.VK_F1..AwtKey.VK_F12 || key in AwtKey.VK_F13..AwtKey.VK_F24
    if (global && !functionKey && !shortcut.ctrl && !shortcut.alt) {
        return desktopText("请使用带 Ctrl 或 Alt 的组合，或单独使用功能键。")
    }
    return null
}

internal fun hotkeyRegistrationError(code: Int): String =
    if (code == WinError.ERROR_HOTKEY_ALREADY_REGISTERED) {
        desktopText("已被 Windows 或其他应用占用，系统未提供占用者名称。")
    } else {
        desktopText("Windows 无法注册该快捷键（错误 {0}）。", code)
    }

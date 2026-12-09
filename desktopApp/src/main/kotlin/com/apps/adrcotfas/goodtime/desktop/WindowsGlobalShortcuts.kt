// SPDX-License-Identifier: GPL-3.0-or-later
package com.apps.adrcotfas.goodtime.desktop

import com.apps.adrcotfas.goodtime.data.settings.DesktopShortcut
import com.apps.adrcotfas.goodtime.data.settings.DesktopShortcutAction
import com.sun.jna.Native
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef.LPARAM
import com.sun.jna.platform.win32.WinDef.WPARAM
import com.sun.jna.platform.win32.WinUser
import kotlinx.coroutines.flow.MutableStateFlow
import java.awt.EventQueue

internal data class GlobalShortcutStatus(
    val registered: Map<DesktopShortcutAction, DesktopShortcut> = emptyMap(),
    val failures: Map<DesktopShortcutAction, String> = emptyMap(),
)

internal class WindowsGlobalShortcuts(
    private val status: MutableStateFlow<GlobalShortcutStatus>,
    private val onShortcut: (DesktopShortcutAction) -> Unit,
) : AutoCloseable {
    private val lock = Any()
    private var desired = emptyMap<DesktopShortcutAction, DesktopShortcut>()
    private var started = false
    private var closed = false
    private var threadId: Int? = null

    fun setBindings(bindings: Map<DesktopShortcutAction, DesktopShortcut>) {
        synchronized(lock) {
            if (closed || bindings == desired) return
            desired = bindings
            if (!started) {
                started = true
                Thread(::run, "Goodtime-L global shortcuts").apply { isDaemon = true }.start()
            }
            signal()
        }
    }

    override fun close() {
        synchronized(lock) {
            closed = true
            desired = emptyMap()
            signal()
        }
    }

    private fun signal() {
        threadId?.let { User32.INSTANCE.PostThreadMessage(it, UPDATE_BINDINGS, WPARAM(), LPARAM()) }
    }

    private fun run() {
        val registered = mutableMapOf<DesktopShortcutAction, DesktopShortcut>()
        try {
            val user = User32.INSTANCE
            val message = WinUser.MSG()
            // Create this thread's native message queue before another thread can post an update.
            user.PeekMessage(message, null, 0, 0, 0)
            synchronized(lock) { threadId = Kernel32.INSTANCE.GetCurrentThreadId() }
            var previous = emptyMap<DesktopShortcutAction, DesktopShortcut>()
            while (true) {
                val next = synchronized(lock) { if (closed) null else desired } ?: break
                if (next != previous) {
                    reconcile(user, next, registered)
                    previous = next
                }
                if (user.GetMessage(message, null, 0, 0) <= 0) break
                if (message.message == WM_HOTKEY) {
                    val action = DesktopShortcutAction.entries.getOrNull(message.wParam.toInt() - 1) ?: continue
                    val chord = registered[action] ?: continue
                    EventQueue.invokeLater {
                        if (synchronized(lock) { !closed && desired[action] == chord }) onShortcut(action)
                    }
                }
            }
        } catch (_: LinkageError) {
            val bindings = synchronized(lock) { desired }
            status.value = GlobalShortcutStatus(failures = bindings.mapValues { desktopText("无法启动 Windows 全局快捷键。") })
        } finally {
            for (action in registered.keys) User32.INSTANCE.UnregisterHotKey(null, action.ordinal + 1)
            synchronized(lock) { threadId = null }
        }
    }

    private fun reconcile(
        user: User32,
        next: Map<DesktopShortcutAction, DesktopShortcut>,
        registered: MutableMap<DesktopShortcutAction, DesktopShortcut>,
    ) {
        registered.entries.removeIf { (action, shortcut) ->
            if (next[action] == shortcut) false else {
                user.UnregisterHotKey(null, action.ordinal + 1)
                true
            }
        }

        val failures = mutableMapOf<DesktopShortcutAction, String>()
        for ((action, shortcut) in next) {
            if (action in registered) continue
            val key = shortcut.windowsKey()
            val constraint = shortcutConstraint(shortcut, global = true)
            when {
                constraint != null -> failures[action] = constraint
                key == null -> failures[action] = desktopText("该按键无法注册为全局快捷键。")
                user.RegisterHotKey(null, action.ordinal + 1, shortcut.windowsModifiers() or NO_REPEAT, key) ->
                    registered[action] = shortcut
                else -> failures[action] = hotkeyRegistrationError(Native.getLastError())
            }
        }
        status.value = GlobalShortcutStatus(registered.toMap(), failures)
    }

    private companion object {
        const val UPDATE_BINDINGS = 0x8001
        const val WM_HOTKEY = 0x0312
        const val NO_REPEAT = 0x4000
    }
}

// SPDX-License-Identifier: GPL-3.0-or-later
package com.apps.adrcotfas.goodtime.desktop

import com.sun.jna.Platform
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.WinBase
import com.sun.jna.platform.win32.WinError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** Lives outside the main window so the installer can also stop a hidden or tray instance. */
internal suspend fun awaitWindowsUpgradeExit(): Boolean {
    if (!Platform.isWindows()) return false
    return withContext(Dispatchers.IO) {
        val kernel = Kernel32.INSTANCE
        val event = kernel.CreateEvent(null, false, false, "Local\\Goodtime-L.Upgrade.${ProcessHandle.current().pid()}")
            ?: return@withContext false
        try {
            while (currentCoroutineContext().isActive) {
                when (kernel.WaitForSingleObject(event, 1500)) {
                    WinBase.WAIT_OBJECT_0 -> return@withContext true
                    WinError.WAIT_TIMEOUT -> Unit
                    else -> return@withContext false
                }
            }
            false
        } finally {
            kernel.CloseHandle(event)
        }
    }
}

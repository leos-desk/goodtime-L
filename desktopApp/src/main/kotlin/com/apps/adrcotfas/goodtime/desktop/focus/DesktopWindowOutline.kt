// SPDX-License-Identifier: GPL-3.0-or-later
package com.apps.adrcotfas.goodtime.desktop.focus

import com.sun.jna.Native
import com.sun.jna.Platform
import com.sun.jna.platform.win32.WinDef.HWND
import com.sun.jna.ptr.IntByReference
import com.sun.jna.win32.StdCallLibrary
import java.awt.Window

private const val cornerPreferenceAttribute = 33
private const val borderColorAttribute = 34
private const val noBorderColor = -2
private const val defaultCorners = 0
private const val roundedCorners = 2
private const val smallRoundedCorners = 3

private interface WindowOutlineDwm : StdCallLibrary {
    @Suppress("FunctionName")
    fun DwmSetWindowAttribute(window: HWND, attribute: Int, value: IntByReference, length: Int): Int
}

private val dwmOutline by lazy { Native.load("dwmapi", WindowOutlineDwm::class.java) }

internal fun configureDesktopWindowOutline(window: Window, mode: FocusWindowMode) {
    if (!Platform.isWindows() || !window.isDisplayable) return
    val corners = when (mode) {
        FocusWindowMode.Standard -> roundedCorners
        FocusWindowMode.Mini -> smallRoundedCorners
        FocusWindowMode.Ultra, FocusWindowMode.Full -> defaultCorners
    }
    // Older Windows versions ignore these attributes. Leave native sizing and shadows to DWM.
    runCatching {
        val handle = HWND(Native.getWindowPointer(window))
        dwmOutline.DwmSetWindowAttribute(handle, borderColorAttribute, IntByReference(noBorderColor), Int.SIZE_BYTES)
        dwmOutline.DwmSetWindowAttribute(handle, cornerPreferenceAttribute, IntByReference(corners), Int.SIZE_BYTES)
    }
}

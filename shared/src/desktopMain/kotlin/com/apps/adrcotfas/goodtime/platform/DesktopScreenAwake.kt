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

package com.apps.adrcotfas.goodtime.platform

import com.sun.jna.Native
import com.sun.jna.Platform
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef.HWND
import java.awt.Window

/** Call on the same platform thread for acquisition and release. */
fun setDesktopScreenAwake(awake: Boolean) {
    if (!Platform.isWindows()) return
    val continuous = Int.MIN_VALUE
    val systemRequired = 0x00000001
    val displayRequired = 0x00000002
    Kernel32.INSTANCE.SetThreadExecutionState(
        if (awake) continuous or systemRequired or displayRequired else continuous,
    )
}

/** Windows can retain the exclusive fullscreen topmost flag after AWT returns to floating. */
fun releaseDesktopFullscreenTopmost(window: Window) {
    if (!Platform.isWindows() || !window.isDisplayable) return
    val peer = HWND(Native.getWindowPointer(window))
    val notTopmost = HWND(Pointer.createConstant(-2L))
    val keepPositionAndSizeWithoutActivation = 0x0001 or 0x0002 or 0x0010
    User32.INSTANCE.SetWindowPos(peer, notTopmost, 0, 0, 0, 0, keepPositionAndSizeWithoutActivation)
}

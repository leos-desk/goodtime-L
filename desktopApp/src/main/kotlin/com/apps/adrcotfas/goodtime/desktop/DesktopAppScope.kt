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

package com.apps.adrcotfas.goodtime.desktop

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.window.WindowState
import com.apps.adrcotfas.goodtime.bl.TimeProvider
import com.apps.adrcotfas.goodtime.bl.TimerManager
import com.apps.adrcotfas.goodtime.bl.TimerRuntimeState
import com.apps.adrcotfas.goodtime.data.local.LocalDataRepository
import com.apps.adrcotfas.goodtime.data.settings.DesktopWindowSettings
import com.apps.adrcotfas.goodtime.data.settings.SettingsRepository
import kotlinx.coroutines.flow.StateFlow
import org.koin.core.Koin
import kotlinx.coroutines.flow.MutableStateFlow

internal enum class DesktopPage(val route: String) {
    Focus("focus"),
    Statistics("statistics"),
    History("history"),
    Management("management"),
    Settings("settings"),
    Sync("sync"),
}

internal enum class ManagementTab { Labels, Profiles }

internal enum class DesktopSyncStatus { Unpaired, Disconnected, Connecting, Connected }

internal interface DesktopSyncConnection {
    val status: StateFlow<DesktopSyncStatus>
}

@Stable
internal class DesktopNavigator(initialPage: DesktopPage) {
    var page by mutableStateOf(initialPage)
        private set

    var managementTab by mutableStateOf(ManagementTab.Labels)
        private set

    private var createLabelForTimer = false

    fun requestTimerLabel() {
        createLabelForTimer = true
        openManagement(ManagementTab.Labels)
    }

    fun takeTimerLabelRequest(): Boolean = createLabelForTimer.also { createLabelForTimer = false }

    fun navigate(page: DesktopPage) {
        this.page = page
    }

    fun openManagement(tab: ManagementTab) {
        managementTab = tab
        navigate(DesktopPage.Management)
    }
}

internal class DesktopServices(val koin: Koin) {
    val localData: LocalDataRepository get() = koin.get()
    val settings: SettingsRepository get() = koin.get()
    val timeProvider: TimeProvider get() = koin.get()
    val timer: TimerManager get() = koin.get()
    val windowSettings: DesktopWindowSettings get() = koin.get()
    val syncConnection: DesktopSyncConnection get() = koin.get()
}

internal enum class DesktopDecoration { System, Frameless, Transparent }

@Stable
internal class DesktopWindowState(val placement: WindowState) {
    var decoration by mutableStateOf(DesktopDecoration.System)
    var visible by mutableStateOf(true)
    val displaysContent: Boolean get() = visible && !placement.isMinimized
    var alwaysOnTop by mutableStateOf(false)
    var closeToTray by mutableStateOf(false)
}

internal class DesktopAppScope(
    val navigator: DesktopNavigator,
    val services: DesktopServices,
    val windowState: DesktopWindowState,
    val exit: () -> Unit,
) {
    var focusLabelPickerOpen by mutableStateOf(false)
    var finishedIdleSelection by mutableStateOf<TimerRuntimeState?>(null)
    var finishedCardAction: ((Boolean) -> Unit)? = null
    var editingDesktopShortcut by mutableStateOf(false)
    val globalShortcutStatus = MutableStateFlow(GlobalShortcutStatus())

    fun requestClose() {
        if (windowState.closeToTray) {
            windowState.visible = false
        } else {
            exit()
        }
    }
}

internal class DesktopWindowScope(
    val app: DesktopAppScope,
    val nativeWindow: ComposeWindow,
)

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
package com.apps.adrcotfas.goodtime

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import com.apps.adrcotfas.goodtime.app.BuildConfig
import com.apps.adrcotfas.goodtime.bl.notifications.NotificationArchManager
import com.apps.adrcotfas.goodtime.main.GoodtimeMainActivity
import com.apps.adrcotfas.goodtime.main.TimerViewModel
import com.apps.adrcotfas.goodtime.pip.PipTimerScreen
import com.apps.adrcotfas.goodtime.pip.enterPipIfNeeded
import com.apps.adrcotfas.goodtime.pip.setupPictureInPicture
import com.apps.adrcotfas.goodtime.platform.PlatformContext
import com.apps.adrcotfas.goodtime.settings.restoreGoodtimeLauncherIfNeeded
import com.apps.adrcotfas.goodtime.sync.LanPreferences
import com.apps.adrcotfas.goodtime.sync.LanSyncEngine
import com.apps.adrcotfas.goodtime.sync.androidDeviceSyncEntry
import com.apps.adrcotfas.goodtime.sync.hasLanAccess
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.koin.androidx.viewmodel.ext.android.viewModel
import org.koin.core.component.inject

/**
 * MainActivity - Thin lifecycle wrapper for GoodtimeApp.
 * Handles Android-specific initialization and delegates UI to shared GoodtimeApp composable.
 */
class MainActivity : GoodtimeMainActivity() {
    private val notificationManager: NotificationArchManager by inject()
    private val timerViewModel: TimerViewModel by viewModel<TimerViewModel>()

    private val syncEngine: LanSyncEngine by inject()
    private val syncPreferences: LanPreferences by inject()
    private var syncRequested = false
    private var resumeSync: Job? = null
    private var isPipMode by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        log.d { "onCreate" }

        restoreGoodtimeLauncherIfNeeded(this)

        // Keep splash screen visible while loading
        splashScreen.setKeepOnScreenCondition { viewModel.uiState.value.loading }

        setupPictureInPicture(timerViewModel) { isPipMode = it }

        setContent {
            val platformContext = remember { PlatformContext(this) }

            if (isPipMode) {
                PipTimerScreen(timerViewModel)
            } else {
                GoodtimeApp(
                    platformContext = platformContext,
                    mainViewModel = viewModel,
                    onUpdateClicked = { triggerAppUpdate() },
                    deviceSync = if (BuildConfig.HAS_LAN_SYNC) remember {
                        androidDeviceSyncEntry(syncEngine) { available ->
                            syncRequested = true
                            syncEngine.setAvailable(available)
                        }
                    } else null,
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (BuildConfig.HAS_LAN_SYNC) {
            resumeSync = lifecycleScope.launch {
                val enabled = syncRequested || syncPreferences.read().peers.isNotEmpty()
                if (enabled) syncEngine.setAvailable(hasLanAccess())
            }
        }
    }

    override fun onStop() {
        resumeSync?.cancel()
        if (BuildConfig.HAS_LAN_SYNC) syncEngine.setAvailable(false)
        super.onStop()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        enterPipIfNeeded(timerViewModel)
    }

    override fun onDestroy() {
        log.d { "onDestroy" }
        notificationManager.clearFinishedNotification()
        super.onDestroy()
    }
}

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

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.apps.adrcotfas.goodtime.bl.EventListener
import com.apps.adrcotfas.goodtime.bl.TimeProvider
import com.apps.adrcotfas.goodtime.bl.TimerStatePersistenceListener
import com.apps.adrcotfas.goodtime.data.local.LocalDataRepository
import com.apps.adrcotfas.goodtime.data.settings.DesktopWindowSettings
import com.apps.adrcotfas.goodtime.data.settings.SettingsRepository
import com.apps.adrcotfas.goodtime.desktop.focus.FocusApplication
import com.apps.adrcotfas.goodtime.desktop.focus.FocusChrome
import com.apps.adrcotfas.goodtime.desktop.focus.FocusFeature
import com.apps.adrcotfas.goodtime.desktop.focus.desktopFocusEventListeners
import com.apps.adrcotfas.goodtime.desktop.focus.standardDefaultHeight
import com.apps.adrcotfas.goodtime.desktop.focus.standardDefaultWidth
import com.apps.adrcotfas.goodtime.desktop.management.DesktopBackup
import com.apps.adrcotfas.goodtime.desktop.management.ManagementFeature
import com.apps.adrcotfas.goodtime.desktop.management.desktopManagementModule
import com.apps.adrcotfas.goodtime.desktop.records.RecordsFeature
import com.apps.adrcotfas.goodtime.desktop.sync.SyncFeature
import com.apps.adrcotfas.goodtime.desktop.sync.desktopSyncModule
import com.apps.adrcotfas.goodtime.di.IO_SCOPE
import com.apps.adrcotfas.goodtime.di.coreModule
import com.apps.adrcotfas.goodtime.di.desktopDataDirectory
import com.apps.adrcotfas.goodtime.di.coroutineScopeModule
import com.apps.adrcotfas.goodtime.di.getWith
import com.apps.adrcotfas.goodtime.di.platformModule
import com.apps.adrcotfas.goodtime.di.timerManagerModule
import com.apps.adrcotfas.goodtime.settings.reminders.ReminderManager
import com.apps.adrcotfas.goodtime.settings.reminders.ReminderScheduler
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.koin.core.qualifier.named
import org.koin.dsl.koinApplication
import org.koin.dsl.module

fun main(args: Array<String>) {
    if (args.firstOrNull() == "--install-desktop-shortcut") {
        installDesktopShortcut(args.drop(1))
        return
    }
    val initialPage = initialPage(args)
    DesktopInstance.open(desktopDataDirectory())?.use { instance -> runDesktop(initialPage, instance) }
}

private fun runDesktop(initialPage: DesktopPage, instance: DesktopInstance) {
    val dependencies = koinApplication {
        modules(
            coroutineScopeModule,
            coreModule(isDebug = false, defaultSettings = desktopDefaults),
            platformModule,
            timerManagerModule,
            desktopTimerModule,
            desktopSyncModule,
            desktopManagementModule,
        )
    }

    try {
        val systemLocale = Locale.getDefault()
        val language = runBlocking {
            launch { dependencies.koin.get<SettingsRepository>().settings.first() }
            launch { dependencies.koin.get<LocalDataRepository>().selectNumberOfSessionsAfter(0).first() }
            dependencies.koin.get<TimeProvider>().elapsedRealtime()
            dependencies.koin.get<DesktopWindowSettings>().settings.first().language
        }
        val startupLocale = desktopLocale(language, systemLocale)
        Locale.setDefault(startupLocale)

        dependencies.koin.get<DesktopBackup>().start()
        dependencies.koin.get<CoroutineScope>(named(IO_SCOPE)).launch {
            dependencies.koin.get<ReminderManager>().init()
        }

        application {
            val placement = rememberWindowState(width = standardDefaultWidth.dp, height = standardDefaultHeight.dp)
            val scope = remember {
                DesktopAppScope(
                    DesktopNavigator(initialPage),
                    DesktopServices(dependencies.koin),
                    DesktopWindowState(placement),
                    ::exitApplication,
                )
            }
            LaunchedEffect(instance) {
                if (awaitWindowsUpgradeExit()) {
                    val runtime = scope.services.timer.timerData.value.runtime
                    dependencies.koin.get<TimerStatePersistenceListener>().persistBeforeExit(runtime)
                    scope.exit()
                }
            }
            var locale by remember { mutableStateOf(startupLocale) }
            LaunchedEffect(scope) {
                scope.services.windowSettings.settings
                    .map { desktopLocale(it.language, systemLocale) }
                    .distinctUntilChanged()
                    .collect { next ->
                        if (locale != next) {
                            Locale.setDefault(next)
                            locale = next
                        }
                    }
            }
            CompositionLocalProvider(LocalDesktopLocale provides locale) {
                FocusApplication(scope)
                val windowState = scope.windowState
                val settings by scope.services.settings.settings.collectAsState(desktopDefaults)
                key(windowState.decoration) {
                    Window(
                        onCloseRequest = scope::requestClose,
                        title = "Goodtime-L",
                        icon = painterResource("goodtime-launcher.png"),
                        state = placement,
                        visible = windowState.visible,
                        alwaysOnTop = windowState.alwaysOnTop,
                        undecorated = windowState.decoration != DesktopDecoration.System,
                        transparent = windowState.decoration == DesktopDecoration.Transparent,
                    ) {
                        LaunchedEffect(instance, window) {
                            instance.watchForLaunches {
                                windowState.visible = true
                                placement.isMinimized = false
                                window.toFront()
                            }
                        }
                        val windowScope = remember(window) { DesktopWindowScope(scope, window) }
                        DesktopTheme(settings.uiSettings) {
                            FocusChrome(windowScope) {
                                DesktopRoute(windowScope)
                            }
                        }
                    }
                }
            }
        }
    } finally {
        runBlocking {
            dependencies.koin.get<CoroutineScope>(named(IO_SCOPE)).coroutineContext.job.cancelAndJoin()
        }
        dependencies.koin.get<ReminderScheduler>().cancelAllReminders()
        dependencies.close()
    }
}

private val desktopTimerModule = module {
    single {
        TimerStatePersistenceListener(
            settingsRepo = get(),
            timeProvider = get(),
            coroutineScope = get(named(IO_SCOPE)),
            log = getWith("TimerStatePersistence"),
        )
    }
    single<List<EventListener>> {
        listOf(get<TimerStatePersistenceListener>()) + desktopFocusEventListeners(getKoin())
    }
}

private fun initialPage(args: Array<String>): DesktopPage {
    if (args.isEmpty()) return DesktopPage.Focus
    val requested = args.singleOrNull()
    return requireNotNull(DesktopPage.entries.firstOrNull { requested == "--page=${it.route}" }) {
        "Use --page=focus|statistics|history|management|settings|sync"
    }
}

@Composable
private fun DesktopRoute(scope: DesktopWindowScope) {
    val page = scope.app.navigator.page
    val palette = LocalDesktopPalette.current
    val background = when {
        scope.app.windowState.decoration == DesktopDecoration.Transparent -> Color.Transparent
        page == DesktopPage.Focus -> palette.focusBackground
        else -> palette.background
    }
    val inset = if (page == DesktopPage.Focus) Modifier else Modifier.padding(start = LocalDesktopRailWidth.current)
    Box(Modifier.fillMaxSize().background(background).then(inset)) {
        when (page) {
            DesktopPage.Focus -> FocusFeature(scope)
            DesktopPage.Statistics, DesktopPage.History -> RecordsFeature(page, scope)
            DesktopPage.Management, DesktopPage.Settings -> ManagementFeature(page, scope)
            DesktopPage.Sync -> SyncFeature(scope)
        }
    }
}

internal val LocalDesktopRailWidth = staticCompositionLocalOf { 64.dp }

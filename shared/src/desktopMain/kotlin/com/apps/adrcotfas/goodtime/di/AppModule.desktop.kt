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

package com.apps.adrcotfas.goodtime.di

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.apps.adrcotfas.goodtime.bl.TimeProvider
import com.apps.adrcotfas.goodtime.bl.TimerStateRestoration
import com.apps.adrcotfas.goodtime.data.local.DATABASE_NAME
import com.apps.adrcotfas.goodtime.data.local.DatabaseHolder
import com.apps.adrcotfas.goodtime.data.local.ProductivityDatabase
import com.apps.adrcotfas.goodtime.data.local.desktopDatabaseBuilder
import com.apps.adrcotfas.goodtime.data.settings.DesktopWindowSettings
import com.apps.adrcotfas.goodtime.settings.reminders.ReminderScheduler
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okio.Path.Companion.toPath
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.module
import org.koin.dsl.onClose

internal const val DESKTOP_SETTINGS_SCOPE = "desktop_settings_scope"

actual val platformModule: Module = desktopPlatformModule(::desktopDataDirectory)

internal fun desktopPlatformModule(dataDirectory: () -> Path): Module = module {
    single { Files.createDirectories(dataDirectory()) }
    single {
        DatabaseHolder(
            desktopDatabaseBuilder(get<Path>().resolve(DATABASE_NAME)),
        )
    } onClose { it?.current?.close() }
    factory<ProductivityDatabase> { get<DatabaseHolder>().current }
    single<String>(named(DB_PATH_KEY)) { get<Path>().resolve(DATABASE_NAME).toString() }

    single<CoroutineScope>(named(DESKTOP_SETTINGS_SCOPE)) {
        CoroutineScope(SupervisorJob() + Dispatchers.IO)
    } onClose { it?.cancel() }
    single(named(SETTINGS_NAME)) {
        val path = get<Path>().resolve(SETTINGS_FILE_NAME).toString().toPath()
        PreferenceDataStoreFactory.createWithPath(scope = get(named(DESKTOP_SETTINGS_SCOPE))) {
            path
        }
    }
    single { ReminderScheduler() }
    single { DesktopWindowSettings(get(named(SETTINGS_NAME))) }
    single {
        TimerStateRestoration(
            settingsRepo = get(),
            timeProvider = get<TimeProvider>(),
            log = getWith("TimerStateRestoration"),
        )
    }
}

fun desktopDataDirectory(): Path {
    System.getProperty("goodtime.desktop.dataDir")?.let { return Path.of(it) }
    val base = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
    return if (base == null) Path.of(System.getProperty("user.home"), ".goodtime-l") else Path.of(base, "Goodtime-L")
}

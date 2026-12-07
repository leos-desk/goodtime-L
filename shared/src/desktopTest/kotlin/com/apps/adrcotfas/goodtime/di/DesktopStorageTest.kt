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

import com.apps.adrcotfas.goodtime.bl.TimeProvider
import com.apps.adrcotfas.goodtime.data.local.LocalDataRepository
import com.apps.adrcotfas.goodtime.data.model.Label
import com.apps.adrcotfas.goodtime.data.model.PauseInterval
import com.apps.adrcotfas.goodtime.data.model.Session
import com.apps.adrcotfas.goodtime.data.model.SessionTiming
import com.apps.adrcotfas.goodtime.data.settings.DesktopWindowSettings
import com.apps.adrcotfas.goodtime.data.settings.SettingsRepository
import com.apps.adrcotfas.goodtime.data.settings.ThemePreference
import com.apps.adrcotfas.goodtime.data.settings.UltraMiniStyle
import com.apps.adrcotfas.goodtime.data.settings.updateUiSettings
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.koin.core.Koin
import org.koin.core.qualifier.named
import org.koin.dsl.koinApplication

class DesktopStorageTest {
    @Test
    fun opensExistingDatabaseAndSettingsAfterRestart() = runBlocking {
        val directory = createTempDirectory("goodtime-room-")
        try {
            val timing = SessionTiming(1_700_000_000_000, listOf(PauseInterval(60_000, 120_000)))
            val session = Session.create(
                timestamp = timing.start + 1_560_000,
                duration = 25,
                interruptions = 1,
                label = Label.DEFAULT_LABEL_NAME,
                isWork = true,
                notes = "desktop persistence check",
                timing = timing,
            )
            val savedId = withDesktopStorage(directory) { koin ->
                val settings = koin.get<SettingsRepository>()
                val sessions = koin.get<LocalDataRepository>()
                settings.settings.first { it.timeProfilesInitialized }
                settings.updateUiSettings { it.copy(themePreference = ThemePreference.LIGHT) }
                koin.get<DesktopWindowSettings>().update { it.copy(ultraMiniStyle = UltraMiniStyle.Transparent) }
                sessions.insertSession(session)
            }
            assertTrue(savedId > 0)

            withDesktopStorage(directory) { koin ->
                val sessions = koin.get<LocalDataRepository>().selectAllSessions().first()
                assertEquals(listOf(session.copy(id = savedId)), sessions)
                val settings = koin.get<SettingsRepository>().settings.first()
                assertEquals(ThemePreference.LIGHT, settings.uiSettings.themePreference)
                assertTrue(settings.timeProfilesInitialized)
                assertEquals(
                    UltraMiniStyle.Transparent,
                    koin.get<DesktopWindowSettings>().settings.first().ultraMiniStyle,
                )

                val clock = koin.get<TimeProvider>()
                val elapsed = clock.elapsedRealtime()
                assertTrue(clock.elapsedRealtime() >= elapsed)
            }
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    private suspend fun <T> withDesktopStorage(directory: Path, block: suspend (Koin) -> T): T {
        val app = koinApplication {
            modules(coroutineScopeModule, coreModule(isDebug = false), desktopPlatformModule { directory })
        }
        val koin = app.koin
        try {
            return withTimeout(15_000) { block(koin) }
        } finally {
            koin.get<CoroutineScope>(named(IO_SCOPE)).coroutineContext.job.cancelAndJoin()
            koin.get<CoroutineScope>(named(DESKTOP_SETTINGS_SCOPE)).coroutineContext.job.cancelAndJoin()
            app.close()
        }
    }
}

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

package com.apps.adrcotfas.goodtime.data.local

import com.apps.adrcotfas.goodtime.data.model.Label
import com.apps.adrcotfas.goodtime.data.model.Session
import com.apps.adrcotfas.goodtime.data.model.TimerProfile
import com.apps.adrcotfas.goodtime.data.model.toLocal
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteIfExists
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopManagementStorageTest {
    @Test
    fun profileEditAndRenameRetainReferencesAndDeleteFallsBackToDefault() = runTest {
        val directory = createTempDirectory("goodtime-profile-test-")
        val path = directory.resolve("live.db")
        val holder = DatabaseHolder(desktopDatabaseBuilder(path))
        try {
            val database = holder.current
            val profile = TimerProfile(name = "50/10", workDuration = 50, breakDuration = 10)
            val default = TimerProfile(name = "25/5")
            database.labelsDao().insert(Label.defaultLabel().toLocal())
            holder.saveDesktopProfile(null, default, makeDefault = true)
            holder.saveDesktopProfile(null, profile, makeDefault = false)
            database.labelsDao().insert(Label("Reading", useDefaultTimeProfile = false, timerProfile = profile).toLocal())
            val profileSyncId = requireNotNull(database.timerProfileDao().selectByName("50/10").first()?.syncId)

            val edited = profile.copy(name = "Morning", isCountdown = false, workBreakRatio = 5)
            holder.saveDesktopProfile(profile.name, edited, makeDefault = true)
            assertNull(database.timerProfileDao().selectByName("50/10").first())
            assertEquals(edited.toLocal().copy(syncId = profileSyncId), database.timerProfileDao().selectByName("Morning").first())
            assertEquals("Morning", database.labelsDao().selectByName("Reading").first()?.timerProfileName)
            assertEquals("Morning", database.labelsDao().selectByName(Label.DEFAULT_LABEL_NAME).first()?.timerProfileName)

            database.timerProfileDao().setDefaultLabelProfileName("25/5")
            holder.current.timerProfileDao().deleteAndUseDefault("Morning")
            val reading = requireNotNull(database.labelsDao().selectByName("Reading").first())
            assertTrue(reading.useDefaultTimeProfile)
            assertNull(reading.timerProfileName)
            assertEquals("25/5", database.labelsDao().selectByName(Label.DEFAULT_LABEL_NAME).first()?.timerProfileName)
        } finally {
            holder.current.close()
            Files.list(directory).use { entries -> entries.forEach { it.deleteIfExists() } }
            directory.deleteIfExists()
        }
    }

    @Test
    fun backupIsStandaloneAndValidationLeavesTheSourceUnchanged() = runTest {
        val directory = createTempDirectory("goodtime-backup-test-")
        val path = directory.resolve("live.db")
        val snapshot = directory.resolve("snapshot.db")
        val holder = DatabaseHolder(desktopDatabaseBuilder(path))
        try {
            val labels = holder.current.labelsDao()
            labels.insert(Label.defaultLabel().toLocal())
            labels.insert(Label("Saved").toLocal())
            holder.snapshotDesktopDatabase(snapshot)
            assertFalse(Files.exists(directory.resolve("snapshot.db-wal")))
            labels.insert(Label("Later").toLocal())

            validateDesktopBackup(snapshot)
            val restored = DatabaseHolder(desktopDatabaseBuilder(snapshot))
            try {
                assertEquals(listOf(Label.DEFAULT_LABEL_NAME, "Saved"), restored.current.labelsDao().selectAll().first().map { it.name })
                assertNull(restored.current.labelsDao().selectByName("Later").first())
            } finally {
                restored.current.close()
            }
        } finally {
            holder.current.close()
            Files.list(directory).use { entries -> entries.forEach { it.deleteIfExists() } }
            directory.deleteIfExists()
        }
    }
}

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

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.execSQL
import androidx.test.platform.app.InstrumentationRegistry
import com.apps.adrcotfas.goodtime.data.local.migrations.MIGRATIONS
import com.apps.adrcotfas.goodtime.data.local.migrations.MIGRATION_6_7
import com.apps.adrcotfas.goodtime.data.local.migrations.MIGRATION_7_8
import com.apps.adrcotfas.goodtime.data.local.migrations.MIGRATION_8_9
import com.apps.adrcotfas.goodtime.data.local.migrations.MIGRATION_9_10
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProductivityDatabaseTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @get:Rule
    val helper = MigrationTestHelper(
        instrumentation,
        File(instrumentation.targetContext.cacheDir, "migration-test"),
        getDatabaseDriver(),
        ProductivityDatabase::class,
        ProductivityDatabaseConstructor::initialize,
        emptyList(),
    )

    @Test
    @Throws(IOException::class)
    fun migrate6To7() {
        helper.createDatabase(6).apply {
            execSQL("INSERT INTO Label (title, colorId, `order`, archived) VALUES ('Work', 1, 1, 0)")
            execSQL("INSERT INTO Label (title, colorId, `order`, archived) VALUES ('Personal', 2, 2, 0)")

            execSQL("INSERT INTO Session (timestamp, duration, label, archived) VALUES (1627849200000, 25, 'Work', 0)")
            execSQL("INSERT INTO Session (timestamp, duration, label, archived) VALUES (1627852800000, 30, 'Personal', 0)")

            close()
        }
        helper.runMigrationsAndValidate(7, listOf(MIGRATION_6_7))
    }

    @Test
    @Throws(IOException::class)
    fun migrate7To8_remapsLegacyColorIndex() {
        helper.createDatabase(7).apply {
            execSQL(
                "INSERT INTO localLabel (name, colorIndex, orderIndex, useDefaultTimeProfile, isArchived) " +
                    "VALUES ('Legacy', 42, 1, 1, 0)",
            )
            execSQL(
                "INSERT INTO localLabel (name, colorIndex, orderIndex, useDefaultTimeProfile, isArchived) " +
                    "VALUES ('Kept', 7, 2, 1, 0)",
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(8, listOf(MIGRATION_7_8))
        db.prepare("SELECT colorIndex FROM localLabel WHERE name = 'Legacy'").use {
            assertTrue(it.step())
            assertEquals(24, it.getInt(0))
        }
        db.prepare("SELECT colorIndex FROM localLabel WHERE name = 'Kept'").use {
            assertTrue(it.step())
            assertEquals(7, it.getInt(0))
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate8To9_introducesTimerProfilesAndKeepsLabels() {
        helper.createDatabase(8).apply {
            execSQL(
                "INSERT INTO localLabel (name, colorIndex, orderIndex, useDefaultTimeProfile, " +
                    "isCountdown, workDuration, isBreakEnabled, breakDuration, isLongBreakEnabled, " +
                    "longBreakDuration, sessionsBeforeLongBreak, workBreakRatio, isArchived) " +
                    "VALUES ('Study', 5, 1, 0, 1, 45, 1, 10, 1, 20, 3, 3, 0)",
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(9, listOf(MIGRATION_8_9))
        // custom label data is carried over
        db
            .prepare(
                "SELECT colorIndex, workDuration, breakDuration, sessionsBeforeLongBreak " +
                    "FROM localLabel WHERE name = 'Study'",
            ).use {
                assertTrue(it.step())
                assertEquals(5, it.getInt(0))
                assertEquals(45, it.getInt(1))
                assertEquals(10, it.getInt(2))
                assertEquals(3, it.getInt(3))
            }
        // the four default timer profiles are seeded
        db.prepare("SELECT COUNT(*) FROM localTimerProfile").use {
            assertTrue(it.step())
            assertEquals(4, it.getInt(0))
        }
    }

    @Test
    fun migrate9To10_keepsSessionsWithUnknownPausePositions() {
        helper.createDatabase(9).use { db ->
            db.execSQL("INSERT INTO localLabel (name, timerProfileName) VALUES ('Study', NULL)")
            db.execSQL(
                "INSERT INTO localSession (timestamp, duration, interruptions, labelName) " +
                    "VALUES (1627849200000, 25, 5, 'Study')",
            )
        }

        helper.runMigrationsAndValidate(10, listOf(MIGRATION_9_10)).use { db ->
            db.prepare("SELECT duration, interruptions, timingJson FROM localSession").use {
                assertTrue(it.step())
                assertEquals(25, it.getInt(0))
                assertEquals(5, it.getInt(1))
                assertTrue(it.isNull(2))
            }
        }
    }

    @Test
    fun migrate6To11_preservesArchivedDuplicateAndLegacyTimerProfile() = checkSyncMigration(6)

    @Test
    fun migrate7To11_preservesArchivedHistory() = checkSyncMigration(7)

    @Test
    fun migrate8To11_preservesSessionRowsAcrossProfileSchemaChange() = checkSyncMigration(8)

    @Test
    fun migrate9To11_preservesUnknownPausePositionsAndCustomProfile() = checkSyncMigration(9)

    @Test
    fun migrate10To11_preservesKnownPausesAndLocalForeignKeys() = checkSyncMigration(10)

    private fun checkSyncMigration(version: Int) {
        helper.createDatabase(version).use { it.seedLegacyDatabase(version) }
        helper.runMigrationsAndValidate(11, MIGRATIONS.toList()).use { it.assertMigratedLegacyDatabase(version) }
    }

}

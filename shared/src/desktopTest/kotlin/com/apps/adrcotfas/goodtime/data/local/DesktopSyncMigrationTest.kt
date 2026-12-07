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

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import co.touchlab.kermit.Logger
import com.apps.adrcotfas.goodtime.backup.BackupFileManager
import com.apps.adrcotfas.goodtime.backup.BackupPromptResult
import com.apps.adrcotfas.goodtime.backup.BackupPrompter
import com.apps.adrcotfas.goodtime.backup.BackupType
import com.apps.adrcotfas.goodtime.data.model.TimerProfile
import com.apps.adrcotfas.goodtime.data.model.toLocal
import com.apps.adrcotfas.goodtime.fakes.FakeSettingsRepository
import com.apps.adrcotfas.goodtime.fakes.FakeTimeProvider
import com.apps.adrcotfas.goodtime.data.model.Label
import com.apps.adrcotfas.goodtime.data.sync.SyncStore
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okio.FileSystem

class DesktopSyncMigrationTest {
    @Test
    fun productionRoomUpgradesExportedSchemasAndKeepsIdentityAfterReopen() = runBlocking {
        val directory = createTempDirectory("w6-migrations-")
        try {
            for (version in 6..10) {
                val path = directory.resolve("version-$version")
                getDatabaseDriver().open(path.toString()).use {
                    it.createFromExport(version)
                    it.seedLegacyDatabase(version)
                }
                val builder = { getRoomDatabase(desktopDatabaseBuilder(path), getDatabaseDriver()) }
                val (stream, identity) = builder().useRoom { room ->
                    val row = room.sessionsDao().selectById(42).first()
                    getDatabaseDriver().open(path.toString()).use { it.assertMigratedLegacyDatabase(version) }
                    val new = room.sessionsDao().insert(row.copy(id = 0, syncId = null))
                    assertTrue(new > 100)
                    SyncStore { room }.streamId() to row.syncId
                }
                builder().useRoom { room ->
                    assertEquals(identity, room.sessionsDao().selectById(42).first().syncId)
                    assertEquals(stream, SyncStore { room }.streamId())
                }
            }
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    @Test
    fun restoresLegacyBackupAndResetsSyncEraStreamWithoutReassigningEntities() = runBlocking {
        val directory = createTempDirectory("w6-restore-")
        val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val restored = directory.resolve("restored.db")
        val holder = DatabaseHolder(desktopDatabaseBuilder(restored))
        try {
            val oldBackup = directory.resolve("legacy.gtb")
            val newBackup = directory.resolve("snapshot.gtb")
            val remote = directory.resolve("remote.db")
            val peer = "b".repeat(32)
            getDatabaseDriver().open(oldBackup.toString()).use {
                it.createFromExport(10)
                it.seedLegacyDatabase(10)
            }
            val db = holder.current
            db.timerProfileDao().insert(TimerProfile(name = LocalTimerProfile.DEFAULT_PROFILE_NAME).toLocal())
            val repository = LocalDataRepositoryImpl(
                db.sessionsDao(), db.labelsDao(), db.timerProfileDao(), FakeSettingsRepository(), io,
            )
            repository.selectDefaultLabel().first { it != null }

            val backups = BackupFileManager(
                FileSystem.SYSTEM, restored.toString(), directory.toString(), holder, FakeTimeProvider(),
                object : BackupPrompter {
                    override suspend fun promptUserForBackup(
                        backupType: BackupType,
                        fileToSharePath: okio.Path,
                        callback: suspend (BackupPromptResult) -> Unit,
                    ) {
                        error("No file dialog expected")
                    }

                    override suspend fun promptUserForRestore(
                        importedFilePath: String,
                        callback: suspend (BackupPromptResult) -> Unit,
                    ) {
                        error("No file dialog expected")
                    }
                },
                repository, Logger, { path -> validateDesktopBackup(Path.of(path)) },
            )
            val sync = SyncStore(holder)
            assertEquals(BackupPromptResult.SUCCESS, backups.restoreFromFile(oldBackup.toString()))
            val firstStream = sync.streamId()
            val malformed = directory.resolve("malformed.gtb")
            getDatabaseDriver().open(malformed.toString()).use {
                it.execSQL("CREATE TABLE unrelated (id INTEGER PRIMARY KEY)")
                it.execSQL("PRAGMA user_version = 10")
            }
            assertEquals(BackupPromptResult.FAILED, backups.restoreFromFile(malformed.toString()))
            assertEquals(firstStream, sync.streamId())
            assertEquals("legacy notes", holder.current.sessionsDao().selectById(42).first().notes)

            val separatelyRestored = directory.resolve("separate.db")
            Files.copy(oldBackup, separatelyRestored)
            validateDesktopBackup(separatelyRestored)
            getRoomDatabase(desktopDatabaseBuilder(separatelyRestored), getDatabaseDriver()).useRoom { duplicate ->
                assertEquals(
                    holder.current.sessionsDao().selectById(42).first().syncId,
                    duplicate.sessionsDao().selectById(42).first().syncId,
                )
                val source = SyncStore { duplicate }
                sync.merge(source.changesFor(firstStream))
                assertEquals(
                    duplicate.sessionsDao().selectAll().first().map { it.syncId }.toSet(),
                    holder.current.sessionsDao().selectAll().first().map { it.syncId }.toSet(),
                )
                assertEquals(duplicate.sessionsDao().selectAll().first().size, holder.current.sessionsDao().selectAll().first().size)
            }

            val session = holder.current.sessionsDao().selectById(42).first()
            assertEquals("legacy notes", session.notes)
            val id = requireNotNull(session.syncId)
            val outbound = sync.changesFor(peer)
            sync.acknowledge(peer, firstStream, outbound.changes.last().sequence)
            assertTrue(sync.changesFor(peer).changes.isEmpty())
            backups.checkpointDatabase()
            Files.copy(restored, newBackup)

            assertEquals(BackupPromptResult.SUCCESS, backups.restoreFromFile(newBackup.toString()))
            assertNotEquals(firstStream, sync.streamId())
            assertEquals(session, holder.current.sessionsDao().selectById(42).first())
            val replay = sync.changesFor(peer)
            getRoomDatabase(desktopDatabaseBuilder(remote), getDatabaseDriver()).useRoom { recipient ->
                SyncStore { recipient }.merge(replay)
                assertEquals("legacy notes", recipient.syncDao().session(id)?.notes)
                assertEquals(Label.DEFAULT_LABEL_NAME, recipient.syncDao().labelByName(Label.DEFAULT_LABEL_NAME)?.name)
            }
        } finally {
            io.cancel()
            holder.current.close()
            directory.toFile().deleteRecursively()
        }
    }

    @Test
    fun unknownSchemaFailsWithoutErasingTheFile() = runBlocking {
        val directory = createTempDirectory("w6-unsupported-")
        try {
            val path = directory.resolve("unsupported.db")
            getDatabaseDriver().open(path.toString()).use {
                it.execSQL("CREATE TABLE preserved (value TEXT)")
                it.execSQL("INSERT INTO preserved VALUES ('keep')")
                it.execSQL("PRAGMA user_version = 999")
            }
            assertFails {
                getRoomDatabase(desktopDatabaseBuilder(path), getDatabaseDriver()).useRoom {
                    it.labelsDao().selectAll().first()
                }
            }
            getDatabaseDriver().open(path.toString()).use { db ->
                db.prepare("SELECT value FROM preserved").use {
                    assertTrue(it.step())
                    assertEquals("keep", it.getText(0))
                }
            }
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    private fun SQLiteConnection.createFromExport(version: Int) {
        val path = Path.of("schemas/com.apps.adrcotfas.goodtime.data.local.ProductivityDatabase/$version.json")
        val schema = Json.parseToJsonElement(Files.readString(path)).jsonObject.getValue("database").jsonObject
        for (entity in schema.getValue("entities").jsonArray) {
            val table = entity.jsonObject
            val name = table.getValue("tableName").jsonPrimitive.content
            execSQL(table.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", name))
            for (index in table["indices"]?.jsonArray.orEmpty()) {
                execSQL(index.jsonObject.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", name))
            }
        }
        for (sql in schema.getValue("setupQueries").jsonArray) execSQL(sql.jsonPrimitive.content)
        execSQL("PRAGMA user_version = $version")
        execSQL("PRAGMA foreign_keys = ON")
    }
}

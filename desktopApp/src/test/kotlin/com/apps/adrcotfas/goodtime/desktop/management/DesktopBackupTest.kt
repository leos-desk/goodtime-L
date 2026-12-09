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

package com.apps.adrcotfas.goodtime.desktop.management

import com.apps.adrcotfas.goodtime.backup.BackupPromptResult
import com.apps.adrcotfas.goodtime.backup.BackupType
import com.apps.adrcotfas.goodtime.bl.EventListener
import com.apps.adrcotfas.goodtime.data.local.DatabaseHolder
import com.apps.adrcotfas.goodtime.data.local.getDatabaseDriver
import com.apps.adrcotfas.goodtime.data.local.saveDesktopProfile
import com.apps.adrcotfas.goodtime.data.model.Label
import com.apps.adrcotfas.goodtime.data.model.PauseInterval
import com.apps.adrcotfas.goodtime.data.model.Session
import com.apps.adrcotfas.goodtime.data.model.SessionTiming
import com.apps.adrcotfas.goodtime.data.model.TimerProfile
import com.apps.adrcotfas.goodtime.data.settings.updateBackupSettings
import com.apps.adrcotfas.goodtime.desktop.DesktopServices
import com.apps.adrcotfas.goodtime.desktop.desktopDefaults
import com.apps.adrcotfas.goodtime.di.IO_SCOPE
import com.apps.adrcotfas.goodtime.di.coreModule
import com.apps.adrcotfas.goodtime.di.coroutineScopeModule
import com.apps.adrcotfas.goodtime.di.platformModule
import com.apps.adrcotfas.goodtime.di.timerManagerModule
import java.nio.file.Files
import java.nio.file.Path
import java.util.Comparator
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.koin.core.qualifier.named
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteIfExists
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopBackupTest {
    @Test
    fun liveHomeLabelListReceivesEveryActiveLabelAfterRestore() = runBlocking {
        val directory = createTempDirectory("goodtime-desktop-label-restore-")
        val snapshot = directory.resolve("backup.db")
        val defaultName = Label.DEFAULT_LABEL_NAME
        val names = (1L..12L).map { "导入标签 $it" }
        try {
            withApp(directory.resolve("source")) { services, backup ->
                val repo = services.localData
                withTimeout(10_000) { repo.selectDefaultLabel().first { it != null } }
                names.forEachIndexed { index, name ->
                    repo.insertLabel(Label(name, orderIndex = index + 1L))
                }
                repo.insertLabel(Label("已归档标签", orderIndex = 13L, isArchived = true))
                assertEquals(BackupPromptResult.SUCCESS, backup.export(BackupType.DB, snapshot))
            }
            withApp(directory.resolve("target")) { services, backup ->
                val beforeRestore = CompletableDeferred<Unit>()
                val restoredLabels = async {
                    withTimeout(10_000) {
                        services.localData.selectLabelsByArchived(false).first { labels ->
                            val currentNames = labels.map(Label::name)
                            if (currentNames == listOf(defaultName)) beforeRestore.complete(Unit)
                            currentNames.size > 1
                        }
                    }
                }
                withTimeout(10_000) { beforeRestore.await() }
                assertEquals(BackupPromptResult.SUCCESS, backup.restore(snapshot))
                assertEquals(listOf(defaultName) + names, restoredLabels.await().map(Label::name))
            }
        } finally {
            Files.walk(directory).use { paths -> paths.sorted(Comparator.reverseOrder()).forEach { it.deleteIfExists() } }
        }
    }

    @Test
    fun exportModifyRestoreAndReopen() = runBlocking {
        val directory = createTempDirectory("goodtime-desktop-backup-")
        val data = directory.resolve("live")
        val snapshot = directory.resolve("backup.db")
        val csv = directory.resolve("records.csv")
        val json = directory.resolve("records.json")
        val note = "comma, \"quoted\"\nsecond line"
        val timing = SessionTiming(1_800_000L, listOf(PauseInterval(2_000L, 42_000L)))
        var original = Session.default()
        try {
            withApp(data) { services, backup ->
                val repo = services.localData
                withTimeout(10_000) { repo.selectDefaultLabel().first { it != null } }
                repo.insertLabel(Label("Reading"))
                val record = Session.create(3_600_000L, 29L, 1L, "Reading", true, note, timing)
                original = record.copy(id = repo.insertSession(record))

                assertEquals(BackupPromptResult.SUCCESS, backup.export(BackupType.DB, snapshot))
                assertEquals(BackupPromptResult.SUCCESS, backup.export(BackupType.CSV, csv))
                assertEquals(BackupPromptResult.SUCCESS, backup.export(BackupType.JSON, json))
                assertTrue(Files.readString(csv).contains("\"comma, \"\"quoted\"\"\nsecond line\""))
                val jsonRecord = Json.parseToJsonElement(Files.readString(json)).jsonArray.single().jsonObject
                assertEquals(note, jsonRecord.getValue("notes").jsonPrimitive.content)

                repo.updateSession(original.id, original.copy(notes = "changed"))
                assertEquals("changed", repo.selectAllSessions().first().single().notes)
                assertEquals(BackupPromptResult.SUCCESS, backup.restore(snapshot))
                assertEquals(original, repo.selectAllSessions().first().single())
                assertEquals("Reading", repo.selectLabelByName("Reading").first()?.name)

                val invalid = directory.resolve("invalid.db")
                Files.writeString(invalid, "not a SQLite database")
                assertEquals(BackupPromptResult.FAILED, backup.restore(invalid))
                assertEquals(original, repo.selectAllSessions().first().single())

                val defaults = services.settings.settings.first().backupSettings
                assertTrue(defaults.autoBackupEnabled)
                withTimeout(10_000) { services.settings.settings.first { it.backupSettings.localLastBackupTimestamp > 0 } }
                assertEquals(1L, backupCount(data.resolve("Backups")))
                val automatic = directory.resolve("automatic")
                services.settings.updateBackupSettings { it.copy(path = automatic.toString()) }
                withTimeout(10_000) {
                    while (backupCount(automatic) == 0L) delay(25)
                }
                assertEquals(1L, backupCount(automatic))
                assertFalse(Files.exists(snapshot.resolveSibling("backup.db-wal")))
            }
            withApp(data) { services, _ ->
                assertEquals(original, services.localData.selectAllSessions().first().single())
                assertTrue(services.settings.settings.first().backupSettings.autoBackupEnabled)
            }
        } finally {
            Files.walk(directory).use { paths -> paths.sorted(Comparator.reverseOrder()).forEach { it.deleteIfExists() } }
        }
    }

    @Test
    fun legacyBackupMigratesBeforeRestoreAndKeepsItsOriginalSchema() = runBlocking {
        val directory = createTempDirectory("goodtime-desktop-legacy-")
        val data = directory.resolve("live")
        val legacy = directory.resolve("android-schema9.db")
        try {
            val schema = Path.of("../shared/schemas/com.apps.adrcotfas.goodtime.data.local.ProductivityDatabase/9.json")
            val definition = Json.parseToJsonElement(Files.readString(schema)).jsonObject.getValue("database").jsonObject
            val driver = getDatabaseDriver()
            driver.open(legacy.toString()).use { connection ->
                fun sql(value: String) { connection.prepare(value).use { it.step() } }
                definition.getValue("entities").jsonArray.forEach { item ->
                    val entity = item.jsonObject
                    val table = entity.getValue("tableName").jsonPrimitive.content
                    val commands = listOf(entity.getValue("createSql")) +
                        entity["indices"]?.jsonArray.orEmpty().map { it.jsonObject.getValue("createSql") }
                    commands.forEach { sql(it.jsonPrimitive.content.replace("${'$'}{TABLE_NAME}", table)) }
                }
                definition.getValue("setupQueries").jsonArray.forEach { sql(it.jsonPrimitive.content) }
                sql("PRAGMA user_version = 9")
                sql("INSERT INTO localTimerProfile (name) VALUES ('25/5')")
                sql("INSERT INTO localLabel (name) VALUES ('PRODUCTIVITY_DEFAULT_LABEL'), ('旧标签')")
                sql("INSERT INTO localSession (timestamp, duration, labelName, notes) VALUES (1200000, 15, '旧标签', '旧版记录')")
            }
            withApp(data) { services, backup ->
                withTimeout(10_000) { services.localData.selectDefaultLabel().first { it != null } }
                assertEquals(BackupPromptResult.SUCCESS, backup.restore(legacy))
                val record = services.localData.selectAllSessions().first().single()
                assertEquals("旧标签", record.label)
                assertEquals("旧版记录", record.notes)
                assertNull(record.timing)
            }
            driver.open(legacy.toString()).use { connection ->
                connection.prepare("PRAGMA user_version").use { query ->
                    assertTrue(query.step())
                    assertEquals(9, query.getInt(0))
                }
            }
            withApp(data) { services, _ ->
                assertEquals("旧版记录", services.localData.selectAllSessions().first().single().notes)
            }
        } finally {
            Files.walk(directory).use { paths -> paths.sorted(Comparator.reverseOrder()).forEach { it.deleteIfExists() } }
        }
    }

    @Test
    fun sqlDelightBackupWithNullableNotesAndStaleArchivedReferencesRestoresWithoutLosingSessions() = runBlocking {
        val directory = createTempDirectory("goodtime-sqldelight-restore-")
        try {
            for (version in listOf(7, 0)) {
                val legacy = directory.resolve("legacy-$version.db")
                val original = getDatabaseDriver()
                original.open(legacy.toString()).use { connection ->
                    fun sql(value: String) { connection.prepare(value).use { it.step() } }
                    sql("""
                        CREATE TABLE localLabel (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            name TEXT UNIQUE NOT NULL DEFAULT 'PRODUCTIVITY_DEFAULT_LABEL',
                            colorIndex INTEGER NOT NULL, orderIndex INTEGER NOT NULL,
                            useDefaultTimeProfile INTEGER NOT NULL DEFAULT 1,
                            isCountdown INTEGER NOT NULL DEFAULT 1, workDuration INTEGER NOT NULL DEFAULT 25,
                            isBreakEnabled INTEGER NOT NULL DEFAULT 1, breakDuration INTEGER NOT NULL DEFAULT 5,
                            isLongBreakEnabled INTEGER NOT NULL DEFAULT 0, longBreakDuration INTEGER NOT NULL DEFAULT 15,
                            sessionsBeforeLongBreak INTEGER NOT NULL DEFAULT 4, workBreakRatio INTEGER NOT NULL DEFAULT 3,
                            isArchived INTEGER NOT NULL DEFAULT 0, UNIQUE(name, isArchived)
                        )
                    """.trimIndent())
                    sql("""
                        CREATE TABLE localSession (
                            id INTEGER PRIMARY KEY AUTOINCREMENT, timestamp INTEGER NOT NULL, duration INTEGER NOT NULL,
                            interruptions INTEGER NOT NULL, labelName TEXT NOT NULL DEFAULT 'PRODUCTIVITY_DEFAULT_LABEL',
                            notes TEXT DEFAULT NULL, isWork INTEGER NOT NULL DEFAULT 1, isArchived INTEGER NOT NULL DEFAULT 0,
                            FOREIGN KEY(labelName, isArchived) REFERENCES localLabel(name, isArchived)
                                 ON UPDATE CASCADE ON DELETE SET DEFAULT
                        )
                    """.trimIndent())
                    sql("PRAGMA user_version = $version")
                    sql("INSERT INTO localLabel (name,colorIndex,orderIndex) VALUES ('Reading',3,1), ('PRODUCTIVITY_DEFAULT_LABEL',24,2)")
                    sql("INSERT INTO localSession VALUES (31,1200000,13,2,'Reading',NULL,1,0)")
                    sql("INSERT INTO localSession VALUES (32,1800000,17,1,'Reading','archived original',1,1)")
                    sql("INSERT INTO localSession VALUES (33,2400000,21,0,'Missing label','original note',1,0)")
                }
                val originalBytes = Files.readAllBytes(legacy)
                withApp(directory.resolve("work-$version")) { services, backup ->
                    withTimeout(10_000) { services.localData.selectDefaultLabel().first { it != null } }
                    assertEquals(BackupPromptResult.SUCCESS, backup.restore(legacy))
                    val store = services.localData
                    val records = store.selectAllSessions().first().associateBy { it.id }
                    assertEquals(setOf(31L, 32L, 33L), records.keys)
                    assertEquals("", records.getValue(31L).notes)
                    assertEquals(2L, records.getValue(31L).interruptions)
                    assertEquals("archived original", records.getValue(32L).notes)
                    assertTrue(records.getValue(32L).isArchived)
                    assertEquals(true, store.selectLabelByName(records.getValue(32L).label).first()?.isArchived)
                    assertEquals("Missing label", records.getValue(33L).label)
                    assertEquals("original note", records.getValue(33L).notes)
                }
                assertTrue(originalBytes.contentEquals(Files.readAllBytes(legacy)))
            }
        } finally {
            Files.walk(directory).use { paths -> paths.sorted(Comparator.reverseOrder()).forEach { it.deleteIfExists() } }
        }
    }

    @Test
    fun namedCountupProfileReachesTheSharedTimerThroughLabelBinding() = runBlocking {
        val directory = createTempDirectory("goodtime-desktop-timer-")
        try {
            withApp(directory) { services, _ ->
                val repo = services.localData
                withTimeout(10_000) { repo.selectDefaultLabel().first { it != null } }
                val profile = TimerProfile(name = "Budget", isCountdown = false, workBreakRatio = 5)
                val holder = services.koin.get<DatabaseHolder>()
                holder.saveDesktopProfile(null, profile, makeDefault = false)
                repo.insertLabel(Label("Reading", useDefaultTimeProfile = false, timerProfile = profile))
                services.settings.update { it.copy(labelName = "Reading") }
                val timer = services.timer
                val ready = withTimeout(10_000) {
                    timer.timerData.first { it.isReady && it.getTimerProfile().name == profile.name }
                }
                assertEquals(profile, ready.getTimerProfile())
                assertFalse(ready.isCurrentSessionCountdown())

                val revised = profile.copy(name = "Budget revised", workBreakRatio = 4)
                holder.saveDesktopProfile(profile.name, revised, makeDefault = false)
                val current = withTimeout(10_000) { timer.timerData.first { it.getTimerProfile() == revised } }
                assertEquals("Reading", current.getLabelName())
                assertEquals(4, current.getTimerProfile().workBreakRatio)
            }
        } finally {
            Files.walk(directory).use { paths -> paths.sorted(Comparator.reverseOrder()).forEach { it.deleteIfExists() } }
        }
    }

    private fun backupCount(folder: Path): Long =
        if (Files.isDirectory(folder)) Files.list(folder).use { entries ->
            entries.filter { it.toString().endsWith(".db") }.count()
        } else 0L

    private suspend fun withApp(path: Path, run: suspend (DesktopServices, DesktopBackup) -> Unit) {
        val property = "goodtime.desktop.dataDir"
        val previous = System.setProperty(property, path.toString())
        val app = koinApplication {
            modules(
                coroutineScopeModule, coreModule(false, desktopDefaults), platformModule, desktopManagementModule,
                timerManagerModule, module { single<List<EventListener>> { emptyList() } },
            )
        }
        try {
            val backup = app.koin.get<DesktopBackup>()
            backup.start()
            run(DesktopServices(app.koin), backup)
        } finally {
            app.koin.get<CoroutineScope>(named(IO_SCOPE)).coroutineContext.job.cancelAndJoin()
            app.close()
            if (previous == null) System.clearProperty(property) else System.setProperty(property, previous)
        }
    }
}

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
package com.apps.adrcotfas.goodtime.backup

import co.touchlab.kermit.Logger
import com.apps.adrcotfas.goodtime.bl.TimeProvider
import com.apps.adrcotfas.goodtime.bl.TimeUtils.formatForBackupFileName
import com.apps.adrcotfas.goodtime.bl.TimeUtils.formatToIso8601
import com.apps.adrcotfas.goodtime.data.local.DatabaseHolder
import com.apps.adrcotfas.goodtime.data.local.LocalDataRepository
import com.apps.adrcotfas.goodtime.data.model.Label
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import kotlin.uuid.Uuid
import okio.buffer
import okio.use

fun interface StagedBackupValidator {
    suspend fun validate(path: String)
}

class BackupFileManager(
    private val fileSystem: FileSystem,
    private val dbPath: String,
    private val filesDirPath: String,
    private val databaseHolder: DatabaseHolder,
    private val timeProvider: TimeProvider,
    private val backupPrompter: BackupPrompter,
    private val localDataRepository: LocalDataRepository,
    private val logger: Logger,
    private val stagedBackupValidator: StagedBackupValidator,
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val restoreMutex = Mutex()

    init {
        val dir = filesDirPath.toPath()
        if (!fileSystem.exists(dir)) {
            fileSystem.createDirectory(dir)
        }
    }

    suspend fun backup(onComplete: (BackupPromptResult) -> Unit) {
        try {
            val tmpFilePath = "$filesDirPath/${generateDbBackupFileName()}"
            createBackup(tmpFilePath)
            backupPrompter.promptUserForBackup(BackupType.DB, tmpFilePath.toPath()) {
                onComplete(it)
            }
        } catch (e: Exception) {
            logger.e(e) { "Backup failed" }
            onComplete(BackupPromptResult.FAILED)
        }
    }

    suspend fun exportCsv(onComplete: (BackupPromptResult) -> Unit) {
        try {
            val tmpFilePath = "$filesDirPath/${generateBackupFileName()}.csv"
            createCsvExport(tmpFilePath)
            backupPrompter.promptUserForBackup(BackupType.CSV, tmpFilePath.toPath()) {
                onComplete(it)
            }
        } catch (e: Exception) {
            logger.e(e) { "Backup failed" }
            onComplete(BackupPromptResult.FAILED)
        }
    }

    suspend fun exportJson(onComplete: (BackupPromptResult) -> Unit) {
        try {
            val tmpFilePath = "$filesDirPath/${generateBackupFileName()}.json"
            createJsonExport(tmpFilePath)
            backupPrompter.promptUserForBackup(BackupType.JSON, tmpFilePath.toPath()) {
                onComplete(it)
            }
        } catch (e: Exception) {
            logger.e(e) { "Backup failed" }
            onComplete(BackupPromptResult.FAILED)
        }
    }

    suspend fun restore(onComplete: (BackupPromptResult) -> Unit) {
        try {
            val imported = newImportPath()
            backupPrompter.promptUserForRestore(imported.toString()) { importResult ->
                try {
                    if (importResult != BackupPromptResult.SUCCESS) {
                        if (importResult == BackupPromptResult.CANCELLED) {
                            logger.i { "Restore cancelled by user" }
                        } else {
                            logger.w { "Restore import failed" }
                        }
                        onComplete(importResult)
                        return@promptUserForRestore
                    }

                    onComplete(restoreImportedFile(imported))
                } catch (e: Exception) {
                    logger.e(e) { "Restore backup failed (post-import)" }
                    onComplete(BackupPromptResult.FAILED)
                } finally {
                    withContext(NonCancellable + defaultDispatcher) { deleteImport(imported) }
                }
            }
        } catch (e: Exception) {
            logger.e(e) { "Restore backup failed" }
            onComplete(BackupPromptResult.FAILED)
        }
    }

    /**
     * Restore from a file that's already been copied to a specific location.
     * Used for cloud backup restore where file selection happens outside the normal UI flow.
     */
    suspend fun restoreFromFile(filePath: String): BackupPromptResult = withContext(defaultDispatcher) {
        val imported = newImportPath()
        try {
            fileSystem.copy(filePath.toPath(), imported)
            restoreImportedFile(imported)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.e(e) { "Failed to restore from file: $filePath" }
            BackupPromptResult.FAILED
        } finally {
            deleteImport(imported)
        }
    }

    private fun deleteImport(imported: Path) {
        try {
            fileSystem.delete(imported)
        } catch (e: Exception) {
            logger.w(e) { "Could not remove the temporary restore file" }
        }
    }

    @OptIn(kotlin.uuid.ExperimentalUuidApi::class)
    private fun newImportPath(): Path = "$filesDirPath/last-import-${Uuid.random()}".toPath()

    private suspend fun restoreImportedFile(imported: Path): BackupPromptResult = restoreMutex.withLock {
        withContext(defaultDispatcher) {
            require(isSQLite3File(imported)) { "Invalid SQLite backup header" }
            stagedBackupValidator.validate(imported.toString())
            restoreBackup(imported)
            BackupPromptResult.SUCCESS
        }
    }

    suspend fun checkpointDatabase() {
        check(databaseHolder.current.sessionsDao().checkpoint() == 0) { "Could not checkpoint the active database" }
    }

    fun generateBackupFileName(prefix: String = BackupConstants.DB_BACKUP_PREFIX): String = "${prefix}${timeProvider.now().formatForBackupFileName()}"

    fun generateDbBackupFileName(prefix: String = BackupConstants.DB_BACKUP_PREFIX): String = generateBackupFileName(prefix) + BackupConstants.DB_BACKUP_EXTENSION

    private suspend fun createBackup(tmpFilePath: String) {
        withContext(defaultDispatcher) {
            checkpointDatabase()
            fileSystem.copy(dbPath.toPath(), tmpFilePath.toPath())
        }
    }

    private suspend fun createCsvExport(tmpFilePath: String) {
        withContext(defaultDispatcher) {
            fileSystem.sink(tmpFilePath.toPath()).buffer().use { sink ->
                sink.writeUtf8("end,duration,interruptions,label,notes,is_break,is_archived\n")
                localDataRepository.selectAllSessions().first().forEach { session ->
                    val labelName =
                        if (session.label == Label.DEFAULT_LABEL_NAME) "" else session.label
                    sink.writeUtf8(
                        "${session.timestamp.formatToIso8601()}," +
                            "${session.duration}," +
                            "${session.interruptions}," +
                            "${csvField(labelName)}," +
                            "${csvField(session.notes)}," +
                            "${!session.isWork}," +
                            "${session.isArchived}\n",
                    )
                }
            }
        }
    }

    private fun csvField(value: String): String =
        if (value.any { it in ",\"\r\n" }) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else {
            value
        }

    @Serializable
    private data class SessionExportDto(
        val end: String,
        val duration: Long,
        val interruptions: Long,
        val label: String,
        val notes: String,
        val is_break: Boolean,
        val archived: Boolean,
    )

    private suspend fun createJsonExport(tmpFilePath: String) {
        withContext(defaultDispatcher) {
            val sessions =
                localDataRepository.selectAllSessions().first().map { session ->
                    val labelName =
                        if (session.label == Label.DEFAULT_LABEL_NAME) "" else session.label
                    SessionExportDto(
                        end = session.timestamp.formatToIso8601(),
                        duration = session.duration,
                        interruptions = session.interruptions,
                        label = labelName,
                        notes = session.notes,
                        is_break = !session.isWork,
                        archived = session.isArchived,
                    )
                }
            fileSystem.sink(tmpFilePath.toPath()).buffer().use { sink ->
                sink.writeUtf8(Json.encodeToString(sessions))
            }
        }
    }

    private suspend fun restoreBackup(imported: Path) = withContext(NonCancellable) {
        val dbMain = dbPath.toPath()
        val staged = "$dbPath.restore-pending".toPath()
        val rollback = "$dbPath.restore-previous".toPath()
        val sidecars = listOf("-wal", "-shm", "-journal").map { "$dbPath$it".toPath() }

        fileSystem.delete(staged)
        fileSystem.delete(rollback)
        fileSystem.copy(imported, staged)
        var keepRollback = false
        try {
            checkpointDatabase()
            databaseHolder.current.close()
            try {
                fileSystem.copy(dbMain, rollback)
                sidecars.forEach { fileSystem.delete(it) }
                fileSystem.atomicMove(staged, dbMain)
            } catch (failure: Exception) {
                localDataRepository.reopen(databaseHolder.reopen(renewStream = false))
                throw failure
            }

            try {
                val restored = databaseHolder.reopen()
                restored.sessionsDao().selectNumberOfSessionsAfter(0).first()
                localDataRepository.reopen(restored)
            } catch (failure: Exception) {
                keepRollback = true
                databaseHolder.current.close()
                sidecars.forEach { fileSystem.delete(it) }
                fileSystem.atomicMove(rollback, dbMain)
                keepRollback = false
                localDataRepository.reopen(databaseHolder.reopen(renewStream = false))
                throw failure
            }
        } finally {
            fileSystem.delete(staged)
            if (!keepRollback) fileSystem.delete(rollback)
        }
    }

    private fun isSQLite3File(filePath: Path): Boolean {
        val header = "SQLite format 3\u0000".encodeToByteArray()
        val buffer = ByteArray(header.size)
        fileSystem.source(filePath).buffer().use { source ->
            val count = source.read(buffer)
            return if (count < header.size) false else buffer.contentEquals(header)
        }
    }
}

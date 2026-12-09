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

import co.touchlab.kermit.Logger
import com.apps.adrcotfas.goodtime.backup.BackupConstants
import com.apps.adrcotfas.goodtime.backup.BackupFileManager
import com.apps.adrcotfas.goodtime.backup.BackupPromptResult
import com.apps.adrcotfas.goodtime.backup.BackupPrompter
import com.apps.adrcotfas.goodtime.backup.BackupType
import com.apps.adrcotfas.goodtime.backup.itemsToDeleteForRetention
import com.apps.adrcotfas.goodtime.data.local.DatabaseHolder
import com.apps.adrcotfas.goodtime.data.local.snapshotDesktopDatabase
import com.apps.adrcotfas.goodtime.data.local.validateDesktopBackup
import com.apps.adrcotfas.goodtime.data.model.Label
import com.apps.adrcotfas.goodtime.data.settings.BackupSettings
import com.apps.adrcotfas.goodtime.data.settings.select
import com.apps.adrcotfas.goodtime.data.settings.updateBackupSettings
import com.apps.adrcotfas.goodtime.desktop.desktopText
import com.apps.adrcotfas.goodtime.desktop.DesktopServices
import com.apps.adrcotfas.goodtime.di.DB_PATH_KEY
import com.apps.adrcotfas.goodtime.di.IO_SCOPE
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import javax.swing.JFileChooser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path as OkioPath
import org.koin.core.qualifier.named
import org.koin.dsl.module
import kotlin.io.path.name
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes

internal val desktopManagementModule = module {
    single { DesktopBackup(DesktopServices(getKoin())) }
}

internal class DesktopBackup(private val services: DesktopServices) {
    private val path = services.koin.get<Path>()
    private val databasePath = Path.of(services.koin.get<String>(named(DB_PATH_KEY)))
    private val holder = services.koin.get<DatabaseHolder>()
    private val repo = services.localData
    private val settings = services.settings
    private val scope = services.koin.get<CoroutineScope>(named(IO_SCOPE))
    private val log = Logger.withTag("DesktopBackup")
    private val lock = Mutex()
    private val autoStatus = MutableStateFlow<String?>(null)
    val automaticError = autoStatus.asStateFlow()

    fun folder(backup: BackupSettings): Path = backup.path.takeIf(String::isNotBlank)?.let(Path::of) ?: path.resolve("Backups")

    fun start() {
        scope.launch {
            var lastDestination: String? = null
            settings.select { it.backupSettings.autoBackupEnabled to it.backupSettings.path }.collectLatest { (enabled, destination) ->
                autoStatus.value = null
                if (enabled) {
                    var destinationChanged = lastDestination != null && lastDestination != destination
                    lastDestination = destination
                    while (true) {
                        val current = settings.settings.first().backupSettings
                        val age = services.timeProvider.now() - current.localLastBackupTimestamp
                        if (destinationChanged || current.localLastBackupTimestamp == 0L || age >= 1.days.inWholeMilliseconds || age < 0L) {
                            runAutomaticBackup(current)
                            destinationChanged = autoStatus.value != null
                        }
                        delay(15.minutes)
                    }
                }
            }
        }
    }

    private suspend fun runAutomaticBackup(configuration: BackupSettings) {
        try {
            lock.withLock {
                val directory = Files.createDirectories(folder(configuration))
                withStage { stage ->
                    val output = directory.resolve(manager(stage).generateDbBackupFileName(AUTOMATIC_PREFIX))
                    val snapshot = snapshot(stage.resolve("snapshot.db"))
                    publish(snapshot, output)
                    settings.updateBackupSettings {
                        if (it.autoBackupEnabled && it.path == configuration.path) {
                            it.copy(localLastBackupTimestamp = services.timeProvider.now())
                        } else it
                    }
                    val backups = Files.list(directory).use { entries ->
                        entries.filter {
                            Files.isRegularFile(it, NOFOLLOW_LINKS) &&
                                it.name.startsWith(AUTOMATIC_PREFIX) &&
                                it.name.endsWith(BackupConstants.DB_BACKUP_EXTENSION)
                        }.toList().sortedByDescending { it.name }
                    }
                    itemsToDeleteForRetention(backups).forEach { Files.deleteIfExists(it) }
                }
            }
            autoStatus.value = null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            log.e(failure) { "Automatic backup failed" }
            autoStatus.value = desktopText("自动备份失败，请检查备份位置和写入权限。")
        }
    }

    suspend fun suggestedName(type: BackupType): String = lock.withLock {
        withContext(Dispatchers.IO) {
            withStage { stage ->
                manager(stage).generateBackupFileName() + extension(type)
            }
        }
    }

    suspend fun export(type: BackupType, destination: Path): BackupPromptResult = operation { stage ->
        when (type) {
            BackupType.DB -> publish(snapshot(stage.resolve("snapshot.db")), destination)
            BackupType.CSV -> {
                var result = BackupPromptResult.FAILED
                manager(stage, DesktopBackupPrompter(destination)).exportCsv { result = it }
                check(result == BackupPromptResult.SUCCESS)
            }
            BackupType.JSON -> {
                var result = BackupPromptResult.FAILED
                manager(stage, DesktopBackupPrompter(destination)).exportJson { result = it }
                check(result == BackupPromptResult.SUCCESS)
            }
        }
    }

    suspend fun restore(source: Path): BackupPromptResult = operation { stage ->
        require(!Files.isSameFile(source, databasePath)) { "Select a saved backup" }
        check(manager(stage).restoreFromFile(source.toString()) == BackupPromptResult.SUCCESS)
        if (repo.selectLabelByName(settings.settings.first().labelName).first()?.isArchived != false) {
            settings.update { it.copy(labelName = Label.DEFAULT_LABEL_NAME) }
        }
    }

    private suspend fun operation(action: suspend (Path) -> Unit): BackupPromptResult = try {
        lock.withLock {
            withContext(Dispatchers.IO) {
                withStage(action)
            }
        }
        BackupPromptResult.SUCCESS
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        log.e(failure) { "Desktop backup operation failed" }
        BackupPromptResult.FAILED
    }

    private suspend fun <T> withStage(action: suspend (Path) -> T): T {
        val stage = Files.createTempDirectory(path, "backup-staging-")
        return try {
            action(stage)
        } finally {
            try {
                Files.list(stage).use { files -> files.forEach { file ->
                    try {
                        Files.deleteIfExists(file)
                    } catch (_: java.io.IOException) {
                        file.toFile().deleteOnExit()
                    }
                } }
                Files.deleteIfExists(stage)
            } catch (failure: java.io.IOException) {
                stage.toFile().deleteOnExit()
                log.w(failure) { "Could not clean backup staging directory" }
            }
        }
    }

    private suspend fun snapshot(destination: Path): Path {
        holder.snapshotDesktopDatabase(destination)
        return destination
    }

    private fun manager(stage: Path, prompter: BackupPrompter = DesktopBackupPrompter(null)) = BackupFileManager(
        FileSystem.SYSTEM,
        databasePath.toString(),
        stage.toString(),
        holder,
        services.timeProvider,
        prompter,
        repo,
        log,
        { file -> validateDesktopBackup(Path.of(file)) },
    )

    companion object {
        private const val AUTOMATIC_PREFIX = "Goodtime-Auto-"
        fun extension(type: BackupType): String = when (type) {
            BackupType.DB -> BackupConstants.DB_BACKUP_EXTENSION
            BackupType.CSV -> ".csv"
            BackupType.JSON -> ".json"
        }

    }
}

private class DesktopBackupPrompter(private val file: Path?) : BackupPrompter {
    override suspend fun promptUserForBackup(
        backupType: BackupType,
        fileToSharePath: OkioPath,
        callback: suspend (BackupPromptResult) -> Unit,
    ) {
        if (file == null) {
            callback(BackupPromptResult.CANCELLED)
        } else {
            publish(Path.of(fileToSharePath.toString()), file)
            callback(BackupPromptResult.SUCCESS)
        }
    }

    override suspend fun promptUserForRestore(importedFilePath: String, callback: suspend (BackupPromptResult) -> Unit) {
        if (file == null) {
            callback(BackupPromptResult.CANCELLED)
        } else {
            Files.copy(file, Path.of(importedFilePath), REPLACE_EXISTING)
            callback(BackupPromptResult.SUCCESS)
        }
    }
}

private fun publish(source: Path, destination: Path) {
    val output = destination.toAbsolutePath()
    val temporary = Files.createTempFile(output.parent, ".goodtime-", ".tmp")
    try {
        Files.copy(source, temporary, REPLACE_EXISTING)
        try {
            Files.move(temporary, output, ATOMIC_MOVE, REPLACE_EXISTING)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(temporary, output, REPLACE_EXISTING)
        }
    } finally {
        Files.deleteIfExists(temporary)
    }
}

internal object DesktopBackupDialogs {
    suspend fun folder(owner: Frame, initial: Path): Path? = withContext(Dispatchers.Swing) {
        val browser = JFileChooser(initial.toFile().takeIf(File::isDirectory) ?: initial.parent?.toFile()).apply {
            dialogTitle = desktopText("选择备份位置")
            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        }
        if (browser.showOpenDialog(owner) == JFileChooser.APPROVE_OPTION) browser.selectedFile.toPath() else null
    }

    suspend fun save(owner: Frame, suggested: String, type: BackupType): Path? =
        file(owner, desktopText("导出"), FileDialog.SAVE, suggested)?.let {
            val extension = DesktopBackup.extension(type)
            if (it.name.endsWith(extension, ignoreCase = true)) it else it.resolveSibling(it.name + extension)
        }

    suspend fun open(owner: Frame, initial: Path? = null): Path? =
        file(owner, desktopText("选择备份文件"), FileDialog.LOAD, "*.db;*.sqlite;*.sqlite3", initial)

    private suspend fun file(owner: Frame, title: String, mode: Int, suggestion: String, initial: Path? = null): Path? =
        withContext(Dispatchers.Swing) {
            // The modal dialog pumps AWT events. Open it from Swing's dispatch queue
            // after the Compose click has left its frame dispatcher.
            val dialog = FileDialog(owner, title, mode).apply {
                directory = initial?.takeIf { Files.isDirectory(it) }?.toString()
                file = suggestion
            }
            try {
                dialog.isVisible = true
                dialog.files.firstOrNull()?.toPath()
            } finally {
                dialog.dispose()
            }
        }
}

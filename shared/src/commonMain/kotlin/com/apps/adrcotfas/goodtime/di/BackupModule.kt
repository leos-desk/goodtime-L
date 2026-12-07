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

import androidx.room.RoomDatabase
import com.apps.adrcotfas.goodtime.backup.BackupFileManager
import com.apps.adrcotfas.goodtime.backup.BackupPrompter
import com.apps.adrcotfas.goodtime.backup.StagedBackupValidator
import com.apps.adrcotfas.goodtime.bl.TimeProvider
import com.apps.adrcotfas.goodtime.data.local.DatabaseHolder
import com.apps.adrcotfas.goodtime.data.local.LocalDataRepository
import com.apps.adrcotfas.goodtime.data.local.ProductivityDatabase
import com.apps.adrcotfas.goodtime.data.local.validateBackup
import okio.FileSystem
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.module

internal fun interface BackupDatabaseBuilder {
    fun builder(path: String): RoomDatabase.Builder<ProductivityDatabase>
}

val coreBackupModule: Module =
    module {
        single {
            val backupDatabase = get<BackupDatabaseBuilder>()
            StagedBackupValidator { path -> validateBackup(path, backupDatabase.builder(path)) }
        }
        single<BackupFileManager> {
            BackupFileManager(
                get<FileSystem>(),
                get<String>(named(DB_PATH_KEY)),
                get<String>(named(CACHE_DIR_PATH_KEY)),
                get<DatabaseHolder>(),
                get<TimeProvider>(),
                get<BackupPrompter>(),
                get<LocalDataRepository>(),
                getWith("BackupManager"),
                get<StagedBackupValidator>(),
            )
        }
    }

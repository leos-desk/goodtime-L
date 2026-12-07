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

import androidx.room.Transactor
import androidx.room.useWriterConnection
import com.apps.adrcotfas.goodtime.data.model.TimerProfile
import com.apps.adrcotfas.goodtime.data.model.toLocal
import java.nio.file.Path

/** Desktop edits of named profiles must preserve every existing label reference. */
suspend fun DatabaseHolder.saveDesktopProfile(original: String?, profile: TimerProfile, makeDefault: Boolean) {
    val database = current
    val name = requireNotNull(profile.name)
    database.useWriterConnection { writer ->
        writer.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
            if (original == null) {
                database.timerProfileDao().insert(profile.toLocal())
            } else {
                usePrepared(
                    """
                    UPDATE localTimerProfile SET name = ?, isCountdown = ?, workDuration = ?,
                        isBreakEnabled = ?, breakDuration = ?, isLongBreakEnabled = ?,
                        longBreakDuration = ?, sessionsBeforeLongBreak = ?, workBreakRatio = ?
                    WHERE name = ?
                    """,
                ) { statement ->
                    statement.bindText(1, name)
                    statement.bindBoolean(2, profile.isCountdown)
                    statement.bindInt(3, profile.workDuration)
                    statement.bindBoolean(4, profile.isBreakEnabled)
                    statement.bindInt(5, profile.breakDuration)
                    statement.bindBoolean(6, profile.isLongBreakEnabled)
                    statement.bindInt(7, profile.longBreakDuration)
                    statement.bindInt(8, profile.sessionsBeforeLongBreak)
                    statement.bindInt(9, profile.workBreakRatio)
                    statement.bindText(10, original)
                    statement.step()
                }
            }
            if (makeDefault) database.timerProfileDao().setDefaultLabelProfileName(name)
        }
    }
    database.invalidationTracker.refreshAsync()
}

/** A standalone SQLite snapshot that also includes committed changes still in the WAL. */
suspend fun DatabaseHolder.snapshotDesktopDatabase(destination: Path) {
    current.useWriterConnection { connection ->
        connection.usePrepared("VACUUM INTO ?") { statement ->
            statement.bindText(1, destination.toAbsolutePath().toString())
            statement.step()
        }
    }
}

suspend fun validateDesktopBackup(path: Path) = validateBackup(path.toString(), desktopDatabaseBuilder(path))

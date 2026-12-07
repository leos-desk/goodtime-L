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

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import com.apps.adrcotfas.goodtime.data.local.migrations.MIGRATIONS
import com.apps.adrcotfas.goodtime.data.sync.SyncDao
import com.apps.adrcotfas.goodtime.data.sync.SyncDirty
import com.apps.adrcotfas.goodtime.data.sync.SyncEntry
import com.apps.adrcotfas.goodtime.data.sync.SyncPeerCursor
import com.apps.adrcotfas.goodtime.data.sync.SyncSchema
import com.apps.adrcotfas.goodtime.data.sync.SyncState
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi

@Database(
    entities = [
        LocalLabel::class, LocalSession::class, LocalTimerProfile::class,
        SyncDirty::class, SyncEntry::class, SyncPeerCursor::class, SyncState::class,
    ],
    version = 11,
    exportSchema = true,
)
@ConstructedBy(ProductivityDatabaseConstructor::class)
abstract class ProductivityDatabase : RoomDatabase() {
    abstract fun labelsDao(): LabelDao

    abstract fun sessionsDao(): SessionDao

    abstract fun timerProfileDao(): TimerProfileDao

    internal abstract fun syncDao(): SyncDao
}

// The Room compiler generates the `actual` implementations.
@Suppress("NO_ACTUAL_FOR_EXPECT")
expect object ProductivityDatabaseConstructor : RoomDatabaseConstructor<ProductivityDatabase> {
    override fun initialize(): ProductivityDatabase
}

expect fun getDatabaseDriver(): SQLiteDriver

fun getRoomDatabase(
    builder: RoomDatabase.Builder<ProductivityDatabase>,
    driver: SQLiteDriver,
): ProductivityDatabase {
    return builder.configure(driver).build()
}

private fun RoomDatabase.Builder<ProductivityDatabase>.configure(driver: SQLiteDriver) =
    addMigrations(*MIGRATIONS).addCallback(SyncSchema.NewDatabase).setDriver(driver)

/**
 * Owns the single live [ProductivityDatabase] instance. A backup restore closes the current
 * instance and calls [reopen] to build a fresh one on the restored file; resolving the
 * database through this holder always yields the live instance.
 */
@OptIn(ExperimentalAtomicApi::class)
class DatabaseHolder(
    builder: RoomDatabase.Builder<ProductivityDatabase>,
) {
    private val restored = AtomicBoolean(false)
    private val configuredBuilder = builder.configure(getDatabaseDriver()).addCallback(
        object : RoomDatabase.Callback() {
            override fun onOpen(connection: SQLiteConnection) {
                if (restored.load()) {
                    SyncSchema.renewStream(connection)
                    restored.store(false)
                }
            }
        },
    )

    var current: ProductivityDatabase = configuredBuilder.build()
        private set

    fun reopen(renewStream: Boolean = true): ProductivityDatabase {
        restored.store(renewStream)
        current = configuredBuilder.build()
        return current
    }
}

const val DATABASE_NAME = "goodtime-db"

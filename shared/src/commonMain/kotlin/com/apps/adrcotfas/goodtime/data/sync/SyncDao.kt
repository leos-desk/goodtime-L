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
package com.apps.adrcotfas.goodtime.data.sync

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import com.apps.adrcotfas.goodtime.data.local.LocalLabel
import com.apps.adrcotfas.goodtime.data.local.LocalSession
import com.apps.adrcotfas.goodtime.data.local.LocalTimerProfile

@Entity(tableName = "syncState")
internal data class SyncState(
    @PrimaryKey val id: Int = 1,
    val streamId: String,
    val clock: Long,
    val applying: Boolean = false,
)

@Entity(tableName = "syncDirty", primaryKeys = ["kind", "syncId"])
internal data class SyncDirty(
    val kind: SyncKind,
    val syncId: String,
    val nameChanged: Boolean,
    val referenceChanged: Boolean,
)

@Entity(
    tableName = "syncEntry",
    indices = [
        Index(value = ["kind", "syncId"], unique = true),
        Index(value = ["kind", "referenceId"]),
    ],
)
internal data class SyncEntry(
    @PrimaryKey(autoGenerate = true) val sequence: Long = 0,
    val kind: SyncKind,
    val syncId: String,
    val revision: Long,
    val author: String,
    val payload: String?,
    val referenceId: String?,
)

@Entity(tableName = "syncPeerCursor")
internal data class SyncPeerCursor(
    @PrimaryKey val streamId: String,
    val received: Long = 0,
    val acknowledged: Long = 0,
)

@Dao
internal interface SyncDao {
    @Query("SELECT * FROM syncState WHERE id = 1")
    suspend fun state(): SyncState

    @Upsert
    suspend fun saveState(state: SyncState)

    @Query("SELECT * FROM syncDirty ORDER BY kind, syncId LIMIT :limit")
    suspend fun pending(limit: Int): List<SyncDirty>

    @Query("DELETE FROM syncDirty WHERE kind = :kind AND syncId = :id")
    suspend fun clearPending(kind: SyncKind, id: String)

    @Query("SELECT * FROM syncEntry WHERE kind = :kind AND syncId = :id")
    suspend fun entry(kind: SyncKind, id: String): SyncEntry?

    @Query("SELECT * FROM syncEntry WHERE sequence > :after ORDER BY sequence LIMIT :limit")
    suspend fun entriesAfter(after: Long, limit: Int): List<SyncEntry>

    @Query("SELECT COALESCE(MAX(sequence), 0) FROM syncEntry")
    suspend fun lastSequence(): Long

    @Query("SELECT * FROM syncEntry WHERE kind = :kind AND payload IS NOT NULL")
    suspend fun liveEntries(kind: SyncKind): List<SyncEntry>

    @Query("SELECT * FROM syncEntry WHERE kind = 'SESSION' AND referenceId = :id AND payload IS NOT NULL")
    suspend fun sessionsReferencing(id: String): List<SyncEntry>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun publish(entry: SyncEntry)

    @Query("SELECT * FROM syncPeerCursor WHERE streamId = :streamId")
    suspend fun cursor(streamId: String): SyncPeerCursor?

    @Upsert
    suspend fun saveCursor(cursor: SyncPeerCursor)

    @Query("SELECT * FROM localSession WHERE syncId = :id")
    suspend fun session(id: String): LocalSession?

    @Query("SELECT * FROM localLabel WHERE syncId = :id")
    suspend fun label(id: String): LocalLabel?

    @Query("SELECT * FROM localLabel WHERE name = :name")
    suspend fun labelByName(name: String): LocalLabel?

    @Query("SELECT * FROM localTimerProfile WHERE syncId = :id")
    suspend fun profile(id: String): LocalTimerProfile?

    @Query("SELECT * FROM localTimerProfile WHERE name = :name")
    suspend fun profileByName(name: String): LocalTimerProfile?

    @Query("SELECT * FROM localLabel")
    suspend fun labels(): List<LocalLabel>

    @Query("SELECT * FROM localTimerProfile")
    suspend fun profiles(): List<LocalTimerProfile>

    @Upsert
    suspend fun writeLabel(label: LocalLabel)

    @Upsert
    suspend fun writeProfile(profile: LocalTimerProfile)

    @Upsert
    suspend fun writeSession(session: LocalSession)

    @Query("UPDATE localLabel SET name = :name WHERE syncId = :id")
    suspend fun renameLabel(id: String, name: String)

    @Query("UPDATE localTimerProfile SET name = :name WHERE syncId = :id")
    suspend fun renameProfile(id: String, name: String)

    @Query("DELETE FROM localSession WHERE syncId = :id")
    suspend fun removeSession(id: String)

    @Query("DELETE FROM localLabel WHERE syncId = :id")
    suspend fun removeLabel(id: String)

    @Query("DELETE FROM localTimerProfile WHERE syncId = :id")
    suspend fun removeProfile(id: String)
}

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

import androidx.room.RoomDatabase
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import com.apps.adrcotfas.goodtime.data.local.LocalTimerProfile
import com.apps.adrcotfas.goodtime.data.model.Label

internal object SyncSchema {
    const val DEFAULT_LABEL_ID = "label:default"
    private const val RANDOM_ID = "lower(hex(randomblob(16)))"
    val presetIds = listOf(
        LocalTimerProfile.DEFAULT_PROFILE_NAME,
        LocalTimerProfile.PROFILE_50_10_NAME,
        LocalTimerProfile.POMODORO_PROFILE_NAME,
        LocalTimerProfile.THIRD_TIME_PROFILE_NAME,
    ).associateWith { "profile:$it" }

    object NewDatabase : RoomDatabase.Callback() {
        override fun onCreate(connection: SQLiteConnection) {
            install(connection)
        }
    }

    fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "CREATE TABLE syncState (id INTEGER NOT NULL PRIMARY KEY, streamId TEXT NOT NULL, clock INTEGER NOT NULL, applying INTEGER NOT NULL)",
        )
        connection.execSQL(
            "CREATE TABLE syncDirty (kind TEXT NOT NULL, syncId TEXT NOT NULL, nameChanged INTEGER NOT NULL, " +
                "referenceChanged INTEGER NOT NULL, PRIMARY KEY(kind, syncId))",
        )
        connection.execSQL(
            "CREATE TABLE syncEntry (sequence INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, kind TEXT NOT NULL, " +
                "syncId TEXT NOT NULL, revision INTEGER NOT NULL, author TEXT NOT NULL, payload TEXT, referenceId TEXT)",
        )
        connection.execSQL("CREATE UNIQUE INDEX index_syncEntry_kind_syncId ON syncEntry (kind, syncId)")
        connection.execSQL("CREATE INDEX index_syncEntry_kind_referenceId ON syncEntry (kind, referenceId)")
        connection.execSQL(
            "CREATE TABLE syncPeerCursor (streamId TEXT NOT NULL PRIMARY KEY, received INTEGER NOT NULL, acknowledged INTEGER NOT NULL)",
        )
        for (entity in entities) {
            val table = entity.table
            connection.execSQL("ALTER TABLE $table ADD COLUMN syncId TEXT")
            connection.execSQL("CREATE UNIQUE INDEX index_${table}_syncId ON $table (syncId)")
            connection.execSQL("UPDATE $table SET syncId = ${entity.allocateId("name")}")
            connection.execSQL(
                "INSERT INTO syncDirty (kind, syncId, nameChanged, referenceChanged) " +
                    "SELECT '${entity.kind}', syncId, 1, 1 FROM $table",
            )
        }
        install(connection)
    }

    // A restored file can rewind the feed or carry another device's stream ID.
    // Keep entity IDs and revisions, but require both peers to start a new feed.
    fun renewStream(connection: SQLiteConnection) {
        connection.execSQL("BEGIN IMMEDIATE")
        try {
            connection.execSQL("UPDATE syncState SET streamId = $RANDOM_ID WHERE id = 1")
            connection.execSQL("DELETE FROM syncPeerCursor")
            connection.execSQL("COMMIT")
        } catch (failure: Throwable) {
            connection.execSQL("ROLLBACK")
            throw failure
        }
    }

    private class TrackedEntity(
        val kind: SyncKind,
        val table: String,
        val key: String,
        val mutableColumns: List<String>,
        val nameChange: String = "0",
        val referenceChange: String = "0",
        val reservedIds: Map<String, String> = emptyMap(),
    ) {
        fun allocateId(name: String): String {
            if (reservedIds.isEmpty()) return RANDOM_ID
            val reserved = reservedIds.entries.joinToString(" ") { (value, id) -> "WHEN '$value' THEN '$id'" }
            val candidate = "(CASE $name $reserved END)"
            return "CASE WHEN $candidate IS NOT NULL " +
                "AND NOT EXISTS (SELECT 1 FROM syncDirty WHERE kind = '$kind' AND syncId = $candidate) " +
                "AND NOT EXISTS (SELECT 1 FROM syncEntry WHERE kind = '$kind' AND syncId = $candidate) " +
                "THEN $candidate ELSE $RANDOM_ID END"
        }
    }

    // SQLite runs FK actions after changing the parent row. A missing old parent identifies
    // cascades, which preserve the logical reference instead of creating a separate edit.
    private val entities = listOf(
        TrackedEntity(
            SyncKind.PROFILE, "localTimerProfile", "name",
            listOf(
                "isCountdown", "workDuration", "isBreakEnabled", "breakDuration", "isLongBreakEnabled",
                "longBreakDuration", "sessionsBeforeLongBreak", "workBreakRatio",
            ),
            nameChange = "OLD.name IS NOT NEW.name",
            reservedIds = presetIds,
        ),
        TrackedEntity(
            SyncKind.LABEL, "localLabel", "name",
            listOf(
                "colorIndex", "orderIndex", "useDefaultTimeProfile", "isCountdown", "workDuration",
                "isBreakEnabled", "breakDuration", "isLongBreakEnabled", "longBreakDuration",
                "sessionsBeforeLongBreak", "workBreakRatio", "isArchived",
            ),
            nameChange = "OLD.name IS NOT NEW.name",
            referenceChange = """(
                OLD.timerProfileName IS NOT NEW.timerProfileName AND
                (OLD.timerProfileName IS NULL OR EXISTS (
                    SELECT 1 FROM localTimerProfile WHERE name = OLD.timerProfileName
                ))
            )""".trimIndent(),
            reservedIds = mapOf(Label.DEFAULT_LABEL_NAME to DEFAULT_LABEL_ID),
        ),
        TrackedEntity(
            SyncKind.SESSION, "localSession", "id",
            listOf("timestamp", "duration", "interruptions", "notes", "isWork", "timingJson"),
            referenceChange = """(
                (OLD.labelName IS NOT NEW.labelName OR OLD.isArchived IS NOT NEW.isArchived) AND
                EXISTS (
                    SELECT 1 FROM localLabel WHERE name = OLD.labelName AND isArchived = OLD.isArchived
                )
            )""".trimIndent(),
        ),
    )

    private fun install(connection: SQLiteConnection) {
        connection.execSQL("INSERT INTO syncState VALUES (1, $RANDOM_ID, 0, 0)")
        for (entity in entities) installTriggers(connection, entity)
    }

    private fun installTriggers(connection: SQLiteConnection, entity: TrackedEntity) {
        val (table, key) = entity.table to entity.key
        val capture = "(SELECT applying FROM syncState WHERE id = 1) = 0"
        val insertedId = "(SELECT syncId FROM $table WHERE $key = NEW.$key)"
        val fieldsChanged = entity.mutableColumns.joinToString(" OR ") { "OLD.$it IS NOT NEW.$it" }
        connection.execSQL(
            """
            CREATE TRIGGER sync_${table}_insert AFTER INSERT ON $table WHEN $capture
            BEGIN
                UPDATE $table SET syncId = ${entity.allocateId("NEW.$key")} WHERE $key = NEW.$key AND syncId IS NULL;
                ${markDirty(entity, insertedId, "1", "1")}
            END
            """.trimIndent(),
        )
        connection.execSQL(
            """
            CREATE TRIGGER sync_${table}_update AFTER UPDATE ON $table
            WHEN $capture AND OLD.syncId IS NOT NULL
            BEGIN
                UPDATE $table SET syncId = OLD.syncId WHERE $key = NEW.$key AND syncId IS NULL;
                ${markDirty(entity, "OLD.syncId", entity.nameChange, entity.referenceChange,
                    "($fieldsChanged OR ${entity.nameChange} OR ${entity.referenceChange})")}
            END
            """.trimIndent(),
        )
        connection.execSQL(
            """
            CREATE TRIGGER sync_${table}_delete AFTER DELETE ON $table WHEN $capture
            BEGIN
                ${markDirty(entity, "OLD.syncId", "0", "0")}
            END
            """.trimIndent(),
        )
    }

    private fun markDirty(
        entity: TrackedEntity,
        id: String,
        name: String,
        reference: String,
        changed: String = "1",
    ): String = """
        INSERT INTO syncDirty (kind, syncId, nameChanged, referenceChanged)
        SELECT '${entity.kind}', $id, $name, $reference
        WHERE $changed AND NOT EXISTS (
            SELECT 1 FROM syncDirty WHERE kind = '${entity.kind}' AND syncId = $id
        );
        UPDATE syncDirty SET
            nameChanged = nameChanged OR ($name),
            referenceChanged = referenceChanged OR ($reference)
        WHERE kind = '${entity.kind}' AND syncId = $id AND $changed;
    """.trimIndent()
}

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
package com.apps.adrcotfas.goodtime.data.local.migrations

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import com.apps.adrcotfas.goodtime.data.local.LocalTimerProfile
import com.apps.adrcotfas.goodtime.data.model.Label
import com.apps.adrcotfas.goodtime.data.sync.SyncSchema

val MIGRATION_1_2: Migration =
    object : Migration(1, 2) {
        override fun migrate(connection: SQLiteConnection) {
            connection.execSQL(
                "CREATE TABLE labels_new (title TEXT NOT NULL, colorId INTEGER NOT NULL, 'order' INTEGER NOT NULL DEFAULT 0, archived INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(title, archived))",
            )
            connection.execSQL(
                "INSERT INTO labels_new (title, colorId) SELECT label, color FROM LabelAndColor",
            )
            connection.execSQL("DROP TABLE LabelAndColor")
            connection.execSQL("ALTER TABLE labels_new RENAME TO Label")
            connection.execSQL(
                "CREATE TABLE sessions_new (id INTEGER NOT NULL, timestamp INTEGER NOT NULL, duration INTEGER NOT NULL, label TEXT, archived INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(id), FOREIGN KEY(label, archived) REFERENCES Label(title, archived) ON UPDATE CASCADE ON DELETE SET DEFAULT)",
            )
            connection.execSQL(
                "INSERT INTO sessions_new (timestamp, duration, label) SELECT endTime, totalTime, label FROM Session",
            )
            connection.execSQL("DROP TABLE Session")
            connection.execSQL("ALTER TABLE sessions_new RENAME TO Session")
        }
    }

val MIGRATION_2_3: Migration =
    object : Migration(2, 3) {
        override fun migrate(connection: SQLiteConnection) {
            connection.execSQL(
                "CREATE TABLE Profile (name TEXT NOT NULL, durationWork INTEGER NOT NULL" +
                    ", durationBreak INTEGER NOT NULL" +
                    ", enableLongBreak INTEGER NOT NULL" +
                    ", durationLongBreak INTEGER NOT NULL" +
                    ", sessionsBeforeLongBreak INTEGER NOT NULL" +
                    ", PRIMARY KEY(name))",
            )
        }
    }

val MIGRATION_3_4: Migration =
    object : Migration(3, 4) {
        override fun migrate(connection: SQLiteConnection) {
            connection.execSQL(
                "CREATE TABLE sessions_new (id INTEGER NOT NULL, timestamp INTEGER NOT NULL, duration INTEGER NOT NULL, label TEXT, archived INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(id), FOREIGN KEY(label, archived) REFERENCES Label(title, archived) ON UPDATE CASCADE ON DELETE SET DEFAULT)",
            )
            connection.execSQL(
                "INSERT INTO sessions_new (id, timestamp, duration, label, archived) SELECT id, timestamp, duration, label, archived FROM Session",
            )
            connection.execSQL("DROP TABLE Session")
            connection.execSQL("ALTER TABLE sessions_new RENAME TO Session")
        }
    }

val MIGRATION_4_5: Migration =
    object : Migration(4, 5) {
        override fun migrate(connection: SQLiteConnection) {
            // do nothing here; it seems to be needed by the switch to kapt room compiler
        }
    }

val MIGRATION_5_6: Migration =
    object : Migration(5, 6) {
        override fun migrate(connection: SQLiteConnection) {
            val watermark = connection.sessionSequence("Session")
            connection.execSQL("CREATE TEMP TABLE migration5Sessions AS SELECT * FROM Session")
            connection.execSQL("DROP TABLE Session")
            connection.execSQL("CREATE TABLE LabelTmp (title TEXT NOT NULL DEFAULT '', colorId INTEGER NOT NULL DEFAULT 0, [order] INTEGER NOT NULL DEFAULT 0, archived INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(title, archived))")
            connection.execSQL("INSERT INTO LabelTmp (title, colorId, [order], archived) SELECT title, colorId, [order], archived FROM Label")
            connection.execSQL("DROP TABLE Label")
            connection.execSQL("ALTER TABLE LabelTmp RENAME TO Label")
            connection.execSQL("CREATE TABLE Session (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, timestamp INTEGER NOT NULL, duration INTEGER NOT NULL, label TEXT, archived INTEGER NOT NULL DEFAULT 0, FOREIGN KEY(label, archived) REFERENCES Label(title, archived) ON UPDATE CASCADE ON DELETE SET DEFAULT)")
            connection.execSQL("INSERT INTO Session (id, timestamp, duration, label, archived) SELECT id, timestamp, duration, label, archived FROM migration5Sessions")
            connection.execSQL("DROP TABLE migration5Sessions")
            connection.restoreSessionSequence("Session", watermark)
        }
    }

val MIGRATION_6_7: Migration =
    object : Migration(6, 7) {
        override fun migrate(connection: SQLiteConnection) {
            val watermark = connection.sessionSequence("Session")
            connection.execSQL(
                """
                CREATE TABLE IF NOT EXISTS labelTmp (
                    name TEXT PRIMARY KEY NOT NULL,
                    colorIndex INTEGER NOT NULL DEFAULT 24,
                    orderIndex INTEGER NOT NULL DEFAULT ${Long.MAX_VALUE},
                    useDefaultTimeProfile INTEGER NOT NULL DEFAULT 1,

                    -- countdown columns
                    isCountdown INTEGER NOT NULL DEFAULT 1,
                    workDuration INTEGER NOT NULL DEFAULT 25,
                    isBreakEnabled INTEGER NOT NULL DEFAULT 1,
                    breakDuration INTEGER NOT NULL DEFAULT 5,
                    isLongBreakEnabled INTEGER NOT NULL DEFAULT 0,
                    longBreakDuration INTEGER NOT NULL DEFAULT 15,
                    sessionsBeforeLongBreak INTEGER NOT NULL DEFAULT 4,

                    -- flow column
                    workBreakRatio INTEGER NOT NULL DEFAULT 3,
                    isArchived INTEGER NOT NULL DEFAULT 0
                );
                """.trimIndent(),
            )
            val archivedFallback = connection.copyLegacyLabels()
            connection.execSQL("ALTER TABLE labelTmp RENAME TO localLabel")
            connection.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_localLabel_name_isArchived ON localLabel(name, isArchived)")
            connection.createVersion7Sessions()
            connection.prepare(
                """
                INSERT INTO localSession (id, timestamp, duration, labelName, isArchived)
                SELECT s.id, s.timestamp, s.duration,
                       COALESCE(l.name, CASE WHEN s.archived = 1 THEN ? ELSE ? END), s.archived
                FROM Session s LEFT JOIN migration6LabelNames l ON l.title = s.label AND l.archived = s.archived
                """.trimIndent(),
            ).use { insert ->
                insert.bindText(1, archivedFallback)
                insert.bindText(2, Label.DEFAULT_LABEL_NAME)
                insert.step()
            }
            connection.execSQL("DROP TABLE Session")
            connection.execSQL("DROP TABLE Label")
            connection.execSQL("DROP TABLE migration6LabelNames")
            // Versions 7 and 8 have no profile table. Carry it within Room's upgrade
            // connection until version 9 can represent legacy profiles again.
            connection.execSQL("CREATE TEMP TABLE migration6Profiles AS SELECT * FROM Profile")
            connection.execSQL("DROP TABLE Profile")
            connection.restoreSessionSequence("localSession", watermark)
        }
    }

private fun SQLiteConnection.copyLegacyLabels(): String {
    execSQL("CREATE TEMP TABLE migration6LabelNames (title TEXT NOT NULL, archived INTEGER NOT NULL, name TEXT NOT NULL, PRIMARY KEY(title, archived))")
    val occupied = mutableSetOf(Label.DEFAULT_LABEL_NAME)
    prepare("SELECT DISTINCT title FROM Label").use { query ->
        while (query.step()) occupied.add(query.getText(0))
    }
    fun archivedName(title: String): String {
        var candidate = "$title · archived"
        while (!occupied.add(candidate)) candidate += "_"
        return candidate
    }

    prepare("SELECT title, colorId, [order], archived FROM Label ORDER BY archived, title").use { query ->
        prepare("INSERT INTO migration6LabelNames VALUES (?, ?, ?)").use { map ->
            prepare("INSERT INTO labelTmp (name, colorIndex, orderIndex, isArchived) VALUES (?, ?, ?, ?)").use { insert ->
                val active = mutableSetOf(Label.DEFAULT_LABEL_NAME)
                while (query.step()) {
                    val title = query.getText(0)
                    val color = query.getInt(1)
                    val archived = query.getLong(3)
                    val name = if (archived == 1L && title in active) archivedName(title) else title
                    if (archived == 0L) active += title
                    map.bindText(1, title)
                    map.bindLong(2, archived)
                    map.bindText(3, name)
                    map.step()
                    map.reset()
                    insert.bindText(1, name)
                    insert.bindInt(2, if (color == -1) Label.DEFAULT_LABEL_COLOR_INDEX else color)
                    insert.bindLong(3, query.getLong(2))
                    insert.bindLong(4, archived)
                    insert.step()
                    insert.reset()
                }
            }
        }
    }
    val archivedFallback = archivedName(Label.DEFAULT_LABEL_NAME)
    prepare(
        """
        INSERT OR IGNORE INTO labelTmp (name, isArchived)
        SELECT CASE WHEN s.archived = 1 THEN ? ELSE ? END, s.archived
        FROM Session s LEFT JOIN migration6LabelNames l ON l.title = s.label AND l.archived = s.archived
        WHERE l.name IS NULL GROUP BY s.archived
        """.trimIndent(),
    ).use { insert ->
        insert.bindText(1, archivedFallback)
        insert.bindText(2, Label.DEFAULT_LABEL_NAME)
        insert.step()
    }
    return archivedFallback
}

private fun SQLiteConnection.createVersion7Sessions() {
    execSQL(
        """
        CREATE TABLE localSession (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            timestamp INTEGER NOT NULL,
            duration INTEGER NOT NULL,
            interruptions INTEGER NOT NULL DEFAULT 0,
            labelName TEXT NOT NULL DEFAULT 'PRODUCTIVITY_DEFAULT_LABEL',
            notes TEXT NOT NULL DEFAULT '',
            isWork INTEGER NOT NULL DEFAULT 1,
            isArchived INTEGER NOT NULL DEFAULT 0,
            FOREIGN KEY(labelName, isArchived) REFERENCES localLabel(name, isArchived)
                ON UPDATE CASCADE ON DELETE SET DEFAULT
        )
        """.trimIndent(),
    )
    execSQL("CREATE INDEX index_localSession_isArchived ON localSession(isArchived)")
    execSQL("CREATE INDEX index_localSession_labelName ON localSession(labelName)")
    execSQL("CREATE INDEX index_localSession_isWork ON localSession(isWork)")
    execSQL("CREATE INDEX index_localSession_labelName_isArchived ON localSession(labelName, isArchived)")
}

private fun SQLiteConnection.sessionSequence(table: String): Long {
    prepare("SELECT 1 FROM sqlite_master WHERE name = 'sqlite_sequence'").use { if (!it.step()) return 0 }
    return prepare("SELECT seq FROM sqlite_sequence WHERE name = ?").use {
        it.bindText(1, table)
        if (it.step()) it.getLong(0) else 0
    }
}

private fun SQLiteConnection.restoreSessionSequence(table: String, sequence: Long) {
    if (sequence <= sessionSequence(table)) return
    execSQL("INSERT INTO sqlite_sequence(name, seq) SELECT '$table', 0 WHERE NOT EXISTS (SELECT 1 FROM sqlite_sequence WHERE name = '$table')")
    execSQL("UPDATE sqlite_sequence SET seq = $sequence WHERE name = '$table'")
}

private fun SQLiteConnection.restoreLegacyProfiles() {
    prepare("SELECT 1 FROM sqlite_temp_master WHERE name = 'migration6Profiles'").use { if (!it.step()) return }
    val occupied = SyncSchema.presetIds.keys.toMutableSet()
    prepare("SELECT name FROM migration6Profiles").use { query ->
        while (query.step()) occupied.add(query.getText(0))
    }
    prepare("SELECT * FROM migration6Profiles ORDER BY name").use { query ->
        prepare(
            """
            INSERT INTO localTimerProfile (name, workDuration, breakDuration, isLongBreakEnabled,
                                          longBreakDuration, sessionsBeforeLongBreak) VALUES (?, ?, ?, ?, ?, ?)
            """.trimIndent(),
        ).use { insert ->
            while (query.step()) {
                val original = query.getText(0)
                var name = original
                if (original in SyncSchema.presetIds) {
                    name += " · legacy"
                    while (!occupied.add(name)) name += "_"
                }
                insert.bindText(1, name)
                for (index in 1..5) insert.bindLong(index + 1, query.getLong(index))
                insert.step()
                insert.reset()
            }
        }
    }
    execSQL("DROP TABLE migration6Profiles")
}

val MIGRATION_7_8: Migration =
    object : Migration(7, 8) {
        override fun migrate(connection: SQLiteConnection) {
            connection.execSQL(
                """
                UPDATE localLabel
                SET colorIndex = 24
                WHERE colorIndex = 42;
                """.trimIndent(),
            )
        }
    }

val MIGRATION_8_9: Migration =
    object : Migration(8, 9) {
        override fun migrate(connection: SQLiteConnection) {
            val watermark = connection.sessionSequence("localSession")
            connection.execSQL("CREATE TEMP TABLE migration8Sessions AS SELECT * FROM localSession")
            connection.execSQL("DROP TABLE localSession")

            // Create LocalTimerProfile table
            connection.execSQL(
                """
                CREATE TABLE IF NOT EXISTS localTimerProfile (
                    name TEXT PRIMARY KEY NOT NULL,
                    isCountdown INTEGER NOT NULL DEFAULT 1,
                    workDuration INTEGER NOT NULL DEFAULT 25,
                    isBreakEnabled INTEGER NOT NULL DEFAULT 1,
                    breakDuration INTEGER NOT NULL DEFAULT 5,
                    isLongBreakEnabled INTEGER NOT NULL DEFAULT 0,
                    longBreakDuration INTEGER NOT NULL DEFAULT 15,
                    sessionsBeforeLongBreak INTEGER NOT NULL DEFAULT 4,
                    workBreakRatio INTEGER NOT NULL DEFAULT 3
                );
                """.trimIndent(),
            )

            // Insert default timer profiles matching the ones in insertDefaultLabel
            connection.execSQL(
                """
                INSERT INTO localTimerProfile (name, isCountdown, workDuration, isBreakEnabled, breakDuration, isLongBreakEnabled, longBreakDuration, sessionsBeforeLongBreak, workBreakRatio)
                VALUES ('${LocalTimerProfile.DEFAULT_PROFILE_NAME}', 1, 25, 1, 5, 0, 15, 4, 3);
                """.trimIndent(),
            )

            connection.execSQL(
                """
                INSERT INTO localTimerProfile (name, isCountdown, workDuration, isBreakEnabled, breakDuration, isLongBreakEnabled, longBreakDuration, sessionsBeforeLongBreak, workBreakRatio)
                VALUES ('${LocalTimerProfile.PROFILE_50_10_NAME}', 1, 50, 1, 10, 0, 15, 4, 3);
                """.trimIndent(),
            )

            connection.execSQL(
                """
                INSERT INTO localTimerProfile (name, isCountdown, workDuration, isBreakEnabled, breakDuration, isLongBreakEnabled, longBreakDuration, sessionsBeforeLongBreak, workBreakRatio)
                VALUES ('${LocalTimerProfile.POMODORO_PROFILE_NAME}', 1, 25, 1, 5, 1, 15, 4, 3);
                """.trimIndent(),
            )

            connection.execSQL(
                """
                INSERT INTO localTimerProfile (name, isCountdown, workDuration, isBreakEnabled, breakDuration, isLongBreakEnabled, longBreakDuration, sessionsBeforeLongBreak, workBreakRatio)
                VALUES ('${LocalTimerProfile.THIRD_TIME_PROFILE_NAME}', 0, 25, 1, 5, 0, 15, 4, 3);
                """.trimIndent(),
            )

            connection.execSQL(
                """
                CREATE TABLE localLabel_new (
                    name TEXT PRIMARY KEY NOT NULL,
                    colorIndex INTEGER NOT NULL DEFAULT 24,
                    orderIndex INTEGER NOT NULL DEFAULT ${Long.MAX_VALUE},
                    useDefaultTimeProfile INTEGER NOT NULL DEFAULT 1,
                    timerProfileName TEXT DEFAULT '${LocalTimerProfile.DEFAULT_PROFILE_NAME}',
                    isCountdown INTEGER NOT NULL DEFAULT 1,
                    workDuration INTEGER NOT NULL DEFAULT 25,
                    isBreakEnabled INTEGER NOT NULL DEFAULT 1,
                    breakDuration INTEGER NOT NULL DEFAULT 5,
                    isLongBreakEnabled INTEGER NOT NULL DEFAULT 0,
                    longBreakDuration INTEGER NOT NULL DEFAULT 15,
                    sessionsBeforeLongBreak INTEGER NOT NULL DEFAULT 4,
                    workBreakRatio INTEGER NOT NULL DEFAULT 3,
                    isArchived INTEGER NOT NULL DEFAULT 0,
                    FOREIGN KEY (timerProfileName) REFERENCES localTimerProfile(name)
                    ON UPDATE CASCADE ON DELETE SET NULL
                );
                """.trimIndent(),
            )

            connection.execSQL(
                """
                INSERT INTO localLabel_new (
                    name, colorIndex, orderIndex, useDefaultTimeProfile, timerProfileName,
                    isCountdown, workDuration, isBreakEnabled, breakDuration,
                    isLongBreakEnabled, longBreakDuration, sessionsBeforeLongBreak,
                    workBreakRatio, isArchived
                )
                SELECT
                    name, colorIndex, orderIndex, useDefaultTimeProfile, '${LocalTimerProfile.DEFAULT_PROFILE_NAME}',
                    isCountdown, workDuration, isBreakEnabled, breakDuration,
                    isLongBreakEnabled, longBreakDuration, sessionsBeforeLongBreak,
                    workBreakRatio, isArchived
                FROM localLabel;
                """.trimIndent(),
            )

            connection.execSQL("DROP TABLE localLabel")

            connection.execSQL("ALTER TABLE localLabel_new RENAME TO localLabel")

            connection.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_localLabel_name_isArchived ON localLabel(name, isArchived);")
            connection.execSQL("CREATE INDEX IF NOT EXISTS index_localLabel_timerProfileName ON localLabel(timerProfileName);")

            connection.createVersion7Sessions()
            connection.execSQL(
                """
                INSERT INTO localSession (id, timestamp, duration, interruptions, labelName, notes, isWork, isArchived)
                SELECT id, timestamp, duration, interruptions, labelName, COALESCE(notes, ''), isWork, isArchived FROM migration8Sessions
                """.trimIndent(),
            )
            connection.execSQL("DROP TABLE migration8Sessions")
            connection.restoreSessionSequence("localSession", watermark)
            connection.restoreLegacyProfiles()
        }
    }

val MIGRATION_9_10: Migration =
    object : Migration(9, 10) {
        override fun migrate(connection: SQLiteConnection) {
            connection.execSQL("ALTER TABLE localSession ADD COLUMN timingJson TEXT")
        }
    }

val MIGRATION_10_11: Migration =
    object : Migration(10, 11) {
        override fun migrate(connection: SQLiteConnection) = SyncSchema.migrate(connection)
    }

val MIGRATIONS =
    arrayOf(
        MIGRATION_1_2,
        MIGRATION_2_3,
        MIGRATION_3_4,
        MIGRATION_4_5,
        MIGRATION_5_6,
        MIGRATION_6_7,
        MIGRATION_7_8,
        MIGRATION_8_9,
        MIGRATION_9_10,
        MIGRATION_10_11,
    )

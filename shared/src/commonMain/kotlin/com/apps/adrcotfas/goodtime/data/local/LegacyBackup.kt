// SPDX-License-Identifier: GPL-3.0-or-later
package com.apps.adrcotfas.goodtime.data.local

import androidx.room.RoomDatabase
import androidx.room.immediateTransaction
import androidx.room.useReaderConnection
import androidx.room.useWriterConnection
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import com.apps.adrcotfas.goodtime.data.model.Label
import okio.ByteString.Companion.encodeUtf8
import okio.FileSystem
import okio.HashingSource
import okio.Path.Companion.toPath

/** Only call on a disposable copy, before Room opens it and applies the format migrations. */
internal fun normalizeLegacyBackup(path: String) {
    getDatabaseDriver().open(path).use { db ->
        val version = db.prepare("PRAGMA user_version").use { statement ->
            check(statement.step())
            statement.getInt(0)
        }
        if (version !in 0..10) return
        val labels = db.columns("localLabel")
        val sessions = db.columns("localSession")
        val requiredLabels = setOf("name", "colorIndex", "orderIndex", "isArchived", "useDefaultTimeProfile")
        val requiredSessions = setOf("id", "timestamp", "duration", "interruptions", "labelName", "notes", "isWork", "isArchived")
        if (!labels.containsAll(requiredLabels) || !sessions.containsAll(requiredSessions)) return

        val stagedVersion = if (version == 0) {
            when {
                "timingJson" in sessions && "timerProfileName" in labels -> 10
                "timerProfileName" in labels -> 9
                "id" in labels -> 7 // SQLDelight-era Goodtime.
                else -> return
            }
        } else version
        if (stagedVersion !in 7..10) return

        db.execSQL("PRAGMA foreign_keys = OFF")
        db.execSQL("BEGIN IMMEDIATE")
        try {
            db.recoverMissingLegacyLabels()
            if ("timerProfileName" in labels && "name" in db.columns("localTimerProfile")) {
                db.execSQL(
                    """
                    UPDATE localLabel SET timerProfileName = NULL
                    WHERE timerProfileName IS NOT NULL
                      AND NOT EXISTS (SELECT 1 FROM localTimerProfile WHERE name = localLabel.timerProfileName)
                    """.trimIndent(),
                )
            }
            if (version != stagedVersion) db.execSQL("PRAGMA user_version = $stagedVersion")
            db.execSQL("COMMIT")
        } catch (error: Throwable) {
            db.execSQL("ROLLBACK")
            throw error
        }
    }
}

private fun SQLiteConnection.columns(table: String): Set<String> = prepare("PRAGMA table_info($table)").use { query ->
    buildSet { while (query.step()) add(query.getText(1)) }
}

private fun SQLiteConnection.recoverMissingLegacyLabels() {
    val missing = prepare(
        """
        SELECT DISTINCT s.labelName, s.isArchived FROM localSession s
        WHERE NOT EXISTS (SELECT 1 FROM localLabel l WHERE l.name = s.labelName AND l.isArchived = s.isArchived)
        ORDER BY s.labelName, s.isArchived
        """.trimIndent(),
    ).use { query ->
        buildList { while (query.step()) add(query.getText(0) to query.getInt(1)) }
    }
    if (missing.isEmpty()) return
    val names = prepare("SELECT name, isArchived FROM localLabel").use { query ->
        buildMap { while (query.step()) put(query.getText(0), query.getInt(1)) }.toMutableMap()
    }
    for ((old, archived) in missing) {
        val base = old.ifBlank { Label.DEFAULT_LABEL_NAME }
        var name = base
        var suffix = 1
        if (names[base]?.let { it != archived } == true) {
            val archiveLabel = if (archived == 1) "已归档" else "已恢复"
            do {
                name = "$base · $archiveLabel" + if (suffix == 1) "" else " ($suffix)"
                suffix++
            } while (name in names)
        }
        if (name !in names) {
            prepare(
                "INSERT INTO localLabel (name, colorIndex, orderIndex, isArchived) VALUES (?, ?, ?, ?)",
            ).use { insert ->
                insert.bindText(1, name)
                insert.bindInt(2, Label.DEFAULT_LABEL_COLOR_INDEX)
                insert.bindLong(3, Long.MAX_VALUE)
                insert.bindInt(4, archived)
                insert.step()
            }
            names[name] = archived
        }
        if (name != old) {
            prepare("UPDATE localSession SET labelName = ? WHERE labelName = ? AND isArchived = ?").use { update ->
                update.bindText(1, name)
                update.bindText(2, old)
                update.bindInt(3, archived)
                update.step()
            }
        }
    }
}

/** Runs the current production Room migrations against a disposable copy before replacing the live DB. */
internal suspend fun validateBackup(path: String, builder: RoomDatabase.Builder<ProductivityDatabase>) {
    val driver = getDatabaseDriver()
    val originalVersion = driver.open(path).use { source ->
        source.prepare("PRAGMA user_version").use { version ->
            check(version.step())
            version.getInt(0)
        }
    }
    val legacyDigest = if (originalVersion in 0..10) legacyDigest(path) else null
    normalizeLegacyBackup(path)
    driver.open(path).use { source ->
        source.prepare("PRAGMA user_version").use { version ->
            check(version.step() && version.getInt(0) in 1..11) { "Unsupported Goodtime backup version" }
            if (version.getInt(0) >= 7) {
                check(source.columns("localSession").isNotEmpty() && source.columns("localLabel").isNotEmpty()) {
                    "Required Goodtime tables are missing"
                }
            }
        }
        source.prepare("PRAGMA quick_check").use { integrity ->
            check(integrity.step() && integrity.getText(0) == "ok") { "SQLite integrity check failed" }
        }
    }
    val database = getRoomDatabase(builder, driver)
    try {
        if (legacyDigest != null) {
            database.useWriterConnection { connection ->
                connection.immediateTransaction {
                    usePrepared("UPDATE syncState SET applying = 1 WHERE id = 1") { it.step() }
                    stabilizeLegacyIds("PROFILE", "localTimerProfile", "name", legacyDigest)
                    stabilizeLegacyIds("LABEL", "localLabel", "name", legacyDigest)
                    stabilizeLegacyIds("SESSION", "localSession", "id", legacyDigest)
                    usePrepared("UPDATE syncState SET applying = 0 WHERE id = 1") { it.step() }
                }
            }
        }
        database.useReaderConnection { connection ->
            connection.usePrepared("PRAGMA quick_check") { statement ->
                check(statement.step() && statement.getText(0) == "ok") { "SQLite integrity check failed" }
            }
            connection.usePrepared("PRAGMA foreign_key_check") { statement ->
                check(!statement.step()) { "SQLite foreign key check failed" }
            }
        }
    } finally {
        database.close()
    }
    // The staged database is copied without sidecar files by the shared restore path.
    driver.open(path).use { source ->
        source.prepare("PRAGMA wal_checkpoint(TRUNCATE)").use { checkpoint ->
            check(checkpoint.step() && checkpoint.getInt(0) == 0) { "Could not checkpoint the staged backup" }
        }
    }
}

private fun legacyDigest(path: String): String =
    HashingSource.sha256(FileSystem.SYSTEM.source(path.toPath())).use { source ->
        val buffer = okio.Buffer()
        while (source.read(buffer, 8192) != -1L) buffer.clear()
        source.hash.hex()
    }

// Pre-sync backups have no global IDs. Scope them to the selected backup so exact copies
// imported independently converge, without conflating records from unrelated legacy files.
private suspend fun androidx.room.PooledConnection.stabilizeLegacyIds(
    kind: String,
    table: String,
    key: String,
    digest: String,
) {
    val rows = usePrepared("SELECT CAST($key AS TEXT), syncId FROM $table WHERE length(syncId) = 32") { query ->
        buildList { while (query.step()) add(query.getText(0) to query.getText(1)) }
    }
    for ((localKey, oldId) in rows) {
        val id = "$digest/$kind/$localKey".encodeUtf8().sha256().hex().take(32)
        usePrepared("UPDATE $table SET syncId = ? WHERE syncId = ?") {
            it.bindText(1, id)
            it.bindText(2, oldId)
            it.step()
        }
        usePrepared("UPDATE syncDirty SET syncId = ? WHERE kind = ? AND syncId = ?") {
            it.bindText(1, id)
            it.bindText(2, kind)
            it.bindText(3, oldId)
            it.step()
        }
    }
}

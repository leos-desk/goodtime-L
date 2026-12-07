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

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal fun SQLiteConnection.seedLegacyDatabase(version: Int) {
    if (version == 6) {
        execSQL("INSERT INTO Label VALUES ('Work', 3, 11, 0), ('Work', 4, 19, 1), ('Work · archived', 7, 22, 0)")
        execSQL("INSERT INTO Session VALUES (9, 1700000000001, 360, 'Work', 0), (42, 1700000000002, 540, 'Work', 1)")
        execSQL("INSERT INTO Profile VALUES ('50/10', 59, 12, 1, 31, 7)")
        execSQL("INSERT INTO Label VALUES ('PRODUCTIVITY_DEFAULT_LABEL', 24, 0, 0)")
        execSQL("UPDATE sqlite_sequence SET seq = 100 WHERE name = 'Session'")
        return
    }

    val profileColumn = if (version >= 9) ", timerProfileName" else ""
    val profileName = if (version >= 9) ", 'Custom'" else ""
    if (version >= 9) {
        execSQL("INSERT INTO localTimerProfile (name, isCountdown, workDuration, workBreakRatio) VALUES ('25/5', 1, 25, 3), ('Custom', 0, 59, 7)")
    }
    execSQL(
        "INSERT INTO localLabel (name, colorIndex, orderIndex, useDefaultTimeProfile, isArchived$profileColumn) " +
            "VALUES ('Work', 4, 19, 0, 1$profileName)",
    )
    execSQL("INSERT INTO localLabel (name) VALUES ('PRODUCTIVITY_DEFAULT_LABEL')")
    execSQL(
        """
        INSERT INTO localSession (id, timestamp, duration, interruptions, labelName, notes, isWork, isArchived)
        VALUES (42, 1700000000002, 540, 80, 'Work', 'legacy notes', 0, 1)
        """.trimIndent(),
    )
    if (version >= 10) {
        prepare("UPDATE localSession SET timingJson = ? WHERE id = 42").use {
            it.bindText(1, LEGACY_TIMING)
            it.step()
        }
    }
    execSQL("UPDATE sqlite_sequence SET seq = 100 WHERE name = 'localSession'")
}

internal fun SQLiteConnection.assertMigratedLegacyDatabase(version: Int) {
    prepare(
        """
        SELECT s.id, s.timestamp, s.duration, s.interruptions, s.notes, s.isWork, s.isArchived,
               s.timingJson, s.syncId, l.name, l.colorIndex, l.orderIndex, l.syncId, p.workDuration, p.isCountdown, p.workBreakRatio
        FROM localSession s JOIN localLabel l ON s.labelName = l.name AND s.isArchived = l.isArchived
        LEFT JOIN localTimerProfile p ON l.timerProfileName = p.name
        WHERE s.id = 42
        """.trimIndent(),
    ).use {
        assertTrue(it.step())
        assertEquals(42L, it.getLong(0))
        assertEquals(1_700_000_000_002L, it.getLong(1))
        assertEquals(540L, it.getLong(2))
        assertEquals(if (version == 6) 0L else 80L, it.getLong(3))
        assertEquals(if (version == 6) "" else "legacy notes", it.getText(4))
        assertEquals(if (version == 6) 1L else 0L, it.getLong(5))
        assertEquals(1L, it.getLong(6))
        if (version == 10) assertEquals(LEGACY_TIMING, it.getText(7)) else assertTrue(it.isNull(7))
        assertEquals(32, it.getText(8).length)
        assertEquals(if (version == 6) "Work · archived_" else "Work", it.getText(9))
        assertEquals(4L, it.getLong(10))
        assertEquals(19L, it.getLong(11))
        assertEquals(32, it.getText(12).length)
        assertEquals(if (version >= 9) 59L else 25L, it.getLong(13))
        assertEquals(if (version >= 9) 0L else 1L, it.getLong(14))
        assertEquals(if (version >= 9) 7L else 3L, it.getLong(15))
    }
    if (version == 6) {
        prepare("SELECT workDuration, breakDuration FROM localTimerProfile WHERE name = '50/10 · legacy'").use {
            assertTrue(it.step())
            assertEquals(59L, it.getLong(0))
            assertEquals(12L, it.getLong(1))
        }
    }
    prepare("SELECT seq FROM sqlite_sequence WHERE name = 'localSession'").use {
        assertTrue(it.step())
        assertEquals(100L, it.getLong(0))
    }
    prepare("PRAGMA foreign_key_check").use { assertFalse(it.step()) }
}

private const val LEGACY_TIMING = """{"start":1699999460000,"pauses":[{"start":1699999520000,"end":1699999600000}]}"""


internal inline fun <T> ProductivityDatabase.useRoom(block: (ProductivityDatabase) -> T): T =
    try {
        block(this)
    } finally {
        close()
    }

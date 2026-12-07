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

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class SyncKind { PROFILE, LABEL, SESSION }

@Serializable
data class SyncTimerRules(
    val isCountdown: Boolean,
    val workDuration: Int,
    val isBreakEnabled: Boolean,
    val breakDuration: Int,
    val isLongBreakEnabled: Boolean,
    val longBreakDuration: Int,
    val sessionsBeforeLongBreak: Int,
    val workBreakRatio: Int,
)

@Serializable
sealed interface SyncPayload {
    @Serializable
    @SerialName("profile")
    data class Profile(val name: String, val rules: SyncTimerRules) : SyncPayload

    @Serializable
    @SerialName("label")
    data class Label(
        val name: String,
        val colorIndex: Int,
        val orderIndex: Long,
        val useDefaultTimeProfile: Boolean,
        val profileId: String?,
        val rules: SyncTimerRules,
        val isArchived: Boolean,
    ) : SyncPayload

    @Serializable
    @SerialName("session")
    data class Session(
        val timestamp: Long,
        val duration: Long,
        val interruptions: Long,
        val labelId: String,
        val notes: String,
        val isWork: Boolean,
        val timingJson: String?,
    ) : SyncPayload
}

@Serializable
data class SyncChange(
    val sequence: Long,
    val kind: SyncKind,
    val syncId: String,
    val revision: Long,
    val author: String,
    val payload: SyncPayload?,
)

@Serializable
data class SyncBatch(
    val streamId: String,
    val after: Long,
    val changes: List<SyncChange>,
)

data class SyncMergeResult(val receivedThrough: Long, val applied: Int)

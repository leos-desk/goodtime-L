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

import com.apps.adrcotfas.goodtime.data.local.LocalLabel
import com.apps.adrcotfas.goodtime.data.local.LocalSession
import com.apps.adrcotfas.goodtime.data.local.LocalTimerProfile
import com.apps.adrcotfas.goodtime.data.model.Label
import kotlinx.serialization.json.Json

internal fun SyncEntry.change() = SyncChange(sequence, kind, syncId, revision, author, decodedPayload())

internal fun SyncEntry.decodedPayload(): SyncPayload? = payload?.let { Json.decodeFromString<SyncPayload>(it) }

internal fun SyncChange.entry() = SyncEntry(
    kind = kind,
    syncId = syncId,
    revision = revision,
    author = author,
    payload = payload?.let { Json.encodeToString<SyncPayload>(it) },
    referenceId = when (val value = payload) {
        is SyncPayload.Label -> value.profileId
        is SyncPayload.Session -> value.labelId
        else -> null
    },
)

internal suspend fun SyncDao.capture(
    dirty: SyncDirty,
    previous: SyncPayload?,
): SyncPayload? = when (dirty.kind) {
    SyncKind.PROFILE -> profile(dirty.syncId)?.let {
        val old = previous as? SyncPayload.Profile
        SyncPayload.Profile(
            if (dirty.nameChanged || old == null) it.name else old.name,
            it.rules(),
        )
    }
    SyncKind.LABEL -> label(dirty.syncId)?.let {
        val old = previous as? SyncPayload.Label
        SyncPayload.Label(
            if (dirty.nameChanged || old == null) it.name else old.name,
            it.colorIndex, it.orderIndex, it.useDefaultTimeProfile,
            if (dirty.referenceChanged || old == null) {
                it.timerProfileName?.let { name -> profileByName(name)?.syncId }
            } else {
                old.profileId
            },
            it.rules(), it.isArchived,
        )
    }
    SyncKind.SESSION -> session(dirty.syncId)?.let {
        val old = previous as? SyncPayload.Session
        SyncPayload.Session(
            it.timestamp, it.duration, it.interruptions,
            if (dirty.referenceChanged || old == null) {
                labelByName(it.labelName)?.syncId ?: SyncSchema.DEFAULT_LABEL_ID
            } else {
                old.labelId
            },
            it.notes, it.isWork, it.timingJson,
        )
    }
}

internal suspend fun SyncDao.project(changed: Set<Pair<SyncKind, String>>) {
    val profilesChanged = changed.any { it.first == SyncKind.PROFILE }
    val labelsChanged = changed.any { it.first == SyncKind.LABEL }
    val sessions = changed.filter { it.first == SyncKind.SESSION }.mapNotNull { (kind, id) -> entry(kind, id) }
        .associateByTo(mutableMapOf(), SyncEntry::syncId)

    if (profilesChanged) projectProfiles()
    if (profilesChanged || labelsChanged) {
        val affectedLabels = projectLabels(profiles().associate { requireNotNull(it.syncId) to it.name })
        for (id in affectedLabels) {
            for (entry in sessionsReferencing(id)) sessions[entry.syncId] = entry
        }
    }
    for (entry in sessions.values) {
        val payload = entry.decodedPayload() as? SyncPayload.Session
        if (payload == null) {
            removeSession(entry.syncId)
        } else {
            val existing = session(entry.syncId)
            val label = label(payload.labelId) ?: requireNotNull(label(SyncSchema.DEFAULT_LABEL_ID))
            val updated = LocalSession(
                id = existing?.id ?: 0,
                timestamp = payload.timestamp,
                duration = payload.duration,
                interruptions = payload.interruptions,
                labelName = label.name,
                notes = payload.notes,
                isWork = payload.isWork,
                isArchived = label.isArchived,
                timingJson = payload.timingJson,
                syncId = entry.syncId,
            )
            if (updated != existing) writeSession(updated)
        }
    }
}

private suspend fun SyncDao.projectProfiles() {
    val payloads = liveEntries(SyncKind.PROFILE).associate { it.syncId to it.decodedPayload() as SyncPayload.Profile }
    val names = allocateNames(payloads.mapValues { it.value.name })
    val existing = profiles().associateBy { requireNotNull(it.syncId) }
    for (removed in existing.keys - payloads.keys) removeProfile(removed)
    stageRenames(existing.mapValues { it.value.name }, names, ::renameProfile)
    for ((id, payload) in payloads) {
        val name = names.getValue(id)
        val rules = payload.rules
        val updated = LocalTimerProfile(
            name, rules.isCountdown, rules.workDuration, rules.isBreakEnabled, rules.breakDuration,
            rules.isLongBreakEnabled, rules.longBreakDuration, rules.sessionsBeforeLongBreak, rules.workBreakRatio, id,
        )
        if (updated != existing[id]) writeProfile(updated)
    }
}

private suspend fun SyncDao.projectLabels(profileNames: Map<String, String>): Set<String> {
    val payloads = liveEntries(SyncKind.LABEL).associate { it.syncId to it.decodedPayload() as SyncPayload.Label }
    val names = allocateNames(payloads.mapValues { it.value.name })
    val existing = labels().associateBy { requireNotNull(it.syncId) }
    val removed = existing.keys - payloads.keys
    for (id in removed) removeLabel(id)
    stageRenames(existing.mapValues { it.value.name }, names, ::renameLabel)
    val affected = removed.toMutableSet()
    for ((id, payload) in payloads) {
        val name = names.getValue(id)
        val rule = payload.rules
        val old = existing[id]
        val updated = LocalLabel(
            name, payload.colorIndex, payload.orderIndex, payload.useDefaultTimeProfile, profileNames[payload.profileId],
            rule.isCountdown, rule.workDuration, rule.isBreakEnabled, rule.breakDuration, rule.isLongBreakEnabled,
            rule.longBreakDuration, rule.sessionsBeforeLongBreak, rule.workBreakRatio, payload.isArchived, id,
        )
        if (updated != old) writeLabel(updated)
        if (old == null || old.name != updated.name || old.isArchived != updated.isArchived) affected += id
    }
    return affected
}

// Vacate all moving keys before assigning the final names. Both passes use UPDATE so
// Room's existing foreign keys follow renamed labels and profiles in the same transaction.
private suspend fun stageRenames(
    existing: Map<String, String>,
    desired: Map<String, String>,
    rename: suspend (String, String) -> Unit,
) {
    val moving = desired.filter { (id, name) -> id in existing && existing[id] != name }
    val occupied = (existing.values + desired.values).toMutableSet()
    for (id in moving.keys.sorted()) {
        var temporary = "\u0001sync:$id"
        while (!occupied.add(temporary)) temporary += "_"
        rename(id, temporary)
    }
    for ((id, name) in moving) rename(id, name)
}

// Equal requested names coexist; a stable ID chooses the unsuffixed name. Reserve all
// requested names first, including names that already look like a conflict suffix.
internal fun allocateNames(requested: Map<String, String>): Map<String, String> {
    val occupied = requested.values.toMutableSet()
    val result = mutableMapOf<String, String>()
    for ((name, contenders) in requested.entries.groupBy { it.value }.entries.sortedBy { it.key }) {
        val ids = contenders.map { it.key }.sorted()
        result[ids.first()] = name
        for (id in ids.drop(1)) {
            var candidate = "$name · $id"
            while (!occupied.add(candidate)) candidate += "_"
            result[id] = candidate
        }
    }
    return result
}

internal suspend fun SyncDao.ensureDefaultLabel() {
    if (label(SyncSchema.DEFAULT_LABEL_ID) != null) return
    val defaults = Label.defaultLabel()
    val rules = defaults.timerProfile
    writeLabel(
        LocalLabel(
            name = defaults.name,
            colorIndex = defaults.colorIndex,
            orderIndex = defaults.orderIndex,
            useDefaultTimeProfile = defaults.useDefaultTimeProfile,
            timerProfileName = rules.name?.let { profileByName(it)?.name },
            isCountdown = rules.isCountdown,
            workDuration = rules.workDuration,
            isBreakEnabled = rules.isBreakEnabled,
            breakDuration = rules.breakDuration,
            isLongBreakEnabled = rules.isLongBreakEnabled,
            longBreakDuration = rules.longBreakDuration,
            sessionsBeforeLongBreak = rules.sessionsBeforeLongBreak,
            workBreakRatio = rules.workBreakRatio,
            isArchived = false,
            syncId = SyncSchema.DEFAULT_LABEL_ID,
        ),
    )
}

private fun LocalTimerProfile.rules() = SyncTimerRules(
    isCountdown, workDuration, isBreakEnabled, breakDuration, isLongBreakEnabled, longBreakDuration,
    sessionsBeforeLongBreak, workBreakRatio,
)

private fun LocalLabel.rules() = SyncTimerRules(
    isCountdown, workDuration, isBreakEnabled, breakDuration, isLongBreakEnabled, longBreakDuration,
    sessionsBeforeLongBreak, workBreakRatio,
)

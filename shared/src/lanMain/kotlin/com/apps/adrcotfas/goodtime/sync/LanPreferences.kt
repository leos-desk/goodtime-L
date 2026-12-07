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
package com.apps.adrcotfas.goodtime.sync

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class SavedLanState(
    val options: LanOptions = LanOptions(),
    val peers: List<PairedLanPeer> = emptyList(),
    val log: List<LanLogEntry> = emptyList(),
)

interface LanPreferences {
    suspend fun read(): SavedLanState
    suspend fun change(update: (SavedLanState) -> SavedLanState): SavedLanState
}

class DataStoreLanPreferences(private val preferences: DataStore<Preferences>) : LanPreferences {
    private val key = stringPreferencesKey("goodtimeLanSync")
    private val format = Json { ignoreUnknownKeys = true }

    override suspend fun read() = decode(preferences.data.first())

    override suspend fun change(update: (SavedLanState) -> SavedLanState): SavedLanState =
        decode(preferences.edit { it[key] = format.encodeToString(update(decode(it))) })

    private fun decode(preferences: Preferences): SavedLanState =
        preferences[key]?.let { format.decodeFromString<SavedLanState>(it) } ?: SavedLanState()
}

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

package com.apps.adrcotfas.goodtime.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import java.awt.event.KeyEvent
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class DesktopWindowBounds(val x: Float, val y: Float, val width: Float, val height: Float)

@Serializable
enum class UltraMiniStyle { Matte, Transparent }

@Serializable
enum class UltraMiniTone { LightDigits, DarkDigits }

@Serializable
enum class DesktopLanguage { System, SimplifiedChinese, English }

@Serializable
enum class DesktopTimerWindowSwitch { Off, Mini, UltraMini }

@Serializable
data class DesktopShortcut(
    val key: Int,
    val ctrl: Boolean = false,
    val alt: Boolean = false,
    val shift: Boolean = false,
    val win: Boolean = false,
)

@Serializable
enum class DesktopShortcutAction(val defaultShortcut: DesktopShortcut) {
    ToggleTimer(DesktopShortcut(KeyEvent.VK_SPACE)),
    ToggleMini(DesktopShortcut(KeyEvent.VK_M)),
    ToggleFull(DesktopShortcut(KeyEvent.VK_F)),
    RestoreStandard(DesktopShortcut(KeyEvent.VK_ESCAPE));

    val defaultGlobalShortcut: DesktopShortcut
        get() = defaultShortcut.copy(
            key = if (this == ToggleMini) KeyEvent.VK_F7 else defaultShortcut.key,
            ctrl = true,
            alt = true,
        )
}

@Serializable
data class DesktopWindowPreferences(
    val closeToTray: Boolean = true,
    val miniAlwaysOnTop: Boolean = true,
    val rememberWindow: Boolean = true,
    val ultraMiniStyle: UltraMiniStyle = UltraMiniStyle.Matte,
    val ultraMiniTone: UltraMiniTone = UltraMiniTone.LightDigits,
    val timerScalePercent: Int = 100,
    val standardBounds: DesktopWindowBounds? = null,
    val miniBounds: DesktopWindowBounds? = null,
    val reminderEnabled: Boolean? = null,
    val reminderDays: List<Int>? = null,
    val shortcuts: Map<DesktopShortcutAction, DesktopShortcut> = emptyMap(),
    val globalShortcutsEnabled: Boolean = true,
    val globalShortcuts: Map<DesktopShortcutAction, DesktopShortcut> = emptyMap(),
    val language: DesktopLanguage = DesktopLanguage.System,
    val standardAlwaysOnTop: Boolean = false,
    val timerWindowSwitch: DesktopTimerWindowSwitch = DesktopTimerWindowSwitch.Off,
) {
    fun shortcut(action: DesktopShortcutAction): DesktopShortcut = shortcuts[action] ?: action.defaultShortcut

    fun globalShortcut(action: DesktopShortcutAction): DesktopShortcut =
        globalShortcuts[action] ?: action.defaultGlobalShortcut
}

class DesktopWindowSettings internal constructor(private val dataStore: DataStore<Preferences>) {
    private val key = stringPreferencesKey("desktopWindowPreferences")
    private val json = Json { ignoreUnknownKeys = true }

    val settings = dataStore.data.map(::decode).distinctUntilChanged()

    suspend fun update(transform: (DesktopWindowPreferences) -> DesktopWindowPreferences) {
        dataStore.edit { preferences ->
            preferences[key] = json.encodeToString(transform(decode(preferences)))
        }
    }

    private fun decode(preferences: Preferences): DesktopWindowPreferences =
        preferences[key]?.let { json.decodeFromString(it) } ?: DesktopWindowPreferences()
}

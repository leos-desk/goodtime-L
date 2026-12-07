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
import com.apps.adrcotfas.goodtime.data.local.DatabaseHolder
import com.apps.adrcotfas.goodtime.data.sync.SyncStore
import com.apps.adrcotfas.goodtime.di.IO_SCOPE
import com.apps.adrcotfas.goodtime.di.SETTINGS_NAME
import java.nio.file.Path
import org.koin.core.qualifier.named
import org.koin.dsl.module
import org.koin.dsl.onClose

val desktopLanModule = module {
    single(createdAtStart = true) {
        val root = get<Path>()
        LanSyncEngine(
            get(named(IO_SCOPE)), SyncStore(get<DatabaseHolder>()),
            DataStoreLanPreferences(get<DataStore<Preferences>>(named(SETTINGS_NAME))),
            { desktopLanIdentity(root) }, ::DesktopLanDiscovery,
            LanDevice(System.getenv("COMPUTERNAME") ?: "Windows", LanPlatform.Windows),
        ).also { it.setAvailable(true) }
    } onClose { it?.close() }
}

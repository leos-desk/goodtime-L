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

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.apps.adrcotfas.goodtime.data.local.DatabaseHolder
import com.apps.adrcotfas.goodtime.data.sync.SyncStore
import com.apps.adrcotfas.goodtime.di.IO_SCOPE
import com.apps.adrcotfas.goodtime.di.SETTINGS_NAME
import org.koin.core.qualifier.named
import org.koin.dsl.module

const val LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
fun Context.hasLanAccess(): Boolean = Build.VERSION.SDK_INT < 37 ||
    checkSelfPermission(LOCAL_NETWORK_PERMISSION) == PackageManager.PERMISSION_GRANTED

val androidLanModule = module {
    single<LanPreferences> { DataStoreLanPreferences(get<DataStore<Preferences>>(named(SETTINGS_NAME))) }
    single {
        val context = get<Context>().applicationContext
        LanSyncEngine(
            get(named(IO_SCOPE)), SyncStore(get<DatabaseHolder>()), get<LanPreferences>(),
            ::androidLanIdentity, { AndroidLanDiscovery(context) },
            LanDevice(Build.MODEL.orEmpty(), LanPlatform.Android),
        )
    }
}

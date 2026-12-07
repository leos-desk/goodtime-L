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

package com.apps.adrcotfas.goodtime.desktop

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.apps.adrcotfas.goodtime.data.settings.AppSettings
import com.apps.adrcotfas.goodtime.data.settings.BackupSettings
import com.apps.adrcotfas.goodtime.data.settings.UiSettings
import com.apps.adrcotfas.goodtime.data.settings.isDarkTheme
import com.apps.adrcotfas.goodtime.ui.ApplicationTheme

internal val desktopDefaults = AppSettings(
    uiSettings = UiSettings(trueBlackMode = true),
    backupSettings = BackupSettings(autoBackupEnabled = true),
)

internal data class DesktopPalette(
    val background: Color,
    val focusBackground: Color,
    val panel: Color,
    val raisedPanel: Color,
    val control: Color,
    val ink: Color,
    val sub: Color,
    val primary: Color,
    val onPrimary: Color,
    val border: Color,
    val divider: Color,
    val error: Color,
)

private val dark = DesktopPalette(
    Color.Black, Color(0xFF0F1512), Color(0xFF0A0F0D), Color(0xFF171D1A), Color(0xFF252B28),
    Color(0xFFDEE4DF), Color(0xFFBFC9C3), Color(0xFF89D6B8), Color(0xFF003829),
    Color(0xFF404944), Color(0xFF252B28), Color(0xFFFFB4AB),
)

private val light = DesktopPalette(
    Color(0xFFF5FBF6), Color(0xFFF5FBF6), Color(0xFFEFF5F0), Color(0xFFE9EFEA), Color(0xFFE4EAE5),
    Color(0xFF171D1A), Color(0xFF404944), Color(0xFF176B53), Color.White,
    Color(0xFFBFC9C3), Color(0xFFDEE4DF), Color(0xFFBA1A1A),
)

internal val DesktopPalette.focusRailDivider
    get() = if (background == Color.Black) Color(0xFF232323) else divider

internal val DesktopPalette.emptyTimelineTrack
    get() = if (background == Color.Black) Color(0xFF303633) else divider

internal fun DesktopPalette.focusNavigationBackground(active: Boolean, hovered: Boolean): Color = when {
    active -> if (background == Color.Black) Color(0xFF191919) else Color(0xFFEBEBEB)
    hovered -> if (background == Color.Black) Color(0xFF121212) else Color(0xFFE6E6E6)
    else -> Color.Transparent
}

internal val LocalDesktopPalette = staticCompositionLocalOf { dark }

@Composable
internal fun desktopPalette(settings: UiSettings): DesktopPalette {
    val useDarkTheme = settings.themePreference.isDarkTheme(isSystemInDarkTheme())
    return when {
        !useDarkTheme -> light
        settings.trueBlackMode -> dark.copy(focusBackground = dark.background)
        else -> dark
    }
}

@Composable
internal fun DesktopTheme(settings: UiSettings, content: @Composable () -> Unit) {
    val colors = desktopPalette(settings)
    CompositionLocalProvider(LocalDesktopPalette provides colors) {
        ApplicationTheme(darkTheme = colors.background == Color.Black, content = content)
    }
}

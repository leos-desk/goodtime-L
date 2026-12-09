// SPDX-License-Identifier: GPL-3.0-or-later
package com.apps.adrcotfas.goodtime.desktop

import androidx.compose.runtime.staticCompositionLocalOf
import com.apps.adrcotfas.goodtime.data.settings.DesktopLanguage
import java.util.Locale
import java.util.ResourceBundle

internal val LocalDesktopLocale = staticCompositionLocalOf { Locale.getDefault() }

internal fun desktopLocale(language: DesktopLanguage, system: Locale = Locale.getDefault()): Locale =
    when (language) {
        DesktopLanguage.SimplifiedChinese -> Locale.SIMPLIFIED_CHINESE
        DesktopLanguage.English -> Locale.ENGLISH
        DesktopLanguage.System -> when (system.language) {
            "zh" -> Locale.SIMPLIFIED_CHINESE
            "en" -> system
            else -> Locale.ENGLISH
        }
    }

private val englishDesktopText by lazy {
    ResourceBundle.getBundle("desktop_text", Locale.ENGLISH)
}

private val desktopTextArgument = Regex("\\{(\\d+)\\}")

internal fun desktopText(source: String, vararg arguments: Any?): String {
    val template = if (Locale.getDefault().language == "en" && englishDesktopText.containsKey(source)) {
        englishDesktopText.getString(source)
    } else {
        source
    }
    return if (arguments.isEmpty()) template else desktopTextArgument.replace(template) { match ->
        arguments[match.groupValues[1].toInt()].toString()
    }
}

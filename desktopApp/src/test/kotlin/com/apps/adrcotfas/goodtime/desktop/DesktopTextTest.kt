// SPDX-License-Identifier: GPL-3.0-or-later
package com.apps.adrcotfas.goodtime.desktop

import com.apps.adrcotfas.goodtime.data.settings.DesktopLanguage
import com.apps.adrcotfas.goodtime.data.settings.DesktopWindowPreferences
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopTextTest {
    @Test
    fun usesSupportedLanguagesAndDefaultsExistingPreferencesToSystem() {
        val previousPreferences = Json.decodeFromString<DesktopWindowPreferences>("{}")
        assertEquals(DesktopLanguage.System, previousPreferences.language)
        assertEquals(Locale.SIMPLIFIED_CHINESE, desktopLocale(DesktopLanguage.System, Locale.TRADITIONAL_CHINESE))
        assertEquals(Locale.UK, desktopLocale(DesktopLanguage.System, Locale.UK))
        assertEquals(Locale.ENGLISH, desktopLocale(DesktopLanguage.System, Locale.JAPANESE))
        assertEquals(Locale.SIMPLIFIED_CHINESE, desktopLocale(DesktopLanguage.SimplifiedChinese, Locale.UK))
        assertEquals(Locale.ENGLISH, desktopLocale(DesktopLanguage.English, Locale.SIMPLIFIED_CHINESE))
    }

    @Test
    fun translatesInterfaceTextWithoutTranslatingRecordValues() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.ENGLISH)
            assertEquals("Language", desktopText("语言"))
            assertEquals("Search labels", desktopText("搜索标签"))
            assertEquals("Last synced 昨晚", desktopText("上次同步 {0}", "昨晚"))
            Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
            assertEquals("语言", desktopText("语言"))
            assertEquals("搜索标签", desktopText("搜索标签"))
            assertEquals("上次同步 昨晚", desktopText("上次同步 {0}", "昨晚"))
        } finally {
            Locale.setDefault(previous)
        }
    }
}

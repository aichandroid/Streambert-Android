package com.streambert.android.core.i18n

import com.streambert.android.feature.settings.SettingsViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppStringsTest {

    @Test
    fun `normalizeAppLanguageCode normalizes en id in and unsupported codes like de`() {
        assertEquals("en", normalizeAppLanguageCode("en"))
        assertEquals("en", normalizeAppLanguageCode("EN-US".substringBefore('-')))
        assertEquals("id", normalizeAppLanguageCode("id"))
        assertEquals("id", normalizeAppLanguageCode("in"))
        assertEquals("id", normalizeAppLanguageCode("IN"))
        assertEquals("en", normalizeAppLanguageCode("de"))
        assertEquals("en", normalizeAppLanguageCode(""))
        assertEquals("en", normalizeAppLanguageCode(null))
    }

    @Test
    fun `appStringsFor returns distinct English and Indonesian UI strings`() {
        val en = appStringsFor("en")
        val id = appStringsFor("id")
        val inCode = appStringsFor("in")
        val legacyGerman = appStringsFor("de")

        assertEquals("en", en.languageCode)
        assertEquals("id", id.languageCode)
        assertEquals(id, inCode)
        assertEquals(en, legacyGerman)
        assertNotEquals(en.homePopularMovies, id.homePopularMovies)
        assertEquals("Home", en.tabHome)
        assertEquals("Beranda", id.tabHome)
    }

    @Test
    fun `UI_LANGUAGES only offers English and Indonesian with no German option`() {
        val codes = SettingsViewModel.UI_LANGUAGES.map { it.code }
        assertEquals(listOf("en", "id"), codes)
        assertFalse(codes.contains("de"))
        assertTrue(SettingsViewModel.UI_LANGUAGES.any { it.label == "English" })
    }
}

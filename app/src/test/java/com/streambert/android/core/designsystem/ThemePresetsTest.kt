package com.streambert.android.core.designsystem

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemePresetsTest {

    @Test
    fun resolveAllSixThemePresetsAndFallback() {
        val amoled = resolveStreambertPalette("amoled", "red")
        assertEquals(Color(0xFF000000), amoled.background)
        assertFalse(amoled.isLight)

        val mocha = resolveStreambertPalette("mocha", "blue")
        assertEquals(Color(0xFF0E0B09), mocha.background)
        assertEquals(Color(0xFF2563EB), mocha.accent)

        val slate = resolveStreambertPalette("slate", "purple")
        assertEquals(Color(0xFF0D1117), slate.background)
        assertEquals(Color(0xFF7C3AED), slate.accent)

        val light = resolveStreambertPalette("light", "green")
        assertEquals(Color(0xFFEBEBED), light.background)
        assertTrue(light.isLight)

        val customOverride = StreambertPalette(
            themeId = "custom",
            accentId = "red",
            background = Color(0xFF121212),
            surface = Color(0xFF1E1E1E),
            surface2 = Color(0xFF282828),
            surface3 = Color(0xFF333333),
            border = Color(0xFF444444),
            text = Color(0xFFEEEEEE),
            text2 = Color(0xFFBBBBBB),
            text3 = Color(0xFF777777),
            accent = Color(0xFFE50914),
            accent2 = Color(0xFFFF1A24),
            accentDim = Color(0xFFE50914).copy(alpha = 0.15f),
            isLight = false,
        )
        val custom = resolveStreambertPalette("custom", "pink", customOverride)
        assertEquals(Color(0xFF121212), custom.background)
        assertEquals(Color(0xFFDB2777), custom.accent)

        val unknownFallback = resolveStreambertPalette("unknown-theme", "unknown-accent")
        assertEquals(ThemePreset.DARK.id, unknownFallback.themeId)
        assertEquals(AccentPreset.RED.id, unknownFallback.accentId)
    }

    @Test
    fun allSixAccentPresetsMapToMaterialColorScheme() {
        val expectedColors = mapOf(
            "red" to Color(0xFFE50914),
            "blue" to Color(0xFF2563EB),
            "purple" to Color(0xFF7C3AED),
            "green" to Color(0xFF059669),
            "orange" to Color(0xFFD97706),
            "pink" to Color(0xFFDB2777),
        )

        expectedColors.forEach { (id, color) ->
            val palette = resolveStreambertPalette("dark", id)
            val scheme = toMaterialColorScheme(palette)
            assertEquals(color, scheme.primary)
            assertEquals(ThemePreset.DARK.background, scheme.background)
        }

        val lightScheme = toMaterialColorScheme(resolveStreambertPalette("light", "red"))
        assertEquals(ThemePreset.LIGHT.background, lightScheme.background)
        assertEquals(ThemePreset.LIGHT.text, lightScheme.onBackground)
    }
}

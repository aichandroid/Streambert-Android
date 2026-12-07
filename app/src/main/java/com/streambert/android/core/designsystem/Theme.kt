package com.streambert.android.core.designsystem

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

enum class ThemePreset(
    val id: String,
    val label: String,
    val background: Color,
    val surface: Color,
    val surface2: Color,
    val surface3: Color,
    val border: Color,
    val text: Color,
    val text2: Color,
    val text3: Color,
    val isLight: Boolean,
) {
    DARK(
        id = "dark",
        label = "Dark",
        background = Color(0xFF0A0A0A),
        surface = Color(0xFF111111),
        surface2 = Color(0xFF1A1A1A),
        surface3 = Color(0xFF222222),
        border = Color(0xFF2A2A2A),
        text = Color(0xFFF0F0F0),
        text2 = Color(0xFFC0C0C0),
        text3 = Color(0xFF909090),
        isLight = false,
    ),
    AMOLED(
        id = "amoled",
        label = "AMOLED",
        background = Color(0xFF000000),
        surface = Color(0xFF080808),
        surface2 = Color(0xFF111111),
        surface3 = Color(0xFF181818),
        border = Color(0xFF1F1F1F),
        text = Color(0xFFFFFFFF),
        text2 = Color(0xFFCCCCCC),
        text3 = Color(0xFF888888),
        isLight = false,
    ),
    MOCHA(
        id = "mocha",
        label = "Mocha",
        background = Color(0xFF0E0B09),
        surface = Color(0xFF1A1410),
        surface2 = Color(0xFF231C16),
        surface3 = Color(0xFF2E251D),
        border = Color(0xFF3A2E24),
        text = Color(0xFFF0E8DF),
        text2 = Color(0xFFC4B09A),
        text3 = Color(0xFF8A7060),
        isLight = false,
    ),
    SLATE(
        id = "slate",
        label = "Slate",
        background = Color(0xFF0D1117),
        surface = Color(0xFF161B22),
        surface2 = Color(0xFF1F2937),
        surface3 = Color(0xFF273344),
        border = Color(0xFF30363D),
        text = Color(0xFFE6EDF3),
        text2 = Color(0xFF8B949E),
        text3 = Color(0xFF6E7681),
        isLight = false,
    ),
    LIGHT(
        id = "light",
        label = "Light",
        background = Color(0xFFEBEBED),
        surface = Color(0xFFF8F8FA),
        surface2 = Color(0xFFEEEEF0),
        surface3 = Color(0xFFE2E2E5),
        border = Color(0xFFC8C8CC),
        text = Color(0xFF111113),
        text2 = Color(0xFF3A3A40),
        text3 = Color(0xFF6B6B74),
        isLight = true,
    ),
    CUSTOM(
        id = "custom",
        label = "Custom",
        background = Color(0xFF0A0A0A),
        surface = Color(0xFF111111),
        surface2 = Color(0xFF1A1A1A),
        surface3 = Color(0xFF222222),
        border = Color(0xFF2A2A2A),
        text = Color(0xFFF0F0F0),
        text2 = Color(0xFFC0C0C0),
        text3 = Color(0xFF909090),
        isLight = false,
    );

    companion object {
        fun fromId(id: String?): ThemePreset =
            entries.firstOrNull { it.id == id } ?: DARK
    }
}

enum class AccentPreset(
    val id: String,
    val label: String,
    val color: Color,
    val color2: Color,
    val hex: String,
) {
    RED("red", "Red", Color(0xFFE50914), Color(0xFFFF1A24), "E50914"),
    BLUE("blue", "Blue", Color(0xFF2563EB), Color(0xFF3B82F6), "2563EB"),
    PURPLE("purple", "Purple", Color(0xFF7C3AED), Color(0xFF8B5CF6), "7C3AED"),
    GREEN("green", "Green", Color(0xFF059669), Color(0xFF10B981), "059669"),
    ORANGE("orange", "Orange", Color(0xFFD97706), Color(0xFFF59E0B), "D97706"),
    PINK("pink", "Pink", Color(0xFFDB2777), Color(0xFFEC4899), "DB2777");

    val dim: Color
        get() = color.copy(alpha = 0.15f)

    companion object {
        fun fromId(id: String?): AccentPreset =
            entries.firstOrNull { it.id == id } ?: RED
    }
}

@Immutable
data class StreambertPalette(
    val themeId: String,
    val accentId: String,
    val background: Color,
    val surface: Color,
    val surface2: Color,
    val surface3: Color,
    val border: Color,
    val text: Color,
    val text2: Color,
    val text3: Color,
    val accent: Color,
    val accent2: Color,
    val accentDim: Color,
    val isLight: Boolean,
)

val LocalStreambertPalette = staticCompositionLocalOf {
    resolveStreambertPalette(ThemePreset.DARK.id, AccentPreset.RED.id)
}

fun resolveStreambertPalette(
    themeId: String,
    accentId: String,
    customPalette: StreambertPalette? = null,
): StreambertPalette {
    val accent = AccentPreset.fromId(accentId)
    if (themeId == ThemePreset.CUSTOM.id && customPalette != null) {
        return customPalette.copy(
            themeId = ThemePreset.CUSTOM.id,
            accentId = accent.id,
            accent = accent.color,
            accent2 = accent.color2,
            accentDim = accent.dim,
        )
    }
    val preset = ThemePreset.fromId(themeId)
    return StreambertPalette(
        themeId = preset.id,
        accentId = accent.id,
        background = preset.background,
        surface = preset.surface,
        surface2 = preset.surface2,
        surface3 = preset.surface3,
        border = preset.border,
        text = preset.text,
        text2 = preset.text2,
        text3 = preset.text3,
        accent = accent.color,
        accent2 = accent.color2,
        accentDim = accent.dim,
        isLight = preset.isLight,
    )
}

fun toMaterialColorScheme(palette: StreambertPalette): ColorScheme {
    return if (palette.isLight) {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = Color.White,
            primaryContainer = palette.accentDim,
            onPrimaryContainer = palette.accent,
            secondary = palette.accent2,
            onSecondary = Color.White,
            secondaryContainer = palette.surface2,
            onSecondaryContainer = palette.text,
            background = palette.background,
            onBackground = palette.text,
            surface = palette.surface,
            onSurface = palette.text,
            surfaceVariant = palette.surface2,
            onSurfaceVariant = palette.text2,
            surfaceContainerLowest = palette.background,
            surfaceContainerLow = palette.surface,
            surfaceContainer = palette.surface2,
            surfaceContainerHigh = palette.surface3,
            surfaceContainerHighest = palette.surface3,
            outline = palette.border,
            outlineVariant = palette.border,
            error = Color(0xFFDC2626),
            onError = Color.White,
        )
    } else {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = Color.White,
            primaryContainer = palette.accentDim,
            onPrimaryContainer = palette.accent2,
            secondary = palette.accent2,
            onSecondary = Color.White,
            secondaryContainer = palette.surface2,
            onSecondaryContainer = palette.text,
            background = palette.background,
            onBackground = palette.text,
            surface = palette.surface,
            onSurface = palette.text,
            surfaceVariant = palette.surface2,
            onSurfaceVariant = palette.text2,
            surfaceContainerLowest = palette.background,
            surfaceContainerLow = palette.surface,
            surfaceContainer = palette.surface2,
            surfaceContainerHigh = palette.surface3,
            surfaceContainerHighest = palette.surface3,
            outline = palette.border,
            outlineVariant = palette.border,
            error = Color(0xFFFF4D4F),
            onError = Color.White,
        )
    }
}

@Composable
fun StreambertTheme(
    themeId: String = ThemePreset.DARK.id,
    accentId: String = AccentPreset.RED.id,
    customPalette: StreambertPalette? = null,
    content: @Composable () -> Unit,
) {
    val palette = resolveStreambertPalette(
        themeId = themeId,
        accentId = accentId,
        customPalette = customPalette,
    )
    val colorScheme = toMaterialColorScheme(palette)
    CompositionLocalProvider(LocalStreambertPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content,
        )
    }
}

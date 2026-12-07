package com.streambert.android

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.streambert.android.core.designsystem.StreambertTheme
import com.streambert.android.core.i18n.AppLanguageHolder
import com.streambert.android.core.i18n.LocalAppStrings
import com.streambert.android.core.i18n.appStringsFor
import com.streambert.android.core.i18n.normalizeAppLanguageCode
import com.streambert.android.core.storage.AppearanceSettings
import com.streambert.android.feature.setup.SetupViewModel
import com.streambert.android.navigation.StreambertRoot

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as StreambertApp).appContainer

        setContent {
            val loadedAppearance by container.userPreferencesRepository.appearance
                .collectAsStateWithLifecycle(initialValue = null)
            val appearance = loadedAppearance ?: AppearanceSettings()
            val setupViewModel: SetupViewModel = viewModel(
                factory = container.setupViewModelFactory,
            )

            LaunchedEffect(loadedAppearance?.appLanguage) {
                val lang = loadedAppearance?.appLanguage ?: return@LaunchedEffect
                AppLanguageHolder.currentLang = lang
                val currentTags = AppCompatDelegate.getApplicationLocales().toLanguageTags()
                val shouldSync = if (currentTags.isBlank()) {
                    lang == "id"
                } else {
                    normalizeAppLanguageCode(currentTags.substringBefore(',')) != lang
                }
                if (shouldSync) {
                    AppCompatDelegate.setApplicationLocales(
                        LocaleListCompat.forLanguageTags(lang),
                    )
                }
            }
            AppLanguageHolder.currentLang = appearance.appLanguage

            val baseDensity = LocalDensity.current
            val compactScale = if (appearance.compactMode) 0.92f else 1.0f
            val customDensity = Density(
                density = baseDensity.density * compactScale,
                fontScale = baseDensity.fontScale * appearance.fontScale.coerceIn(0.85f, 1.3f),
            )

            CompositionLocalProvider(
                LocalDensity provides customDensity,
                LocalAppStrings provides appStringsFor(appearance.appLanguage),
            ) {
                StreambertTheme(
                    themeId = appearance.themeId,
                    accentId = appearance.accentId,
                ) {
                    StreambertRoot(
                        setupViewModel = setupViewModel,
                        appContainer = container,
                    )
                }
            }
        }
    }
}

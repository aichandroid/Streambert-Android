package com.streambert.android

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.streambert.android.core.designsystem.StreambertTheme
import com.streambert.android.core.storage.AppearanceSettings
import com.streambert.android.feature.setup.SetupViewModel
import com.streambert.android.navigation.StreambertRoot

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as StreambertApp).appContainer

        setContent {
            val appearance by container.userPreferencesRepository.appearance
                .collectAsStateWithLifecycle(initialValue = AppearanceSettings())
            val setupViewModel: SetupViewModel = viewModel(
                factory = container.setupViewModelFactory,
            )

            val baseDensity = LocalDensity.current
            val compactScale = if (appearance.compactMode) 0.92f else 1.0f
            val customDensity = Density(
                density = baseDensity.density * compactScale,
                fontScale = baseDensity.fontScale * appearance.fontScale.coerceIn(0.85f, 1.3f),
            )

            CompositionLocalProvider(LocalDensity provides customDensity) {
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

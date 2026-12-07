package com.streambert.android.feature.player.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.streambert.android.core.designsystem.LocalStreambertPalette
import com.streambert.android.core.i18n.LocalAppStrings
import com.streambert.android.core.network.ActiveSkipInterval
import com.streambert.android.core.network.SkipIntervalType

@Composable
fun SkipIntervalButton(
    activeSkip: ActiveSkipInterval?,
    onSkip: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalStreambertPalette.current
    val strings = LocalAppStrings.current

    AnimatedVisibility(
        visible = activeSkip != null,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier,
    ) {
        val current = activeSkip ?: return@AnimatedVisibility
        val label = when (current.type) {
            SkipIntervalType.INTRO -> strings.skipIntroBtn
            SkipIntervalType.OUTRO -> strings.skipOutroBtn
        }

        Button(
            onClick = { onSkip(current.interval.endMs) },
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xCC121212),
                contentColor = Color.White,
            ),
            border = BorderStroke(1.dp, palette.accent2),
            shape = RoundedCornerShape(999.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.SkipNext,
                contentDescription = null,
                tint = palette.accent2,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

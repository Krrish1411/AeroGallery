package io.github.krrish1411.aerogallery.ui.welcome

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.ui.theme.Aero

data class WelcomeSlide(
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
)

val welcomeSlides = listOf(
    WelcomeSlide(
        icon = Icons.Outlined.Speed,
        title = "Instant Speed & Zero Bloat",
        subtitle = "Hard cache cap, 120fps grid, and universal viewing including lossless .jxl images.",
    ),
    WelcomeSlide(
        icon = Icons.Outlined.PlayCircleOutline,
        title = "Pro Studio & All-Format Video",
        subtitle = "Built-in GPU shader editor, 100+ compact micro-LUTs, Precision Cut & smooth playback.",
    ),
    WelcomeSlide(
        icon = Icons.Outlined.Lock,
        title = "True Offline Privacy",
        subtitle = "XChaCha20-Poly1305 encrypted vault, strict fingerprint/face lock, decoy vault, and zero trackers.",
    ),
)

@Composable
fun WelcomeSlideCard(
    slide: WelcomeSlide,
    modifier: Modifier = Modifier,
) {
    val colors = Aero.colors

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(84.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(colors.bgSurface)
                .border(1.dp, colors.borderHairline, RoundedCornerShape(24.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = slide.icon,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(38.dp),
            )
        }
        Spacer(Modifier.height(28.dp))
        Text(
            text = slide.title,
            style = MaterialTheme.typography.headlineSmall,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = slide.subtitle,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

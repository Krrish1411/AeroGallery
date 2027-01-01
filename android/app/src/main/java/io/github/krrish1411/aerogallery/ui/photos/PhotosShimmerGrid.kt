package io.github.krrish1411.aerogallery.ui.photos

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens

/**
 * Zero-flash launch skeleton grid shown while MediaStore performs its initial load.
 */
@Composable
fun PhotosShimmerGrid(
    columns: Int,
    modifier: Modifier = Modifier,
) {
    val colors = Aero.colors
    val reducedMotion = Aero.reducedMotion

    val pulseAlpha = if (reducedMotion) {
        0.65f
    } else {
        val transition = rememberInfiniteTransition(label = "shimmer")
        val alpha by transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 0.85f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 750),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "shimmerAlpha",
        )
        alpha
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(columns.coerceIn(2, 5)),
        modifier = modifier.fillMaxSize(),
        userScrollEnabled = false,
        contentPadding = PaddingValues(horizontal = AeroTokens.GridGap, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(AeroTokens.GridGap),
        verticalArrangement = Arrangement.spacedBy(AeroTokens.GridGap),
    ) {
        items(18) {
            Box(
                modifier = Modifier
                    .aspectRatio(1f)
                    .graphicsLayer { alpha = pulseAlpha }
                    .clip(RoundedCornerShape(AeroTokens.RadiusGridThumb))
                    .background(colors.bgSurfaceAlt),
            )
        }
    }
}

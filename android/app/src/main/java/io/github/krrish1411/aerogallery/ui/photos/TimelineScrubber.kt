package io.github.krrish1411.aerogallery.ui.photos

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Dedicated 48dp right-edge Timeline Scrubber lane.
 * Immediately consumes pointer-down events inside the 48dp lane so drags NEVER
 * leak through to [PhotoGridTile] underneath and accidentally open photos.
 */
@Composable
fun TimelineScrubber(
    monthLabels: List<String>,
    totalItemCount: Int,
    currentFraction: Float = 0f,
    onScrollToFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (monthLabels.size < 2) return
    val colors = Aero.colors
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current

    var trackHeightPx by remember { mutableFloatStateOf(1f) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var recentlyActive by remember { mutableStateOf(true) }
    var lastMonth by remember { mutableStateOf("") }
    var lastDispatchedIdx by remember { mutableIntStateOf(-1) }

    val displayFraction = if (isDragging) dragFraction else currentFraction.coerceIn(0f, 1f)
    val thumbHeightPx = with(density) { 48.dp.toPx() }
    val usableHeight = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
    val activeIdx = ((displayFraction * (monthLabels.size - 1)).roundToInt())
        .coerceIn(0, monthLabels.lastIndex)
    val activeLabel = monthLabels[activeIdx]

    LaunchedEffect(currentFraction, isDragging) {
        if (isDragging) {
            recentlyActive = true
        } else {
            recentlyActive = true
            delay(1500L)
            recentlyActive = false
        }
    }

    val handleAlpha by animateFloatAsState(
        targetValue = if (isDragging || recentlyActive) 1f else 0.35f,
        animationSpec = tween(durationMillis = 180),
        label = "scrubberAlpha",
    )

    fun dispatchIfChanged(f: Float) {
        val targetIdx = (f * (totalItemCount - 1).coerceAtLeast(1)).roundToInt()
        if (targetIdx != lastDispatchedIdx) {
            lastDispatchedIdx = targetIdx
            onScrollToFraction(f)
        }
    }

    Box(
        modifier = modifier
            .width(48.dp)
            .fillMaxHeight()
            .onSizeChanged { trackHeightPx = it.height.toFloat().coerceAtLeast(1f) }
            .pointerInput(monthLabels.size, totalItemCount) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = true)
                    down.consume()
                    isDragging = true
                    recentlyActive = true
                    lastDispatchedIdx = -1

                    val startF = (down.position.y / usableHeight).coerceIn(0f, 1f)
                    dragFraction = startF
                    dispatchIfChanged(startF)

                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                            ?: event.changes.firstOrNull()
                            ?: continue
                        change.consume()
                        val next = (change.position.y / usableHeight).coerceIn(0f, 1f)
                        dragFraction = next
                        val idx = (next * (monthLabels.size - 1)).roundToInt()
                            .coerceIn(0, monthLabels.lastIndex)
                        val month = monthLabels[idx]
                        if (month != lastMonth) {
                            lastMonth = month
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        dispatchIfChanged(next)
                    } while (event.changes.any { it.pressed })

                    isDragging = false
                }
            },
        contentAlignment = Alignment.TopEnd,
    ) {
        Row(
            modifier = Modifier
                .offset { IntOffset(0, (displayFraction * usableHeight).roundToInt()) }
                .padding(end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isDragging) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(AeroTokens.RadiusPill))
                        .background(colors.bgSurface)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = activeLabel,
                        style = MaterialTheme.typography.labelMedium.tnum(),
                        color = colors.textPrimary,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.width(8.dp))
            }

            Column(
                modifier = Modifier
                    .width(28.dp)
                    .height(48.dp)
                    .alpha(handleAlpha)
                    .clip(RoundedCornerShape(AeroTokens.RadiusPill))
                    .background(if (isDragging) colors.accent else colors.bgSurface),
                verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                repeat(3) {
                    Box(
                        modifier = Modifier
                            .width(10.dp)
                            .height(2.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(if (isDragging) colors.onAccent else colors.textSecondary),
                    )
                }
            }
        }
    }
}

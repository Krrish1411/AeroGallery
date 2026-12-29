package io.github.krrish1411.aerogallery.ui.photos

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import kotlin.math.roundToInt

/**
 * Right-edge Ultra-Fast Timeline Scrubber (DESIGN.md Section 5 & 6).
 * Shows floating Month/Year pill (tnum) and triggers subtle haptic tick on month changes.
 */
@Composable
fun TimelineScrubber(
    monthLabels: List<String>,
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
    var lastMonth by remember { mutableStateOf("") }

    val thumbHeightPx = with(density) { 48.dp.toPx() }
    val usableHeight = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
    val activeIdx = ((dragFraction * (monthLabels.size - 1)).roundToInt())
        .coerceIn(0, monthLabels.lastIndex)
    val activeLabel = monthLabels[activeIdx]

    Box(
        modifier = modifier
            .fillMaxHeight()
            .onSizeChanged { trackHeightPx = it.height.toFloat().coerceAtLeast(1f) }
            .pointerInput(monthLabels.size) {
                detectVerticalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        val f = (offset.y / usableHeight).coerceIn(0f, 1f)
                        dragFraction = f
                        onScrollToFraction(f)
                    },
                    onVerticalDrag = { _, dragAmount ->
                        val next = (dragFraction + dragAmount / usableHeight).coerceIn(0f, 1f)
                        dragFraction = next
                        val idx = (next * (monthLabels.size - 1)).roundToInt()
                            .coerceIn(0, monthLabels.lastIndex)
                        val month = monthLabels[idx]
                        if (month != lastMonth) {
                            lastMonth = month
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        onScrollToFraction(next)
                    },
                    onDragEnd = { isDragging = false },
                    onDragCancel = { isDragging = false },
                )
            },
        contentAlignment = Alignment.TopEnd,
    ) {
        Row(
            modifier = Modifier
                .offset { IntOffset(0, (dragFraction * usableHeight).roundToInt()) }
                .padding(end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isDragging) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(AeroTokens.RadiusPill))
                        .background(colors.bgSurface)
                        .border(1.dp, colors.borderHairline, RoundedCornerShape(AeroTokens.RadiusPill))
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

            Box(
                modifier = Modifier
                    .width(if (isDragging) 14.dp else 8.dp)
                    .height(48.dp)
                    .clip(RoundedCornerShape(AeroTokens.RadiusPill))
                    .background(if (isDragging) colors.accent else colors.textSecondary.copy(alpha = 0.45f)),
            )
        }
    }
}

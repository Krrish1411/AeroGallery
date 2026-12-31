package io.github.krrish1411.aerogallery.ui.photos

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.conflate
import kotlin.math.roundToInt

/**
 * Frame-throttled right-edge Timeline Scrubber (36dp hitbox).
 * Uses a conflated MutableStateFlow with 16ms frame pacing so dragging across 5K+ photos
 * never floods LazyVerticalGrid layout or Binder IPC.
 */
@Composable
fun TimelineScrubber(
    anchors: List<ScrubberAnchor>,
    totalEntries: Int,
    currentEntryIndex: Int = 0,
    onScrubbingChanged: (Boolean) -> Unit = {},
    onJumpToEntry: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (anchors.size < 2 || totalEntries < 2) return
    val colors = Aero.colors
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current

    var trackHeightPx by remember { mutableFloatStateOf(1f) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var recentlyActive by remember { mutableStateOf(true) }
    var lastMonth by remember { mutableStateOf("") }

    val dragFractionFlow = remember { MutableStateFlow<Float?>(null) }

    LaunchedEffect(dragFractionFlow, totalEntries) {
        dragFractionFlow
            .conflate()
            .collect { fraction ->
                if (fraction != null && totalEntries > 1) {
                    val target = (fraction * (totalEntries - 1)).roundToInt()
                        .coerceIn(0, totalEntries - 1)
                    onJumpToEntry(target)
                    delay(16L)
                }
            }
    }

    val currentFraction = (currentEntryIndex.toFloat() / (totalEntries - 1).coerceAtLeast(1))
        .coerceIn(0f, 1f)
    val displayFraction = if (isDragging) dragFraction else currentFraction
    val thumbHeightPx = with(density) { 46.dp.toPx() }
    val usableHeight = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)

    val activeEntryIdx = (displayFraction * (totalEntries - 1)).roundToInt()
        .coerceIn(0, totalEntries - 1)
    val activeAnchor = remember(anchors, activeEntryIdx) {
        anchors.lastOrNull { it.entryIndex <= activeEntryIdx } ?: anchors.first()
    }

    LaunchedEffect(currentEntryIndex, isDragging) {
        recentlyActive = true
        if (!isDragging) {
            delay(1500L)
            recentlyActive = false
        }
    }

    val handleAlpha by animateFloatAsState(
        targetValue = if (isDragging || recentlyActive) 1f else 0.30f,
        animationSpec = tween(durationMillis = 180),
        label = "scrubberAlpha",
    )

    val pillBg = if (colors.isDark) Color(0xD91E2028) else Color(0xE6FFFFFF)
    val pillBorder = if (colors.isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.10f)

    Box(
        modifier = modifier
            .width(36.dp)
            .fillMaxHeight()
            .onSizeChanged { trackHeightPx = it.height.toFloat().coerceAtLeast(1f) }
            .pointerInput(anchors.size, totalEntries) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = true)
                    down.consume()
                    isDragging = true
                    recentlyActive = true
                    onScrubbingChanged(true)
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)

                    try {
                        val startF = (down.position.y / usableHeight).coerceIn(0f, 1f)
                        dragFraction = startF
                        dragFractionFlow.value = startF

                        do {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: continue
                            change.consume()
                            val next = (change.position.y / usableHeight).coerceIn(0f, 1f)
                            dragFraction = next
                            dragFractionFlow.value = next

                            val targetIdx = (next * (totalEntries - 1)).roundToInt()
                                .coerceIn(0, totalEntries - 1)
                            val anchor = anchors.lastOrNull { it.entryIndex <= targetIdx }
                            if (anchor != null && anchor.monthYear != lastMonth) {
                                lastMonth = anchor.monthYear
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        } while (event.changes.any { it.pressed })
                    } finally {
                        dragFractionFlow.value = null
                        isDragging = false
                        onScrubbingChanged(false)
                    }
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
                        .background(pillBg)
                        .border(1.dp, pillBorder, RoundedCornerShape(AeroTokens.RadiusPill))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = activeAnchor.label,
                        style = MaterialTheme.typography.labelMedium.tnum(),
                        color = colors.textPrimary,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.width(8.dp))
            }

            Column(
                modifier = Modifier
                    .width(24.dp)
                    .height(46.dp)
                    .alpha(handleAlpha)
                    .clip(RoundedCornerShape(AeroTokens.RadiusPill))
                    .background(if (isDragging) colors.accent else pillBg)
                    .border(
                        width = if (isDragging) 0.dp else 1.dp,
                        color = pillBorder,
                        shape = RoundedCornerShape(AeroTokens.RadiusPill),
                    ),
                verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                repeat(3) {
                    Box(
                        modifier = Modifier
                            .width(9.dp)
                            .height(2.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(if (isDragging) colors.onAccent else colors.textSecondary),
                    )
                }
            }
        }
    }
}

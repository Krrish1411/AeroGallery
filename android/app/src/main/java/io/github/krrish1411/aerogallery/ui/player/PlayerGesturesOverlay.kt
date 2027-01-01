package io.github.krrish1411.aerogallery.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * VLC-grade touch gesture overlay (Phase 2 Task 2.4).
 * Uses `rememberUpdatedState` + a single axis-locked drag detector so active
 * gestures are never cancelled mid-drag by value updates.
 */
@Composable
fun PlayerGesturesOverlay(
    controlsLocked: Boolean,
    brightness: Float,
    volumeBoost: Float,
    onSingleTap: () -> Unit,
    onBrightnessChange: (Float) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onSeekDeltaMs: (Long) -> Unit,
    onHoldSpeedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var widthPx by remember { mutableFloatStateOf(1f) }
    var heightPx by remember { mutableFloatStateOf(1f) }
    var hudText by remember { mutableStateOf<String?>(null) }
    var isLongPressActive by remember { mutableStateOf(false) }
    var tapBadgeTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(tapBadgeTick) {
        if (tapBadgeTick > 0) {
            delay(700L)
            if (!isLongPressActive) hudText = null
        }
    }

    val currentBrightness by rememberUpdatedState(brightness)
    val currentVolumeBoost by rememberUpdatedState(volumeBoost)
    val currentOnSingleTap by rememberUpdatedState(onSingleTap)
    val currentOnBrightness by rememberUpdatedState(onBrightnessChange)
    val currentOnVolume by rememberUpdatedState(onVolumeChange)
    val currentOnSeek by rememberUpdatedState(onSeekDeltaMs)
    val currentOnHoldSpeed by rememberUpdatedState(onHoldSpeedChange)

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged {
                widthPx = it.width.toFloat().coerceAtLeast(1f)
                heightPx = it.height.toFloat().coerceAtLeast(1f)
            }
            .pointerInput(controlsLocked) {
                detectTapGestures(
                    onTap = { currentOnSingleTap() },
                    onDoubleTap = { offset ->
                        if (controlsLocked) return@detectTapGestures
                        if (offset.x < widthPx * 0.5f) {
                            currentOnSeek(-10_000L)
                            hudText = "-10s"
                        } else {
                            currentOnSeek(10_000L)
                            hudText = "+10s"
                        }
                        tapBadgeTick++
                    },
                    onLongPress = {
                        if (controlsLocked) return@detectTapGestures
                        isLongPressActive = true
                        currentOnHoldSpeed(true)
                        hudText = "2.0x Speed"
                    },
                    onPress = {
                        tryAwaitRelease()
                        if (!controlsLocked && isLongPressActive) {
                            isLongPressActive = false
                            currentOnHoldSpeed(false)
                            hudText = null
                        }
                    },
                )
            }
            .pointerInput(controlsLocked) {
                if (controlsLocked) return@pointerInput
                var axisLocked = 0 // 0 = unset, 1 = horizontal, 2 = vertical
                var startX = 0f
                var cumulativeSeekMs = 0L
                detectDragGestures(
                    onDragStart = { offset ->
                        axisLocked = 0
                        startX = offset.x
                        cumulativeSeekMs = 0L
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        if (axisLocked == 0) {
                            axisLocked = if (abs(dragAmount.x) > abs(dragAmount.y)) 1 else 2
                        }
                        if (axisLocked == 1) {
                            val deltaMs = (dragAmount.x * 140f).toLong()
                            cumulativeSeekMs += deltaMs
                            currentOnSeek(deltaMs)
                            val secs = cumulativeSeekMs / 1000L
                            hudText = if (secs >= 0L) "+${secs}s" else "${secs}s"
                        } else {
                            val delta = -dragAmount.y / heightPx
                            if (startX < widthPx * 0.5f) {
                                val next = (currentBrightness + delta).coerceIn(0.05f, 1f)
                                currentOnBrightness(next)
                                hudText = "Brightness ${(next * 100).roundToInt()}%"
                            } else {
                                val next = (currentVolumeBoost + delta * 1.4f).coerceIn(0f, 2f)
                                currentOnVolume(next)
                                hudText = "Volume ${(next * 100).roundToInt()}%"
                            }
                        }
                    },
                    onDragEnd = {
                        axisLocked = 0
                        hudText = null
                    },
                    onDragCancel = {
                        axisLocked = 0
                        hudText = null
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        hudText?.let { text ->
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(AeroTokens.RadiusPill))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge.tnum(),
                    color = Color.White,
                )
            }
        }
    }
}

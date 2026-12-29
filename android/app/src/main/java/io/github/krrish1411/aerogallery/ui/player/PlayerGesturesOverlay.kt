package io.github.krrish1411.aerogallery.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum
import kotlin.math.roundToInt

/**
 * VLC-grade touch gesture overlay (Phase 2 Task 2.4).
 * Left swipe = Brightness | Right swipe = Volume (boost to 200%) |
 * Horizontal swipe = Seek | Double-tap = Skip +/-10s | Long-press = 2x speed.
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

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged {
                widthPx = it.width.toFloat().coerceAtLeast(1f)
                heightPx = it.height.toFloat().coerceAtLeast(1f)
            }
            .pointerInput(controlsLocked) {
                detectTapGestures(
                    onTap = { onSingleTap() },
                    onDoubleTap = { offset ->
                        if (controlsLocked) return@detectTapGestures
                        if (offset.x < widthPx * 0.5f) {
                            onSeekDeltaMs(-10_000L)
                            hudText = "-10s"
                        } else {
                            onSeekDeltaMs(10_000L)
                            hudText = "+10s"
                        }
                    },
                    onLongPress = {
                        if (controlsLocked) return@detectTapGestures
                        onHoldSpeedChange(true)
                        hudText = "2.0x Speed"
                    },
                    onPress = {
                        tryAwaitRelease()
                        if (!controlsLocked) {
                            onHoldSpeedChange(false)
                            hudText = null
                        }
                    },
                )
            }
            .pointerInput(controlsLocked, brightness, volumeBoost) {
                if (controlsLocked) return@pointerInput
                detectVerticalDragGestures(
                    onVerticalDrag = { change, dragAmount ->
                        val delta = -dragAmount / heightPx
                        if (change.position.x < widthPx * 0.5f) {
                            val next = (brightness + delta).coerceIn(0.05f, 1f)
                            onBrightnessChange(next)
                            hudText = "Brightness ${(next * 100).roundToInt()}%"
                        } else {
                            val next = (volumeBoost + delta * 1.4f).coerceIn(0f, 2f)
                            onVolumeChange(next)
                            hudText = "Volume ${(next * 100).roundToInt()}%"
                        }
                    },
                    onDragEnd = { hudText = null },
                    onDragCancel = { hudText = null },
                )
            }
            .pointerInput(controlsLocked) {
                if (controlsLocked) return@pointerInput
                detectHorizontalDragGestures(
                    onHorizontalDrag = { _, dragAmount ->
                        val deltaMs = (dragAmount * 140f).toLong()
                        onSeekDeltaMs(deltaMs)
                        hudText = if (deltaMs >= 0) "+${deltaMs / 1000}s" else "${deltaMs / 1000}s"
                    },
                    onDragEnd = { hudText = null },
                    onDragCancel = { hudText = null },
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

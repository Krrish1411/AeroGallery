package io.github.krrish1411.aerogallery.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material.icons.outlined.ScreenRotation
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.data.formatDuration
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum

/**
 * True VLC-level Video Player HUD: Top bar, Center -10s / Play-Pause / +10s,
 * Bottom Seekbar with timestamps & quick Speed / Aspect / Loop / Trim / Tracks pills.
 */
@Composable
fun VideoPlayerHud(
    title: String,
    visible: Boolean,
    controlsLocked: Boolean,
    unlockPillVisible: Boolean,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    speed: Float,
    aspectMode: VideoAspectMode,
    loopActive: Boolean,
    onBack: () -> Unit,
    onToggleLock: () -> Unit,
    onRotate: () -> Unit,
    onPip: () -> Unit,
    onPlayPause: () -> Unit,
    onSeekDeltaMs: (Long) -> Unit,
    onSeekChange: (Long) -> Unit,
    onSeekCommit: (Long) -> Unit,
    onCycleSpeed: () -> Unit,
    onCycleAspect: () -> Unit,
    onToggleLoop: () -> Unit,
    onOpenTrim: () -> Unit,
    onFrameGrab: () -> Unit,
    onOpenTracks: () -> Unit,
) {
    val accent = Aero.colors.accent

    Box(modifier = Modifier.fillMaxSize()) {
        // Movie Lock floating Unlock pill
        AnimatedVisibility(
            visible = controlsLocked && unlockPillVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .displayCutoutPadding()
                .padding(16.dp),
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(AeroTokens.RadiusPill))
                    .background(Color.Black.copy(alpha = 0.78f))
                    .clickable { onToggleLock() }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Lock, contentDescription = "Unlock", tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Unlock", style = MaterialTheme.typography.labelLarge, color = Color.White)
            }
        }

        // Top gradient bar
        AnimatedVisibility(
            visible = visible && !controlsLocked,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.8f), Color.Transparent)))
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onToggleLock) {
                    Icon(Icons.Outlined.LockOpen, contentDescription = "Lock Controls", tint = Color.White)
                }
                IconButton(onClick = onRotate) {
                    Icon(Icons.Outlined.ScreenRotation, contentDescription = "Rotate", tint = Color.White)
                }
                IconButton(onClick = onPip) {
                    Icon(Icons.Outlined.PictureInPictureAlt, contentDescription = "PiP", tint = Color.White)
                }
            }
        }

        // Center transport controls (-10s | Play/Pause | +10s)
        AnimatedVisibility(
            visible = visible && !controlsLocked,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = { onSeekDeltaMs(-10_000L) },
                    modifier = Modifier.size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
                ) {
                    Icon(Icons.Outlined.Replay10, contentDescription = "Back 10 seconds", tint = Color.White, modifier = Modifier.size(28.dp))
                }
                IconButton(
                    onClick = onPlayPause,
                    modifier = Modifier.size(60.dp).clip(CircleShape).background(accent),
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = Aero.colors.onAccent,
                        modifier = Modifier.size(34.dp),
                    )
                }
                IconButton(
                    onClick = { onSeekDeltaMs(10_000L) },
                    modifier = Modifier.size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
                ) {
                    Icon(Icons.Outlined.Forward10, contentDescription = "Forward 10 seconds", tint = Color.White, modifier = Modifier.size(28.dp))
                }
            }
        }

        // Bottom gradient seekbar & quick pills
        AnimatedVisibility(
            visible = visible && !controlsLocked,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            val safeDuration = durationMs.coerceAtLeast(1L)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatDuration(positionMs), style = MaterialTheme.typography.labelMedium.tnum(), color = Color.White)
                    Text(formatDuration(durationMs), style = MaterialTheme.typography.labelMedium.tnum(), color = Color.White.copy(alpha = 0.8f))
                }
                Slider(
                    value = positionMs.coerceIn(0L, safeDuration).toFloat(),
                    onValueChange = { onSeekChange(it.toLong()) },
                    onValueChangeFinished = { onSeekCommit(positionMs) },
                    valueRange = 0f..safeDuration.toFloat(),
                    colors = SliderDefaults.colors(
                        thumbColor = accent,
                        activeTrackColor = accent,
                        inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                    ),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HudPill("${speed}x", onCycleSpeed)
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(AeroTokens.RadiusPill))
                            .background(Color.White.copy(alpha = 0.16f))
                            .clickable { onCycleAspect() }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.AspectRatio, contentDescription = "Aspect mode", tint = Color.White, modifier = Modifier.size(14.dp))
                        Text(aspectMode.label, style = MaterialTheme.typography.labelMedium.tnum(), color = Color.White)
                    }
                    IconButton(onClick = onToggleLoop) {
                        Icon(Icons.Outlined.Repeat, contentDescription = "A-B Loop", tint = if (loopActive) accent else Color.White)
                    }
                    IconButton(onClick = onOpenTrim) {
                        Icon(Icons.Outlined.ContentCut, contentDescription = "Trim", tint = Color.White)
                    }
                    IconButton(onClick = onFrameGrab) {
                        Icon(Icons.Outlined.CameraAlt, contentDescription = "Frame Grab", tint = Color.White)
                    }
                    IconButton(onClick = onOpenTracks) {
                        Icon(Icons.Outlined.Tune, contentDescription = "Tracks & Sleep", tint = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun HudPill(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(AeroTokens.RadiusPill))
            .background(Color.White.copy(alpha = 0.16f))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium.tnum(), color = Color.White)
    }
}

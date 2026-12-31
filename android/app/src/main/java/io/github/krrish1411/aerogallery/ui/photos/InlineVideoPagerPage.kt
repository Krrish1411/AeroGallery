package io.github.krrish1411.aerogallery.ui.photos

import android.app.Activity
import android.view.WindowManager
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import kotlin.math.abs

/**
 * Inline auto-playing ExoPlayer page inside [MediaViewerScreen]'s HorizontalPager.
 * Uses `useController = false` so horizontal swipes cleanly switch to adjacent photos/videos,
 * and releases ExoPlayer immediately when scrolled away.
 */
@OptIn(UnstableApi::class)
@Composable
fun InlineVideoPagerPage(
    media: MediaItem,
    isCurrentPage: Boolean,
    chromeVisible: Boolean,
    onToggleChrome: () -> Unit,
    onOpenProPlayer: () -> Unit,
    onDismissDragY: (Float) -> Unit,
    onDismiss: () -> Unit,
    onOpenInfo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val dismissThresholdPx = remember(density) { with(density) { 140.dp.toPx() } }
    val infoThresholdPx = remember(density) { with(density) { 120.dp.toPx() } }

    var muted by remember(media.id) { mutableStateOf(false) }
    var paused by remember(media.id) { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(media.id) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var verticalDragAccum = 0f
                    var isVerticalDrag = false
                    var decided = false
                    var moved = false

                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: continue
                        val delta = change.positionChange()
                        if (abs(delta.x) > 4f || abs(delta.y) > 4f) moved = true
                        if (!decided && moved) {
                            if (abs(delta.y) > abs(delta.x) * 1.35f) {
                                isVerticalDrag = true
                                decided = true
                            } else if (abs(delta.x) > 8f) {
                                decided = true
                            }
                        }
                        if (isVerticalDrag && change.positionChanged()) {
                            verticalDragAccum = (verticalDragAccum + delta.y).coerceIn(-240f, 480f)
                            onDismissDragY(verticalDragAccum)
                            change.consume()
                        }
                    } while (event.changes.any { it.pressed })

                    if (isVerticalDrag) {
                        when {
                            verticalDragAccum > dismissThresholdPx -> onDismiss()
                            verticalDragAccum < -infoThresholdPx -> onOpenInfo()
                        }
                        onDismissDragY(0f)
                    } else if (!moved) {
                        onToggleChrome()
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (isCurrentPage) {
            val activity = context as? Activity
            val lifecycleOwner = LocalLifecycleOwner.current
            var isPlaying by remember(media.id) { mutableStateOf(true) }

            val player = remember(media.id) {
                ExoPlayer.Builder(context).build().apply {
                    setMediaItem(Media3Item.fromUri(media.contentUri))
                    repeatMode = Player.REPEAT_MODE_ONE
                    volume = 1f
                    prepare()
                    playWhenReady = true
                }
            }
            DisposableEffect(player) {
                val listener = object : Player.Listener {
                    override fun onIsPlayingChanged(playing: Boolean) {
                        isPlaying = playing
                    }
                }
                player.addListener(listener)
                onDispose {
                    player.removeListener(listener)
                    player.release()
                }
            }

            DisposableEffect(isPlaying, activity) {
                if (isPlaying) {
                    activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                onDispose {
                    activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            DisposableEffect(lifecycleOwner, player) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                        player.pause()
                        paused = true
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        this.player = player
                    }
                },
                update = { view ->
                    view.player = player
                    view.keepScreenOn = isPlaying
                    player.volume = if (muted) 0f else 1f
                    player.playWhenReady = !paused
                },
                modifier = Modifier.fillMaxSize(),
            )

            if (paused) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.6f))
                        .clickable { paused = false },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Resume video",
                        tint = Color.White,
                        modifier = Modifier.size(36.dp),
                    )
                }
            }

            if (chromeVisible) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 16.dp, bottom = 84.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(AeroTokens.RadiusPill))
                            .background(Color.Black.copy(alpha = 0.72f))
                            .clickable { muted = !muted }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = if (muted) "Unmute" else "Mute",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(AeroTokens.RadiusPill))
                            .background(Color.Black.copy(alpha = 0.72f))
                            .clickable { onOpenProPlayer() }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.OpenInFull,
                            contentDescription = "Pro Player",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "Pro Player",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                        )
                    }
                }
            }
        } else {
            AsyncImage(
                model = media.contentUri,
                contentDescription = media.displayName,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

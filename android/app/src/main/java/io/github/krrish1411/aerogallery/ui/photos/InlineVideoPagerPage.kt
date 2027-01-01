package io.github.krrish1411.aerogallery.ui.photos

import android.app.Activity
import android.view.WindowManager
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.ui.player.friendlyPlaybackError
import io.github.krrish1411.aerogallery.ui.components.rememberLocalThumbRequest
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * Inline auto-playing ExoPlayer page inside [MediaViewerScreen]'s HorizontalPager.
 * Supports full transport controls positioned cleanly above the filmstrip, double-tap ±10s seek,
 * keepScreenOn while playing, and automatic pause on lock/background.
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
    onUserInteraction: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val dismissThresholdPx = remember(density) { with(density) { 140.dp.toPx() } }
    val infoThresholdPx = remember(density) { with(density) { 120.dp.toPx() } }

    var muted by remember(media.id) { mutableStateOf(false) }
    var paused by remember(media.id) { mutableStateOf(false) }
    var cropToFill by remember(media.id) { mutableStateOf(false) }
    var doubleTapBadge by remember(media.id) { mutableStateOf<String?>(null) }
    var lastTapMs by remember(media.id) { mutableLongStateOf(0L) }
    var lastTapX by remember(media.id) { mutableLongStateOf(-1L) }

    LaunchedEffect(doubleTapBadge) {
        if (doubleTapBadge != null) {
            delay(700L)
            doubleTapBadge = null
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        if (isCurrentPage) {
            val activity = context as? Activity
            val lifecycleOwner = LocalLifecycleOwner.current
            var isPlaying by remember(media.id) { mutableStateOf(true) }
            var playbackError by remember(media.id) { mutableStateOf<String?>(null) }
            var positionMs by remember(media.id) { mutableLongStateOf(0L) }
            var durationMs by remember(media.id) { mutableLongStateOf(media.durationMs.coerceAtLeast(0L)) }

            val player = remember(media.id) {
                ExoPlayer.Builder(context)
                    .setAudioAttributes(AudioAttributes.DEFAULT, /* handleAudioFocus = */ true)
                    .setHandleAudioBecomingNoisy(true)
                    .build()
                    .apply {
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
                        if (playing) playbackError = null
                    }
                    override fun onPlayerError(error: PlaybackException) {
                        playbackError = friendlyPlaybackError(error.errorCode)
                        isPlaying = false
                    }
                }
                player.addListener(listener)
                onDispose {
                    player.removeListener(listener)
                    player.release()
                }
            }

            LaunchedEffect(muted, player) {
                player.volume = if (muted) 0f else 1f
            }

            LaunchedEffect(paused, player) {
                player.playWhenReady = !paused
            }

            LaunchedEffect(player, isCurrentPage) {
                while (isCurrentPage) {
                    positionMs = player.currentPosition.coerceAtLeast(0L)
                    val dur = player.duration
                    if (dur > 0L) durationMs = dur
                    delay(250L)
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

            fun seekDelta(deltaMs: Long) {
                val target = (player.currentPosition + deltaMs).coerceIn(0L, player.duration.coerceAtLeast(0L))
                player.seekTo(target)
                positionMs = target
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(media.id) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var verticalDragAccum = 0f
                            var isVerticalDrag = false
                            var decided = false
                            var moved = false

                            do {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull() ?: continue
                                val delta = change.positionChange()
                                if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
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
                                val now = System.currentTimeMillis()
                                val xFrac = if (size.width > 0) down.position.x / size.width else 0.5f
                                val zone = when {
                                    xFrac < 0.35f -> -1L
                                    xFrac > 0.65f -> 1L
                                    else -> 0L
                                }
                                if (zone != 0L && now - lastTapMs < 280L && lastTapX == zone) {
                                    seekDelta(zone * 10_000L)
                                    doubleTapBadge = if (zone < 0L) "-10s" else "+10s"
                                    onUserInteraction()
                                    lastTapMs = 0L
                                } else {
                                    lastTapMs = now
                                    lastTapX = zone
                                    onToggleChrome()
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = false
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            setShutterBackgroundColor(android.graphics.Color.BLACK)
                            this.player = player
                        }
                    },
                    update = { view ->
                        view.player = player
                        view.keepScreenOn = isPlaying
                        view.resizeMode = if (cropToFill) {
                            AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        } else {
                            AspectRatioFrameLayout.RESIZE_MODE_FIT
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            if (playbackError != null) {
                Box(
                    modifier = Modifier.clip(RoundedCornerShape(AeroTokens.RadiusCard)).background(Color.Black.copy(alpha = 0.8f)).padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Text(playbackError.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = Color.White)
                }
            }
            AnimatedVisibility(visible = doubleTapBadge != null, enter = fadeIn(), exit = fadeOut()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(AeroTokens.RadiusPill))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                ) {
                    Text(doubleTapBadge.orEmpty(), style = MaterialTheme.typography.titleMedium, color = Color.White)
                }
            }

            if (paused && !chromeVisible) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.6f))
                        .clickable { paused = false },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume video", tint = Color.White, modifier = Modifier.size(36.dp))
                }
            }

            AnimatedVisibility(
                visible = chromeVisible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                InlineVideoControls(
                    isPlaying = isPlaying,
                    muted = muted,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    onTogglePlayPause = { paused = !paused },
                    onSeekTo = { target ->
                        player.seekTo(target)
                        positionMs = target
                    },
                    onSeekDeltaMs = ::seekDelta,
                    onToggleMute = { muted = !muted },
                    cropToFill = cropToFill,
                    onToggleCrop = { cropToFill = !cropToFill },
                    onOpenProPlayer = onOpenProPlayer,
                    onUserInteraction = onUserInteraction,
                )
            }
        } else {
            val previewReq = rememberLocalThumbRequest(media, sizePx = 256, cacheOnly = false)
            AsyncImage(
                model = previewReq,
                contentDescription = media.displayName,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

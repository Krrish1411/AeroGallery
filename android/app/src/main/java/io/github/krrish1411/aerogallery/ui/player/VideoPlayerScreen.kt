package io.github.krrish1411.aerogallery.ui.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.pm.ActivityInfo
import android.net.Uri
import android.util.Rational
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.ui.components.ImmersiveSystemBarsEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * VLC-Grade Video Player (Media3 Hardware MediaCodec primary + lazy FFmpeg hook).
 * Full HUD (`VideoPlayerHud`), auto-hide, Movie Lock mode, gestures, live A-B Loop,
 * Sleep Timer, 200% LoudnessEnhancer boost, External Subtitles, PiP, Frame Grab & Trimmer.
 */
@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerScreen(
    item: MediaItem,
    onBack: () -> Unit,
    onNotify: (String) -> Unit,
    onMediaSaved: () -> Unit = {},
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val player = remember(item.id) {
        ExoPlayer.Builder(context).setAudioAttributes(AudioAttributes.DEFAULT, true).setHandleAudioBecomingNoisy(true).build().apply {
            setMediaItem(Media3Item.fromUri(item.contentUri)); prepare(); playWhenReady = true
        }
    }
    val initialBrightness = rememberSaveable { activity?.window?.attributes?.screenBrightness ?: -1f }
    var audioSessionId by remember(player) { mutableIntStateOf(player.audioSessionId) }
    val enhancer = rememberLoudnessEnhancer(audioSessionId)
    val inPip = rememberInPipMode(activity)

    var controlsVisible by remember { mutableStateOf(true) }
    var controlsLocked by remember { mutableStateOf(false) }
    var unlockPillVisible by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(true) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(item.durationMs.coerceAtLeast(0L)) }
    var isSeeking by remember { mutableStateOf(false) }
    var brightness by remember { mutableFloatStateOf(0.7f) }
    var volumeBoost by remember { mutableFloatStateOf(1.0f) }
    var speed by remember { mutableFloatStateOf(1.0f) }
    var aspectMode by remember { mutableStateOf(VideoAspectMode.FIT) }
    var subtitleOffsetMs by remember { mutableIntStateOf(0) }
    var sleepTimerMinutes by remember { mutableIntStateOf(0) }
    var rotationState by remember { mutableIntStateOf(0) }
    var loopStartMs by remember { mutableLongStateOf(-1L) }
    var loopEndMs by remember { mutableLongStateOf(-1L) }
    var showTrackSheet by remember { mutableStateOf(false) }
    var showTrimmer by remember { mutableStateOf(false) }

    val subPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val mime = subtitleMimeFromUri(uri)
            val subConfig = Media3Item.SubtitleConfiguration.Builder(uri)
                .setMimeType(mime)
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
            val pos = player.currentPosition
            val play = player.playWhenReady
            val updated = Media3Item.Builder()
                .setUri(item.contentUri)
                .setSubtitleConfigurations(listOf(subConfig))
                .build()
            player.setMediaItem(updated)
            player.prepare()
            player.seekTo(pos)
            player.playWhenReady = play
            onNotify("Subtitle loaded: ${uri.lastPathSegment ?: "external"}")
        }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
            override fun onAudioSessionIdChanged(newSessionId: Int) { audioSessionId = newSessionId }
            override fun onPlayerError(error: PlaybackException) {
                onNotify("Playback error: ${error.localizedMessage ?: "unsupported format"}")
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            activity?.window?.attributes = activity?.window?.attributes?.apply { screenBrightness = initialBrightness }
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            player.release()
        }
    }

    ImmersiveSystemBarsEffect(hideSystemBars = !controlsVisible)

    DisposableEffect(isPlaying, activity) {
        if (isPlaying) activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    DisposableEffect(lifecycleOwner, player) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE && activity?.isInPictureInPictureMode != true) {
                player.pause()
            } else if (event == Lifecycle.Event.ON_STOP) {
                player.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Live position & duration polling every 250ms
    LaunchedEffect(player, isSeeking) {
        while (true) {
            if (!isSeeking) {
                positionMs = player.currentPosition.coerceAtLeast(0L)
                val dur = player.duration
                if (dur > 0L) durationMs = dur
            }
            delay(250L)
        }
    }

    // Auto-hide HUD after 3.5s while playing
    LaunchedEffect(controlsVisible, isPlaying, controlsLocked, isSeeking) {
        if (controlsVisible && isPlaying && !controlsLocked && !isSeeking) {
            delay(3500L)
            controlsVisible = false
        }
    }

    // Auto-hide Movie Lock Unlock pill after 2.5s
    LaunchedEffect(unlockPillVisible, controlsLocked) {
        if (controlsLocked && unlockPillVisible) {
            delay(2500L)
            unlockPillVisible = false
        }
    }

    LaunchedEffect(speed) { player.setPlaybackSpeed(speed) }
    LaunchedEffect(volumeBoost) {
        player.volume = volumeBoost.coerceIn(0f, 1f)
        runCatching {
            if (volumeBoost > 1f) {
                enhancer?.setTargetGain(((volumeBoost - 1f) * 1500f).toInt())
                enhancer?.enabled = true
            } else {
                enhancer?.enabled = false
            }
        }
    }

    LaunchedEffect(loopStartMs, loopEndMs, player) {
        while (loopStartMs >= 0L && loopEndMs > loopStartMs) {
            if (player.currentPosition >= loopEndMs) player.seekTo(loopStartMs)
            delay(150L)
        }
    }

    LaunchedEffect(sleepTimerMinutes, player) {
        if (sleepTimerMinutes > 0) {
            delay(sleepTimerMinutes * 60_000L)
            player.pause()
            sleepTimerMinutes = 0
            onNotify("Sleep timer paused playback")
        }
    }

    val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx -> PlayerView(ctx).apply { useController = false; this.player = player } },
            update = { view ->
                view.keepScreenOn = isPlaying
                view.resizeMode = when (aspectMode) {
                    VideoAspectMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                    VideoAspectMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                    VideoAspectMode.CROP -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    VideoAspectMode.RATIO_16_9 -> AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        PlayerGesturesOverlay(
            controlsLocked = controlsLocked,
            brightness = brightness,
            volumeBoost = volumeBoost,
            onSingleTap = {
                if (controlsLocked) {
                    unlockPillVisible = !unlockPillVisible
                } else {
                    controlsVisible = !controlsVisible
                }
            },
            onBrightnessChange = { value ->
                brightness = value
                activity?.window?.attributes = activity?.window?.attributes?.apply { screenBrightness = value }
            },
            onVolumeChange = { volumeBoost = it },
            onSeekDeltaMs = { delta ->
                val target = (player.currentPosition + delta).coerceIn(0L, player.duration.coerceAtLeast(0L))
                player.seekTo(target)
                positionMs = target
            },
            onHoldSpeedChange = { fast -> player.setPlaybackSpeed(if (fast) 2.0f else speed) },
        )

        VideoPlayerHud(
            title = item.displayName,
            visible = controlsVisible && !inPip,
            controlsLocked = controlsLocked,
            unlockPillVisible = unlockPillVisible,
            isPlaying = isPlaying,
            positionMs = positionMs,
            durationMs = durationMs,
            speed = speed,
            aspectMode = aspectMode,
            loopActive = loopStartMs >= 0L,
            onBack = onBack,
            onToggleLock = {
                controlsLocked = !controlsLocked
                unlockPillVisible = controlsLocked
            },
            onRotate = {
                rotationState = (rotationState + 1) % 4
                activity?.requestedOrientation = when (rotationState) {
                    1 -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    2 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    3 -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
                    else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
            },
            onPip = {
                runCatching {
                    val w = item.width.coerceAtLeast(16)
                    val h = item.height.coerceAtLeast(9)
                    val ratio = Rational(w, h).coerceIn(Rational(1, 2), Rational(2, 1))
                    activity?.enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(ratio).build())
                }
            },
            onPlayPause = { if (player.isPlaying) player.pause() else player.play() },
            onSeekDeltaMs = { delta ->
                val target = (player.currentPosition + delta).coerceIn(0L, player.duration.coerceAtLeast(0L))
                player.seekTo(target)
                positionMs = target
            },
            onSeekChange = { newPos ->
                isSeeking = true
                positionMs = newPos
            },
            onSeekCommit = { target ->
                player.seekTo(target)
                isSeeking = false
            },
            onCycleSpeed = {
                val nextIdx = (speeds.indexOf(speed) + 1) % speeds.size
                speed = speeds[nextIdx]
            },
            onCycleAspect = {
                val modes = VideoAspectMode.entries
                aspectMode = modes[(modes.indexOf(aspectMode) + 1) % modes.size]
            },
            onToggleLoop = {
                val pos = player.currentPosition
                when {
                    loopStartMs < 0 -> { loopStartMs = pos; onNotify("Loop A set") }
                    loopEndMs < 0 -> when {
                        pos == loopStartMs -> onNotify("Loop B must be after Loop A")
                        pos < loopStartMs -> { val prev = loopStartMs; loopStartMs = pos; loopEndMs = prev; onNotify("A-B Loop active") }
                        else -> { loopEndMs = pos; onNotify("A-B Loop active") }
                    }
                    else -> { loopStartMs = -1L; loopEndMs = -1L; onNotify("A-B Loop cleared") }
                }
            },
            onOpenTrim = { showTrimmer = true },
            onFrameGrab = {
                scope.launch {
                    val saved = grabFrameToGallery(context, item.path, player.currentPosition * 1000L)
                    if (saved != null) { onMediaSaved(); onNotify("Frame saved: ${saved.name}") } else onNotify("Frame grab failed")
                }
            },
            onOpenTracks = { showTrackSheet = true },
        )
    }

    if (showTrackSheet) {
        PlayerTrackSheet(
            speed = speed,
            aspectMode = aspectMode,
            sleepTimerMinutes = sleepTimerMinutes,
            onSpeedChange = { speed = it },
            onAspectChange = { aspectMode = it },
            onPickSubtitleFile = { subPicker.launch(arrayOf("*/*")) },
            onSleepTimerChange = { sleepTimerMinutes = it },
            onDismiss = { showTrackSheet = false },
            player = player,
        )
    }

    if (showTrimmer) {
        VideoTrimmerSheet(item = item, onDismiss = { showTrimmer = false }, onResult = { msg ->
            onMediaSaved()
            onNotify(msg)
        })
    }
}

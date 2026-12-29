package io.github.krrish1411.aerogallery.ui.player

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.ScreenRotation
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * VLC-Grade Video Player (Media3 Hardware MediaCodec primary + lazy FFmpeg hook).
 * Includes Controls Lock, Rotation Lock, Gestures, live A-B Loop, Sleep Timer,
 * 200% LoudnessEnhancer boost, External Subtitles, PiP, HD Frame Grab & Trimmer.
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
    val scope = rememberCoroutineScope()

    val player = remember(item.id) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(Media3Item.fromUri(item.contentUri))
            prepare()
            playWhenReady = true
        }
    }

    val enhancer = remember(player) {
        runCatching { LoudnessEnhancer(player.audioSessionId) }.getOrNull()
    }

    var controlsVisible by remember { mutableStateOf(true) }
    var controlsLocked by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(true) }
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
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            runCatching { enhancer?.release() }
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            player.release()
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

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx -> PlayerView(ctx).apply { useController = false; this.player = player } },
            update = { view ->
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
            onSingleTap = { controlsVisible = !controlsVisible },
            onBrightnessChange = { value ->
                brightness = value
                activity?.window?.attributes = activity?.window?.attributes?.apply { screenBrightness = value }
            },
            onVolumeChange = { volumeBoost = it },
            onSeekDeltaMs = { delta ->
                val target = (player.currentPosition + delta).coerceIn(0L, player.duration.coerceAtLeast(0L))
                player.seekTo(target)
            },
            onHoldSpeedChange = { fast -> player.setPlaybackSpeed(if (fast) 2.0f else speed) },
        )

        if (controlsLocked) {
            IconButton(
                onClick = { controlsLocked = false },
                modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(16.dp)
                    .clip(RoundedCornerShape(AeroTokens.RadiusPill)).background(Color.Black.copy(alpha = 0.65f)),
            ) {
                Icon(Icons.Outlined.Lock, contentDescription = "Unlock", tint = Color.White)
            }
        }

        AnimatedVisibility(visible = controlsVisible && !controlsLocked, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter)) {
            Row(
                modifier = Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).statusBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = Color.White) }
                Text(item.displayName, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                IconButton(onClick = { controlsLocked = true }) { Icon(Icons.Outlined.LockOpen, contentDescription = "Lock Controls", tint = Color.White) }
                IconButton(onClick = {
                    rotationState = (rotationState + 1) % 4
                    activity?.requestedOrientation = when (rotationState) {
                        1 -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                        2 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        3 -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
                        else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    }
                }) { Icon(Icons.Outlined.ScreenRotation, contentDescription = "Rotate", tint = Color.White) }
            }
        }

        AnimatedVisibility(
            visible = controlsVisible && !controlsLocked,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 18.dp),
        ) {
            Row(
                modifier = Modifier.clip(RoundedCornerShape(AeroTokens.RadiusPill)).background(Color(0xE6141418)).padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { if (player.isPlaying) player.pause() else player.play() }) {
                    Icon(if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, contentDescription = "Play/Pause", tint = Color.White)
                }
                IconButton(onClick = {
                    val pos = player.currentPosition
                    when {
                        loopStartMs < 0 -> { loopStartMs = pos; onNotify("Loop A set") }
                        loopEndMs < 0 -> { loopEndMs = pos; onNotify("A-B Loop active") }
                        else -> { loopStartMs = -1L; loopEndMs = -1L; onNotify("A-B Loop cleared") }
                    }
                }) { Icon(Icons.Outlined.Repeat, contentDescription = "A-B Loop", tint = if (loopStartMs >= 0) Color(0xFF60A5FA) else Color.White) }
                IconButton(onClick = { showTrimmer = true }) { Icon(Icons.Outlined.ContentCut, contentDescription = "Trim", tint = Color.White) }
                IconButton(onClick = {
                    scope.launch {
                        val saved = grabFrame(context, item.path, player.currentPosition * 1000L)
                        if (saved != null) { onMediaSaved(); onNotify("Frame saved: ${saved.name}") } else onNotify("Frame grab failed")
                    }
                }) { Icon(Icons.Outlined.CameraAlt, contentDescription = "Frame Grab", tint = Color.White) }
                IconButton(onClick = { runCatching { activity?.enterPictureInPictureMode() } }) {
                    Icon(Icons.Outlined.PictureInPictureAlt, contentDescription = "PiP", tint = Color.White)
                }
                IconButton(onClick = { showTrackSheet = true }) { Icon(Icons.Outlined.Tune, contentDescription = "Tracks", tint = Color.White) }
            }
        }
    }

    if (showTrackSheet) {
        PlayerTrackSheet(
            speed = speed, aspectMode = aspectMode, subtitleOffsetMs = subtitleOffsetMs, sleepTimerMinutes = sleepTimerMinutes,
            onSpeedChange = { speed = it }, onAspectChange = { aspectMode = it },
            onSubtitleOffsetChange = { subtitleOffsetMs = it },
            onPickSubtitleFile = { subPicker.launch(arrayOf("*/*")) },
            onSleepTimerChange = { sleepTimerMinutes = it }, onDismiss = { showTrackSheet = false },
        )
    }

    if (showTrimmer) {
        VideoTrimmerSheet(item = item, onDismiss = { showTrimmer = false }, onResult = { msg ->
            onMediaSaved()
            onNotify(msg)
        })
    }
}

private fun subtitleMimeFromUri(uri: Uri): String {
    val path = uri.lastPathSegment.orEmpty().lowercase()
    return when {
        path.endsWith(".vtt") -> MimeTypes.TEXT_VTT
        path.endsWith(".ass") || path.endsWith(".ssa") -> MimeTypes.TEXT_SSA
        else -> MimeTypes.APPLICATION_SUBRIP
    }
}

private suspend fun grabFrame(context: Context, videoPath: String, positionUs: Long): File? = withContext(Dispatchers.IO) {
    runCatching {
        val retriever = MediaMetadataRetriever()
        retriever.setDataSource(videoPath)
        val bmp = retriever.getFrameAtTime(positionUs, MediaMetadataRetriever.OPTION_CLOSEST)
        retriever.release()
        bmp ?: return@withContext null
        val src = File(videoPath)
        val out = File(src.parentFile, "${src.nameWithoutExtension}_frame_${System.currentTimeMillis()}.png")
        out.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        MediaScannerConnection.scanFile(context, arrayOf(out.absolutePath), arrayOf("image/png"), null)
        out
    }.getOrNull()
}

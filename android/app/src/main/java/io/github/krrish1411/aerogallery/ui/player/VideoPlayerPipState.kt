package io.github.krrish1411.aerogallery.ui.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.os.Build
import android.util.Rational
import androidx.core.app.PictureInPictureModeChangedInfo
import android.media.audiofx.LoudnessEnhancer
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.util.Consumer

internal object VideoPlayerPipState {
    @Volatile var activePlayingForPip: Boolean = false
    @Volatile var activeVideoWidth: Int = 16
    @Volatile var activeVideoHeight: Int = 9

    private fun clampedRatio(width: Int, height: Int): Rational {
        val w = width.coerceAtLeast(1)
        val h = height.coerceAtLeast(1)
        val raw = w.toFloat() / h.toFloat()
        return when {
            raw < 0.42f -> Rational(42, 100)
            raw > 2.39f -> Rational(239, 100)
            else -> Rational(w, h)
        }
    }

    fun syncAutoPipParams(activity: Activity?, isPlaying: Boolean, width: Int, height: Int) {
        activePlayingForPip = isPlaying
        activeVideoWidth = width
        activeVideoHeight = height
        if (activity == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        runCatching {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(clampedRatio(width, height))
                .setAutoEnterEnabled(isPlaying)
                .build()
            activity.setPictureInPictureParams(params)
        }
    }

    fun disableAutoPip(activity: Activity?) {
        activePlayingForPip = false
        if (activity == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        runCatching {
            val params = PictureInPictureParams.Builder()
                .setAutoEnterEnabled(false)
                .build()
            activity.setPictureInPictureParams(params)
        }
    }

    fun enterPipIfPlaying(activity: Activity) {
        if (!activePlayingForPip) return
        runCatching {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(clampedRatio(activeVideoWidth, activeVideoHeight))
                .build()
            activity.enterPictureInPictureMode(params)
        }
    }
}

@Composable
internal fun rememberInPipMode(activity: Activity?): Boolean {
    var inPip by remember(activity) { mutableStateOf(activity?.isInPictureInPictureMode == true) }
    DisposableEffect(activity) {
        val comp = activity as? ComponentActivity
        val listener = Consumer<PictureInPictureModeChangedInfo> { info ->
            inPip = info.isInPictureInPictureMode
        }
        comp?.addOnPictureInPictureModeChangedListener(listener)
        onDispose { comp?.removeOnPictureInPictureModeChangedListener(listener) }
    }
    return inPip
}

@Composable
internal fun rememberLoudnessEnhancer(audioSessionId: Int): LoudnessEnhancer? {
    var enhancer by remember { mutableStateOf<LoudnessEnhancer?>(null) }
    DisposableEffect(audioSessionId) {
        val created = if (audioSessionId > 0) {
            runCatching { LoudnessEnhancer(audioSessionId) }.getOrNull()
        } else null
        enhancer = created
        onDispose {
            runCatching { created?.release() }
            if (enhancer === created) enhancer = null
        }
    }
    return enhancer
}

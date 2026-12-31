package io.github.krrish1411.aerogallery.ui.player

import android.app.Activity
import android.content.pm.PictureInPictureModeChangedInfo
import android.media.audiofx.LoudnessEnhancer
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.util.Consumer
import androidx.media3.common.C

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
        val created = if (audioSessionId != C.AUDIO_SESSION_ID_UNSET && audioSessionId != 0) {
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

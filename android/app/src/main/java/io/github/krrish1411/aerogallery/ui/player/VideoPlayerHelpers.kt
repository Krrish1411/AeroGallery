package io.github.krrish1411.aerogallery.ui.player

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.media3.common.MimeTypes
import io.github.krrish1411.aerogallery.platform.ScopedMediaWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal val VIDEO_SPEEDS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

internal fun subtitleMimeFromUri(context: Context, uri: Uri): String {
    val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty().lowercase()
    if (mime.contains("vtt")) return MimeTypes.TEXT_VTT
    if (mime.contains("ass") || mime.contains("ssa")) return MimeTypes.TEXT_SSA
    if (mime.contains("srt") || mime.contains("subrip")) return MimeTypes.APPLICATION_SUBRIP
    return subtitleMimeFromUri(uri)
}

internal fun subtitleMimeFromUri(uri: Uri): String {
    val path = uri.lastPathSegment.orEmpty().lowercase()
    return when {
        path.endsWith(".vtt") -> MimeTypes.TEXT_VTT
        path.endsWith(".ass") || path.endsWith(".ssa") -> MimeTypes.TEXT_SSA
        else -> MimeTypes.APPLICATION_SUBRIP
    }
}

internal fun friendlyPlaybackError(errorCode: Int): String = when (errorCode) {
    in 2000..2099 -> "Network or connection error while loading video"
    in 3000..3099 -> "Video format or file appears corrupted"
    in 4000..4099 -> "Video codec not supported on this device"
    else -> "Unable to play this video"
}

internal suspend fun grabFrameToGallery(
    context: Context,
    videoUri: Uri,
    videoPath: String,
    positionUs: Long,
): File? = withContext(Dispatchers.IO) {
    runCatching {
        val retriever = MediaMetadataRetriever()
        val bmp = try {
            runCatching { retriever.setDataSource(context, videoUri) }
                .onFailure { retriever.setDataSource(videoPath) }
            retriever.getFrameAtTime(positionUs, MediaMetadataRetriever.OPTION_CLOSEST)
        } finally {
            runCatching { retriever.release() }
        }
        bmp ?: return@withContext null
        val src = File(videoPath)
        val displayName = "${src.nameWithoutExtension}_frame_${System.currentTimeMillis()}.png"
        val insertedUri = ScopedMediaWriter.insertImage(
            context = context,
            displayName = displayName,
            mimeType = "image/png",
        ) { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()
        if (insertedUri != null) File(displayName) else null
    }.getOrNull()
}

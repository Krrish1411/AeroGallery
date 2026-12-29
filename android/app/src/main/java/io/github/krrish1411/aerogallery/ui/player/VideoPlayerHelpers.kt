package io.github.krrish1411.aerogallery.ui.player

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import androidx.media3.common.MimeTypes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal fun subtitleMimeFromUri(uri: Uri): String {
    val path = uri.lastPathSegment.orEmpty().lowercase()
    return when {
        path.endsWith(".vtt") -> MimeTypes.TEXT_VTT
        path.endsWith(".ass") || path.endsWith(".ssa") -> MimeTypes.TEXT_SSA
        else -> MimeTypes.APPLICATION_SUBRIP
    }
}

internal suspend fun grabFrameToGallery(
    context: Context,
    videoPath: String,
    positionUs: Long,
): File? = withContext(Dispatchers.IO) {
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

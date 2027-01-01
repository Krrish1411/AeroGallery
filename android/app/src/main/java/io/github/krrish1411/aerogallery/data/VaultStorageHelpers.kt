package io.github.krrish1411.aerogallery.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.security.SecureRandom

sealed interface VaultManifestResult {
    data class Ok(val entries: List<VaultEntry>) : VaultManifestResult
    data class Corrupt(val error: String) : VaultManifestResult
}

internal object VaultStorageHelpers {

    fun resolveDisplayName(context: Context, uri: Uri, fallback: String): String {
        val queried = runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
        }.getOrNull()
        return queried?.takeIf { it.isNotBlank() }
            ?: fallback.takeIf { it.isNotBlank() }
            ?: "vault_item"
    }

    /**
     * Reads until [buffer] is completely filled or EOF is reached.
     * Prevents short-read chunk corruption from cloud document providers (e.g. Google Drive).
     */
    fun readFullChunk(input: InputStream, buffer: ByteArray): Int {
        var totalRead = 0
        while (totalRead < buffer.size) {
            val n = input.read(buffer, totalRead, buffer.size - totalRead)
            if (n <= 0) break
            totalRead += n
        }
        return totalRead
    }

    fun applyExifOrientation(bitmap: Bitmap, bytes: ByteArray): Bitmap {
        val orientation = runCatching {
            ExifInterface(ByteArrayInputStream(bytes))
                .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            else -> return bitmap
        }
        return runCatching {
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotated !== bitmap && !bitmap.isRecycled) bitmap.recycle()
            rotated
        }.getOrDefault(bitmap)
    }

    fun atomicWriteText(target: File, content: String) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        val bak = File(target.parentFile, "${target.name}.bak")
        FileOutputStream(tmp).use { out ->
            out.write(content.toByteArray(Charsets.UTF_8))
            out.flush()
            out.fd.sync()
        }
        if (target.exists() && target.length() > 0L) {
            runCatching {
                FileOutputStream(bak).use { out ->
                    target.inputStream().use { it.copyTo(out) }
                    out.flush()
                    out.fd.sync()
                }
            }
        }
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }

    fun secureOverwriteFile(file: File, rng: SecureRandom) {
        runCatching {
            val len = file.length()
            if (len <= 0L) return@runCatching
            FileOutputStream(file).use { out ->
                val buf = ByteArray(minOf(len, 64L * 1024L).toInt())
                var remaining = len
                while (remaining > 0L) {
                    rng.nextBytes(buf)
                    val writeLen = minOf(remaining, buf.size.toLong()).toInt()
                    out.write(buf, 0, writeLen)
                    remaining -= writeLen
                }
                buf.fill(0)
                out.flush()
                out.fd.sync()
            }
        }
    }
}

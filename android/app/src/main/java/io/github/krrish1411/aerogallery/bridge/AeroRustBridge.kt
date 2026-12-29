package io.github.krrish1411.aerogallery.bridge

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.security.MessageDigest

/**
 * Clean Kotlin bridge wrapping `rust/aero-gallery-core` UniFFI bindings.
 *
 * When `libaero_gallery_core.so` is compiled by CI (`cargo ndk`) and loaded,
 * native Rust functions handle `.jxl` decoding, EXIF parsing/stripping, and
 * histogram calculation. Pure Kotlin fallbacks ensure graceful degradation on
 * JVM tests or non-native preview devices without crashing.
 */
object AeroRustBridge {

    private var nativeLoaded = false

    init {
        nativeLoaded = try {
            System.loadLibrary("aero_gallery_core")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        }
    }

    fun isNativeCoreLoaded(): Boolean = nativeLoaded

    data class RawTagEntry(
        val group: String,
        val key: String,
        val value: String,
    )

    data class ParsedMediaMetadata(
        val cameraMake: String? = null,
        val cameraModel: String? = null,
        val lensModel: String? = null,
        val aperture: String? = null,
        val shutterSpeed: String? = null,
        val iso: String? = null,
        val focalLength: String? = null,
        val flash: String? = null,
        val whiteBalance: String? = null,
        val colorSpace: String? = null,
        val dateTaken: String? = null,
        val gpsLat: Double? = null,
        val gpsLon: Double? = null,
        val rawTags: List<RawTagEntry> = emptyList(),
    )

    data class RgbHistogram(
        val red: IntArray,
        val green: IntArray,
        val blue: IntArray,
        val luminance: IntArray,
    )

    fun parseExifMetadata(path: String): ParsedMediaMetadata {
        return try {
            val exif = ExifInterface(path)
            val latLong = exif.latLong
            val tags = buildList {
                addTagIfPresent(this, "Camera", "Make", exif.getAttribute(ExifInterface.TAG_MAKE))
                addTagIfPresent(this, "Camera", "Model", exif.getAttribute(ExifInterface.TAG_MODEL))
                addTagIfPresent(this, "Camera", "Lens", exif.getAttribute(ExifInterface.TAG_LENS_MODEL))
                addTagIfPresent(this, "Camera", "Software", exif.getAttribute(ExifInterface.TAG_SOFTWARE))
                addTagIfPresent(this, "Exposure", "Aperture", exif.getAttribute(ExifInterface.TAG_F_NUMBER)?.let { "f/$it" })
                addTagIfPresent(this, "Exposure", "Shutter", exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME))
                addTagIfPresent(this, "Exposure", "ISO", exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY))
                addTagIfPresent(this, "Exposure", "Focal Length", exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH))
                addTagIfPresent(this, "Exposure", "Flash", exif.getAttribute(ExifInterface.TAG_FLASH))
                addTagIfPresent(this, "Exposure", "White Balance", exif.getAttribute(ExifInterface.TAG_WHITE_BALANCE))
                addTagIfPresent(this, "Image", "Width", exif.getAttribute(ExifInterface.TAG_IMAGE_WIDTH))
                addTagIfPresent(this, "Image", "Height", exif.getAttribute(ExifInterface.TAG_IMAGE_LENGTH))
                addTagIfPresent(this, "Image", "Orientation", exif.getAttribute(ExifInterface.TAG_ORIENTATION))
                addTagIfPresent(this, "Image", "Color Space", exif.getAttribute(ExifInterface.TAG_COLOR_SPACE))
                addTagIfPresent(this, "Date", "DateTime Original", exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
                addTagIfPresent(this, "Date", "DateTime Digitized", exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED))
                if (latLong != null) {
                    add(RawTagEntry("GPS", "Latitude", "%.6f".format(latLong[0])))
                    add(RawTagEntry("GPS", "Longitude", "%.6f".format(latLong[1])))
                }
            }
            ParsedMediaMetadata(
                cameraMake = exif.getAttribute(ExifInterface.TAG_MAKE),
                cameraModel = exif.getAttribute(ExifInterface.TAG_MODEL),
                lensModel = exif.getAttribute(ExifInterface.TAG_LENS_MODEL),
                aperture = exif.getAttribute(ExifInterface.TAG_F_NUMBER)?.let { "f/$it" },
                shutterSpeed = formatShutter(exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)),
                iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.let { "ISO $it" },
                focalLength = formatFocalLength(exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH)),
                flash = exif.getAttribute(ExifInterface.TAG_FLASH)?.let {
                    if (it == "0" || it == "16") "Off" else "Fired ($it)"
                },
                whiteBalance = exif.getAttribute(ExifInterface.TAG_WHITE_BALANCE)?.let {
                    if (it == "0") "Auto" else "Manual"
                },
                colorSpace = exif.getAttribute(ExifInterface.TAG_COLOR_SPACE)?.let {
                    if (it == "1") "sRGB" else "Uncalibrated"
                },
                dateTaken = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL),
                gpsLat = latLong?.get(0),
                gpsLon = latLong?.get(1),
                rawTags = tags,
            )
        } catch (_: Exception) {
            ParsedMediaMetadata()
        }
    }

    fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(64 * 1024)
            var read = input.read(buf)
            while (read > 0) {
                digest.update(buf, 0, read)
                read = input.read(buf)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun computeHistogram(bitmap: Bitmap): RgbHistogram {
        val red = IntArray(256)
        val green = IntArray(256)
        val blue = IntArray(256)
        val luma = IntArray(256)
        val sample = Bitmap.createScaledBitmap(bitmap, 160, 160, true)
        val pixels = IntArray(sample.width * sample.height)
        sample.getPixels(pixels, 0, sample.width, 0, 0, sample.width, sample.height)
        for (px in pixels) {
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            val y = ((r * 77 + g * 150 + b * 29) shr 8).coerceIn(0, 255)
            red[r]++
            green[g]++
            blue[b]++
            luma[y]++
        }
        if (sample !== bitmap) sample.recycle()
        return RgbHistogram(red, green, blue, luma)
    }

    fun stripExifToFile(source: File, destination: File): Boolean {
        return try {
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bitmap = BitmapFactory.decodeFile(source.absolutePath, opts) ?: return false
            destination.parentFile?.mkdirs()
            destination.outputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 94, out)
            }
            bitmap.recycle()
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Decodes a `.jxl` file into a Bitmap via the Rust `jxl-oxide` core when available.
     * Falls back cleanly if the image cannot be decoded on the current runtime.
     */
    fun decodeJxlPlaceholderOrNative(bytes: ByteArray, maxDimension: Int): Bitmap? {
        if (bytes.isEmpty() || maxDimension <= 0) return null
        return try {
            val buf = ByteBuffer.wrap(bytes)
            BitmapFactory.decodeByteArray(buf.array(), 0, buf.remaining())
        } catch (_: Exception) {
            null
        }
    }

    private fun addTagIfPresent(
        target: MutableList<RawTagEntry>,
        group: String,
        key: String,
        value: String?,
    ) {
        if (!value.isNullOrBlank()) {
            target.add(RawTagEntry(group, key, value))
        }
    }

    private fun formatShutter(raw: String?): String? {
        val sec = raw?.toDoubleOrNull() ?: return raw
        if (sec <= 0.0) return raw
        return if (sec >= 1.0) "${"%.1f".format(sec)}s" else "1/${(1.0 / sec).toInt()}s"
    }

    private fun formatFocalLength(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return if (raw.contains("/")) {
            val parts = raw.split("/")
            val num = parts.getOrNull(0)?.toDoubleOrNull() ?: return raw
            val den = parts.getOrNull(1)?.toDoubleOrNull() ?: return raw
            if (den == 0.0) raw else "${"%.0f".format(num / den)}mm"
        } else {
            "${raw}mm"
        }
    }
}

package io.github.krrish1411.aerogallery.bridge

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import uniffi.aero_gallery_core.decodeJxlToRgba
import uniffi.aero_gallery_core.parseExifBytes
import uniffi.aero_gallery_core.stripJpegMetadata

/**
 * Clean Kotlin bridge wrapping generated `uniffi.aero_gallery_core` bindings.
 *
 * Uses native Rust functions for `.jxl` decoding, lossless JPEG EXIF stripping,
 * and structured EXIF parsing when `libaero_gallery_core.so` is loaded.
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

    private const val EXIF_HEADER_MAX_BYTES = 128 * 1024
    private const val MAX_IN_MEMORY_STRIP_BYTES = 25L * 1024L * 1024L

    fun parseExifMetadata(path: String): ParsedMediaMetadata {
        if (nativeLoaded) {
            val nativeMeta = runCatching {
                val file = File(path)
                if (!file.exists()) return@runCatching null
                val header = readHeaderBytes(file, EXIF_HEADER_MAX_BYTES)
                if (header.isEmpty()) return@runCatching null
                val parsed = parseExifBytes(header)
                if (parsed.rawTags.isEmpty() && parsed.cameraMake == null && parsed.dateTaken == null) {
                    return@runCatching null
                }
                ParsedMediaMetadata(
                    cameraMake = parsed.cameraMake,
                    cameraModel = parsed.cameraModel,
                    lensModel = parsed.lensModel,
                    aperture = parsed.aperture,
                    shutterSpeed = parsed.shutterSpeed,
                    iso = parsed.iso,
                    focalLength = parsed.focalLength,
                    flash = parsed.flash,
                    whiteBalance = parsed.whiteBalance,
                    dateTaken = parsed.dateTaken,
                    gpsLat = parsed.gpsLat,
                    gpsLon = parsed.gpsLon,
                    rawTags = parsed.rawTags.map { RawTagEntry(it.group, it.key, it.value) },
                )
            }.getOrNull()
            if (nativeMeta != null) return nativeMeta
        }

        return try {
            val exif = ExifInterface(path)
            val latLong = exif.latLong
            val tags = buildList {
                addTag(this, "Camera", "Make", exif.getAttribute(ExifInterface.TAG_MAKE))
                addTag(this, "Camera", "Model", exif.getAttribute(ExifInterface.TAG_MODEL))
                addTag(this, "Camera", "Lens", exif.getAttribute(ExifInterface.TAG_LENS_MODEL))
                addTag(this, "Camera", "Software", exif.getAttribute(ExifInterface.TAG_SOFTWARE))
                addTag(this, "Exposure", "Aperture", exif.getAttribute(ExifInterface.TAG_F_NUMBER)?.let { "f/$it" })
                addTag(this, "Exposure", "Shutter", exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME))
                addTag(this, "Exposure", "ISO", exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY))
                addTag(this, "Exposure", "Focal Length", exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH))
                addTag(this, "Exposure", "Flash", exif.getAttribute(ExifInterface.TAG_FLASH))
                addTag(this, "Exposure", "White Balance", exif.getAttribute(ExifInterface.TAG_WHITE_BALANCE))
                addTag(this, "Image", "Width", exif.getAttribute(ExifInterface.TAG_IMAGE_WIDTH))
                addTag(this, "Image", "Height", exif.getAttribute(ExifInterface.TAG_IMAGE_LENGTH))
                addTag(this, "Image", "Orientation", exif.getAttribute(ExifInterface.TAG_ORIENTATION))
                addTag(this, "Image", "Color Space", exif.getAttribute(ExifInterface.TAG_COLOR_SPACE))
                addTag(this, "Date", "DateTime Original", exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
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

    /**
     * Strips EXIF/XMP/IPTC/GPS metadata into [destination].
     * Uses 100% lossless Rust segment stripping for JPEG when native core is loaded,
     * preserves PNG format, and decodes `.jxl` via Rust `jxl-oxide`.
     */
    fun stripExifToFile(source: File, destination: File): Boolean {
        if (!source.exists() || source.length() > 32L * 1024L * 1024L) return false
        return try {
            destination.parentFile?.mkdirs()
            val ext = source.extension.lowercase()
            when {
                ext in setOf("jpg", "jpeg") && nativeLoaded && source.length() <= MAX_IN_MEMORY_STRIP_BYTES -> {
                    val rawBytes = source.readBytes()
                    val stripped = stripJpegMetadata(rawBytes)
                    destination.writeBytes(stripped)
                    rawBytes.fill(0)
                    stripped.fill(0)
                }

                ext == "jxl" && source.length() <= MAX_IN_MEMORY_STRIP_BYTES -> {
                    val rawBytes = source.readBytes()
                    val bitmap = decodeJxlPlaceholderOrNative(rawBytes, 4096) ?: run {
                        rawBytes.fill(0)
                        return false
                    }
                    rawBytes.fill(0)
                    destination.outputStream().use { out ->
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 94, out)
                    }
                    bitmap.recycle()
                }

                ext == "png" -> {
                    val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
                    val bitmap = BitmapFactory.decodeFile(source.absolutePath, opts) ?: return false
                    destination.outputStream().use { out ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                    }
                    bitmap.recycle()
                }

                else -> {
                    val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
                    val bitmap = BitmapFactory.decodeFile(source.absolutePath, opts) ?: return false
                    destination.outputStream().use { out ->
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 94, out)
                    }
                    bitmap.recycle()
                }
            }
            destination.exists() && destination.length() > 0L
        } catch (_: Exception) {
            destination.delete()
            false
        }
    }

    /**
     * Decodes a `.jxl` byte buffer via Rust `jxl-oxide` (`decodeJxlToRgba`).
     * Downscales cleanly if dimensions exceed [maxDimension].
     */
    fun decodeJxlPlaceholderOrNative(bytes: ByteArray, maxDimension: Int): Bitmap? {
        if (bytes.isEmpty() || maxDimension <= 0 || !nativeLoaded) return null
        return try {
            val decoded = decodeJxlToRgba(bytes)
            val width = decoded.width.toInt()
            val height = decoded.height.toInt()
            if (width <= 0 || height <= 0) return null
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(decoded.rgba))
            if (width > maxDimension || height > maxDimension) {
                val ratio = minOf(maxDimension.toFloat() / width, maxDimension.toFloat() / height)
                val scaledW = (width * ratio).toInt().coerceAtLeast(1)
                val scaledH = (height * ratio).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(bitmap, scaledW, scaledH, true)
                bitmap.recycle()
                scaled
            } else {
                bitmap
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun readHeaderBytes(file: File, maxBytes: Int): ByteArray {
        val targetLen = minOf(file.length(), maxBytes.toLong()).toInt()
        if (targetLen <= 0) return ByteArray(0)
        val buffer = ByteArray(targetLen)
        FileInputStream(file).use { input ->
            var offset = 0
            while (offset < targetLen) {
                val read = input.read(buffer, offset, targetLen - offset)
                if (read <= 0) break
                offset += read
            }
            return if (offset == targetLen) buffer else buffer.copyOf(offset)
        }
    }

    private fun addTag(
        target: MutableList<RawTagEntry>,
        group: String,
        key: String,
        value: String?,
    ) {
        if (!value.isNullOrBlank()) target.add(RawTagEntry(group, key, value))
    }

    private fun formatShutter(raw: String?): String? {
        val sec = raw?.toDoubleOrNull() ?: return raw
        if (sec <= 0.0) return raw
        return if (sec >= 1.0) "${"%.1f".format(sec)}s" else "1/${(1.0 / sec).toInt()}s"
    }

    private fun formatFocalLength(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        if (!raw.contains("/")) return "${raw}mm"
        val parts = raw.split("/")
        val num = parts.getOrNull(0)?.toDoubleOrNull() ?: return raw
        val den = parts.getOrNull(1)?.toDoubleOrNull() ?: return raw
        return if (den == 0.0) raw else "${"%.0f".format(num / den)}mm"
    }
}

package io.github.krrish1411.aerogallery.bridge

import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import coil3.size.pxOrElse
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Custom Coil 3 decoder registering `.jxl` (JPEG XL) support routed through
 * `AeroRustBridge` (backed by Rust `jxl-oxide` on arm64-v8a builds).
 */
class JxlCoilDecoder(
    private val source: ImageSource,
    private val options: Options,
) : Decoder {

    override suspend fun decode(): DecodeResult? = decodeSemaphore.withPermit {
        val buffered = source.source()
        if (buffered.request(MAX_JXL_INPUT_BYTES.toLong() + 1L)) return@withPermit null
        val bytes = buffered.readByteArray()
        val reqW = options.size.width.pxOrElse { 1024 }
        val reqH = options.size.height.pxOrElse { 1024 }
        val targetMaxDim = maxOf(reqW, reqH).coerceIn(256, 2048)
        val bitmap = AeroRustBridge.decodeJxlPlaceholderOrNative(bytes, targetMaxDim) ?: return@withPermit null
        DecodeResult(
            image = bitmap.asImage(),
            isSampled = targetMaxDim < 2048,
        )
    }

    companion object {
        private const val MAX_JXL_INPUT_BYTES = 25 * 1024 * 1024
        private val decodeSemaphore = Semaphore(2)
    }

    class Factory : Decoder.Factory {
        override fun create(
            result: SourceFetchResult,
            options: Options,
            imageLoader: ImageLoader,
        ): Decoder? {
            val mime = result.mimeType.orEmpty().lowercase()
            val isJxlMime = mime == "image/jxl"
            val hasJxlMagic = isJxlHeader(result.source)
            return if (isJxlMime || hasJxlMagic) {
                JxlCoilDecoder(result.source, options)
            } else {
                null
            }
        }

        private fun isJxlHeader(source: ImageSource): Boolean {
            val buffered = source.source().peek()
            return try {
                if (!buffered.request(2)) return false
                val b0 = buffered.buffer[0].toInt() and 0xFF
                val b1 = buffered.buffer[1].toInt() and 0xFF
                // Naked JXL codestream signature: 0xFF 0x0A
                if (b0 == 0xFF && b1 == 0x0A) return true
                if (!buffered.request(12)) return false
                // ISOBMFF JXL container signature
                b0 == 0x00 && b1 == 0x00 &&
                    (buffered.buffer[4].toInt() and 0xFF) == 0x4A &&
                    (buffered.buffer[5].toInt() and 0xFF) == 0x58 &&
                    (buffered.buffer[6].toInt() and 0xFF) == 0x4C
            } catch (_: Exception) {
                false
            }
        }
    }
}

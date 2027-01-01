package io.github.krrish1411.aerogallery.ui.vault

import android.net.Uri
import android.util.Base64
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import io.github.krrish1411.aerogallery.bridge.VaultCryptoBridge
import io.github.krrish1411.aerogallery.data.VaultEntry
import java.io.IOException

/**
 * Zero-disk-plaintext Media3 DataSource for encrypted Vault videos.
 * Decrypts one 256 KB chunk at a time via Rust `decryptChunkAt` with O(1) seek
 * and zeroes the RAM chunk buffer on every eviction and on `close()`.
 */
@OptIn(UnstableApi::class)
class VaultChunkDataSource(
    private val encDirPath: String,
    private val entry: VaultEntry,
    masterKey: ByteArray,
    private val chunkSize: Int = 256 * 1024,
) : BaseDataSource(/* isNetwork = */ false) {

    private val localKey: ByteArray = masterKey.copyOf()

    private val baseNonce: ByteArray = Base64.decode(entry.nonceB64, Base64.NO_WRAP)
    private var activeUri: Uri? = null
    private var position: Long = 0L
    private var bytesRemaining: Long = 0L
    private var opened: Boolean = false

    private var cachedChunkIndex: Long = -1L
    private var cachedBytes: ByteArray? = null

    override fun open(dataSpec: DataSpec): Long {
        activeUri = dataSpec.uri
        transferInitializing(dataSpec)
        val total = entry.sizeBytes.coerceAtLeast(0L)
        if (dataSpec.position > total) {
            throw IOException("Seek position beyond vault entry size")
        }
        position = dataSpec.position
        bytesRemaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            minOf(dataSpec.length, total - position)
        } else {
            total - position
        }
        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining <= 0L) return C.RESULT_END_OF_INPUT

        val chunkIndex = position / chunkSize.toLong()
        if (chunkIndex >= entry.chunkCount.toLong()) return C.RESULT_END_OF_INPUT
        val inChunkOffset = (position % chunkSize.toLong()).toInt()
        val chunk = ensureChunkLoaded(chunkIndex)
        if (inChunkOffset >= chunk.size) return C.RESULT_END_OF_INPUT

        val toCopy = minOf(length.toLong(), bytesRemaining, (chunk.size - inChunkOffset).toLong()).toInt()
        System.arraycopy(chunk, inChunkOffset, buffer, offset, toCopy)
        position += toCopy
        bytesRemaining -= toCopy
        bytesTransferred(toCopy)
        return toCopy
    }

    override fun getUri(): Uri? = activeUri

    override fun close() {
        clearCachedChunk()
        localKey.fill(0)
        activeUri = null
        if (opened) {
            opened = false
            transferEnded()
        }
    }

    private fun ensureChunkLoaded(chunkIndex: Long): ByteArray {
        val existing = cachedBytes
        if (chunkIndex == cachedChunkIndex && existing != null) {
            return existing
        }
        clearCachedChunk()
        return try {
            val decrypted = VaultCryptoBridge.decryptChunkAt(
                dirPath = encDirPath,
                masterKey = localKey,
                baseNonce = baseNonce,
                fileUuid = entry.uuid,
                chunkIndex = chunkIndex,
            )
            cachedChunkIndex = chunkIndex
            cachedBytes = decrypted
            decrypted
        } catch (e: Exception) {
            throw IOException("Failed to decrypt vault chunk $chunkIndex", e)
        }
    }

    private fun clearCachedChunk() {
        cachedBytes?.fill(0)
        cachedBytes = null
        cachedChunkIndex = -1L
    }
}

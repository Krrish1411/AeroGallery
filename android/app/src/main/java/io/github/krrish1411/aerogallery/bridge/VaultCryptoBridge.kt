package io.github.krrish1411.aerogallery.bridge

import uniffi.aero_gallery_core.computeDhash9x8
import uniffi.aero_gallery_core.decryptVaultChunkAt
import uniffi.aero_gallery_core.generateRecoveryKey
import uniffi.aero_gallery_core.normalizeRecoveryKey
import uniffi.aero_gallery_core.vaultDecryptChunkFfi
import uniffi.aero_gallery_core.vaultDeriveKeyFfi
import uniffi.aero_gallery_core.vaultEncryptChunkFfi

/**
 * Fail-closed Vault & dHash FFI wrapper around generated `uniffi.aero_gallery_core` bindings.
 * Never falls back to incompatible PBKDF2/AES-GCM ciphertext if native Rust `.so` is absent.
 */
object VaultCryptoBridge {

    private fun requireNativeCore() {
        check(AeroRustBridge.isNativeCoreLoaded()) {
            "Native Vault crypto engine (libaero_gallery_core.so) is unavailable"
        }
    }

    fun deriveVaultKey(secret: ByteArray, salt: ByteArray): ByteArray {
        requireNativeCore()
        return vaultDeriveKeyFfi(secret, salt)
    }

    fun encryptVaultChunk(
        masterKey: ByteArray,
        baseNonce: ByteArray,
        fileUuid: String,
        chunkIndex: Long,
        plaintext: ByteArray,
    ): ByteArray {
        requireNativeCore()
        return vaultEncryptChunkFfi(masterKey, baseNonce, fileUuid, chunkIndex.toULong(), plaintext)
    }

    fun decryptVaultChunk(
        masterKey: ByteArray,
        baseNonce: ByteArray,
        fileUuid: String,
        chunkIndex: Long,
        ciphertext: ByteArray,
    ): ByteArray {
        requireNativeCore()
        return vaultDecryptChunkFfi(masterKey, baseNonce, fileUuid, chunkIndex.toULong(), ciphertext)
    }

    fun decryptChunkAt(
        dirPath: String,
        masterKey: ByteArray,
        baseNonce: ByteArray,
        fileUuid: String,
        chunkIndex: Long,
    ): ByteArray {
        requireNativeCore()
        return decryptVaultChunkAt(dirPath, masterKey, baseNonce, fileUuid, chunkIndex.toULong())
    }

    fun generateVaultRecoveryKey(): String {
        requireNativeCore()
        return generateRecoveryKey()
    }

    fun normalizeVaultRecoveryKey(input: String): String {
        return if (AeroRustBridge.isNativeCoreLoaded()) {
            normalizeRecoveryKey(input)
        } else {
            input.trim().uppercase().filter { it.isLetterOrDigit() }
        }
    }

    fun computeDhash9x8Safe(gray72: ByteArray): Long {
        if (gray72.size < 72) return 0L
        if (AeroRustBridge.isNativeCoreLoaded()) {
            runCatching { return computeDhash9x8(gray72).toLong() }
        }
        var hash = 0L
        var bit = 0
        for (row in 0 until 8) {
            val rowStart = row * 9
            for (col in 0 until 8) {
                val left = gray72[rowStart + col].toInt() and 0xFF
                val right = gray72[rowStart + col + 1].toInt() and 0xFF
                if (left > right) hash = hash or (1L shl bit)
                bit++
            }
        }
        return hash
    }
}

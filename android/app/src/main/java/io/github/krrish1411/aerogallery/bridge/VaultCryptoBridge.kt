package io.github.krrish1411.aerogallery.bridge

import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import uniffi.aero_gallery_core.computeDhash9x8
import uniffi.aero_gallery_core.vaultDecryptChunkFfi
import uniffi.aero_gallery_core.vaultDeriveKeyFfi
import uniffi.aero_gallery_core.vaultEncryptChunkFfi

/**
 * Clean Vault & dHash FFI wrapper around generated `uniffi.aero_gallery_core` bindings.
 * Falls back cleanly to JVM PBKDF2WithHmacSHA256 / AES-256-GCM when native `.so` is absent.
 */
object VaultCryptoBridge {

    fun deriveVaultKey(secret: ByteArray, salt: ByteArray): ByteArray {
        if (AeroRustBridge.isNativeCoreLoaded()) {
            runCatching {
                return vaultDeriveKeyFfi(secret, salt)
            }
        }
        val chars = String(secret, Charsets.UTF_8).toCharArray()
        val spec = PBEKeySpec(chars, salt, 120_000, 256)
        chars.fill('\u0000')
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    fun encryptVaultChunk(
        masterKey: ByteArray,
        baseNonce: ByteArray,
        fileUuid: String,
        chunkIndex: Long,
        plaintext: ByteArray,
    ): ByteArray {
        if (AeroRustBridge.isNativeCoreLoaded()) {
            return vaultEncryptChunkFfi(masterKey, baseNonce, fileUuid, chunkIndex.toULong(), plaintext)
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val iv = deriveIv12(baseNonce, chunkIndex)
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(masterKey, "AES"), GCMParameterSpec(128, iv))
        cipher.updateAAD("$fileUuid:$chunkIndex".toByteArray(Charsets.UTF_8))
        return cipher.doFinal(plaintext)
    }

    fun decryptVaultChunk(
        masterKey: ByteArray,
        baseNonce: ByteArray,
        fileUuid: String,
        chunkIndex: Long,
        ciphertext: ByteArray,
    ): ByteArray {
        if (AeroRustBridge.isNativeCoreLoaded()) {
            return vaultDecryptChunkFfi(masterKey, baseNonce, fileUuid, chunkIndex.toULong(), ciphertext)
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val iv = deriveIv12(baseNonce, chunkIndex)
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(masterKey, "AES"), GCMParameterSpec(128, iv))
        cipher.updateAAD("$fileUuid:$chunkIndex".toByteArray(Charsets.UTF_8))
        return cipher.doFinal(ciphertext)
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

    private fun deriveIv12(baseNonce: ByteArray, chunkIndex: Long): ByteArray {
        val iv = ByteArray(12)
        for (i in 0 until 12) {
            iv[i] = baseNonce.getOrElse(i) { 0 }
        }
        for (i in 0 until 8) {
            iv[i] = (iv[i].toInt() xor ((chunkIndex shr (i * 8)) and 0xFF).toInt()).toByte()
        }
        return iv
    }
}

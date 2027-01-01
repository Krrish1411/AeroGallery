package io.github.krrish1411.aerogallery.platform

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import io.github.krrish1411.aerogallery.data.VaultStorageHelpers
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Strict hardware biometric helper for Aero Vault (SECURITY.md Section 2).
 *
 * Uses `BIOMETRIC_STRONG` ONLY bound directly to an `AndroidKeyStore` `AES-256-GCM`
 * `CryptoObject` cipher invalidated by new biometric enrollment.
 */
object BiometricStrongHelper {

    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "aero_vault_biometric_mk"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private var activePrompt: BiometricPrompt? = null

    fun canAuthenticateStrong(context: Context): Boolean {
        val manager = BiometricManager.from(context)
        return manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS
    }

    fun ensureHardwareKeyExists(): SecretKey? = runCatching {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return@runCatching it }

        fun buildSpec(useStrongBox: Boolean): KeyGenParameterSpec {
            val builder = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setUserAuthenticationRequired(true)
                .setInvalidatedByBiometricEnrollment(true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                builder.setIsStrongBoxBacked(useStrongBox)
            }
            return builder.build()
        }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        try {
            generator.init(buildSpec(useStrongBox = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P))
            generator.generateKey()
        } catch (_: StrongBoxUnavailableException) {
            // Fallback seamlessly to standard hardware TEE KeyStore on devices without StrongBox.
            generator.init(buildSpec(useStrongBox = false))
            generator.generateKey()
        }
    }.getOrNull()

    private fun clearInvalidatedKeyAndWrap(context: Context) {
        runCatching {
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            if (ks.containsAlias(KEY_ALIAS)) ks.deleteEntry(KEY_ALIAS)
        }
        bioWrapFile(context).delete()
        File(context.filesDir, ".avlt/bio.wrap.bak").delete()
    }

    fun getEncryptCipher(context: Context): Cipher? = try {
        val key = ensureHardwareKeyExists() ?: return null
        Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key) }
    } catch (_: KeyPermanentlyInvalidatedException) {
        clearInvalidatedKeyAndWrap(context)
        runCatching {
            val freshKey = ensureHardwareKeyExists() ?: return null
            Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, freshKey) }
        }.getOrNull()
    } catch (_: Exception) {
        null
    }

    fun getDecryptCipher(context: Context): Cipher? = try {
        val iv = readBiometricIv(context) ?: return null
        val key = ensureHardwareKeyExists() ?: return null
        Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        }
    } catch (_: KeyPermanentlyInvalidatedException) {
        clearInvalidatedKeyAndWrap(context)
        null
    } catch (_: Exception) {
        null
    }

    fun saveBiometricWrappedKey(context: Context, cipher: Cipher, masterKey: ByteArray): Boolean = runCatching {
        val wrapped = cipher.doFinal(masterKey)
        val obj = JSONObject()
            .put("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .put("ct", Base64.encodeToString(wrapped, Base64.NO_WRAP))
        val target = bioWrapFile(context)
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "bio.wrap.tmp")
        tmp.outputStream().use { out ->
            out.write(obj.toString().toByteArray(Charsets.UTF_8))
            out.flush()
            out.fd.sync()
        }
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
        true
    }.getOrDefault(false)

    fun unwrapBiometricKey(context: Context, cipher: Cipher): ByteArray? = runCatching {
        val file = bioWrapFile(context)
        if (!file.exists()) return@runCatching null
        val obj = JSONObject(file.readText())
        val ct = Base64.decode(obj.getString("ct"), Base64.NO_WRAP)
        cipher.doFinal(ct)
    }.getOrNull()

    fun hasWrappedBiometricKey(context: Context): Boolean = bioWrapFile(context).exists()

    private fun readBiometricIv(context: Context): ByteArray? = runCatching {
        val file = bioWrapFile(context)
        if (!file.exists()) return@runCatching null
        val obj = JSONObject(file.readText())
        Base64.decode(obj.getString("iv"), Base64.NO_WRAP)
    }.getOrNull()

    private fun bioWrapFile(context: Context): File = File(context.filesDir, ".avlt/bio.wrap")

    fun authenticate(
        activity: FragmentActivity,
        cipher: Cipher,
        title: String = "Unlock Aero Vault",
        subtitle: String = "Verify with fingerprint or face",
        onSuccess: (Cipher) -> Unit,
        onUseVaultPin: () -> Unit,
        onError: (String) -> Unit,
    ) {
        clearPendingAuth()
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    activePrompt = null
                    val unlockedCipher = result.cryptoObject?.cipher
                    if (unlockedCipher != null) {
                        onSuccess(unlockedCipher)
                    } else {
                        onError("Hardware cipher unavailable — use Vault PIN")
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    activePrompt = null
                    if (errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON) {
                        onUseVaultPin()
                    } else {
                        onError(errString.toString())
                    }
                }
            },
        )

        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .setNegativeButtonText("Use Vault PIN")
            .build()

        activePrompt = prompt
        prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
    }

    /** Must be invoked in `onPause()` to clear stale biometric dialogs immediately. */
    fun clearPendingAuth() {
        runCatching { activePrompt?.cancelAuthentication() }
        activePrompt = null
    }
}

package io.github.krrish1411.aerogallery.platform

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * Strict hardware biometric helper for Aero Vault (SECURITY.md Section 2).
 *
 * Allows Class-3 Fingerprint / Face unlock (`BIOMETRIC_STRONG`) ONLY.
 * System PIN/Pattern fallback is strictly excluded; negative button routes to
 * Aero Vault's own Argon2id PIN pad.
 */
object BiometricStrongHelper {

    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "aero_vault_biometric_mk"
    private var activePrompt: BiometricPrompt? = null

    fun canAuthenticateStrong(context: Context): Boolean {
        val manager = BiometricManager.from(context)
        return manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS
    }

    fun ensureHardwareKeyExists(): SecretKey? = runCatching {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return@runCatching it }

        val specBuilder = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { specBuilder.setIsStrongBoxBacked(true) }
        }

        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER).run {
            init(specBuilder.build())
            generateKey()
        }
    }.getOrNull()

    fun authenticate(
        activity: FragmentActivity,
        title: String = "Unlock Aero Vault",
        subtitle: String = "Verify with fingerprint or face",
        onSuccess: () -> Unit,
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
                    onSuccess()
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
        prompt.authenticate(info)
    }

    /**
     * Must be invoked in `onPause()` to clear stale biometric dialogs immediately.
     */
    fun clearPendingAuth() {
        runCatching { activePrompt?.cancelAuthentication() }
        activePrompt = null
    }
}

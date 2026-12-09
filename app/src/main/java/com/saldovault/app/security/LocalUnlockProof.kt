package com.saldovault.app.security

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import androidx.annotation.RequiresApi
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * Cryptographic proof for the optional local screen lock. This dedicated key
 * never opens, replaces, or encrypts the wallet database or backups.
 */
internal object LocalUnlockProof {
    private const val MODERN = "saldovault.screen-unlock.auth-per-use.v1"
    private const val LEGACY = "saldovault.screen-unlock.credential-window.v1"
    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    @Suppress("DEPRECATION")
    private fun getOrCreate(alias: String): SecretKey {
        val keyStore = store()
        (keyStore.getKey(alias, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT)
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setUserAuthenticationRequired(true)
        if (alias == MODERN && Build.VERSION.SDK_INT >= 30) {
            spec.setUserAuthenticationParameters(0,
                KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
        } else {
            // Android 28-29 device-credential fallback. A successful activity
            // result alone is not enough; the Keystore must permit this use.
            spec.setUserAuthenticationValidityDurationSeconds(30)
        }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            .apply { init(spec.build()) }.generateKey()
    }

    private fun initializedCipher(alias: String): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, getOrCreate(alias))
        }

    @RequiresApi(30)
    fun prepareModern(): Cipher {
        check(Build.VERSION.SDK_INT >= 30)
        return try { initializedCipher(MODERN) }
        catch (_: KeyPermanentlyInvalidatedException) {
            // Only this disposable screen-unlock proof key may be recreated.
            store().deleteEntry(MODERN)
            initializedCipher(MODERN)
        }
    }

    fun prepareLegacy() {
        check(Build.VERSION.SDK_INT < 30)
        getOrCreate(LEGACY)
    }

    fun completeLegacy(): Boolean = try {
        check(Build.VERSION.SDK_INT < 30)
        complete(initializedCipher(LEGACY))
    } catch (_: Exception) { false }

    fun complete(cipher: Cipher?): Boolean {
        if (cipher == null) return false
        val challenge = ByteArray(32).also { SecureRandom().nextBytes(it) }
        return try {
            val proof = cipher.doFinal(challenge)
            try { proof.size > challenge.size } finally { proof.fill(0) }
        } catch (_: Exception) { false }
        finally { challenge.fill(0) }
    }
}

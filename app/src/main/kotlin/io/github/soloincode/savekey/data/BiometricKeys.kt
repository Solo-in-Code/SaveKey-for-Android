// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import io.github.soloincode.savekey.R
import java.security.KeyStore
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Keeps each database's derived master key (never the password) on this phone, encrypted with an
 * Android Keystore key that works only right after a fingerprint or face check, and that Android
 * deletes when a new fingerprint or face is added. The same idea as the iPhone app's
 * BiometricKeyStore (Keychain with biometryCurrentSet).
 *
 * Only "strong" biometrics (Android class 3) can unlock Keystore keys. On many phones that is
 * the fingerprint sensor only; their face unlock is not secure enough for this.
 */
object BiometricKeys {
    private const val KEYSTORE = "AndroidKeyStore"
    private const val ALIAS = "savekey.biometric.v1"
    private const val PREFS = "biometric_keys"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    /** The stored key can't be used any more: fingerprints or faces were added or removed. */
    class Invalidated : Exception()

    fun isAvailable(context: Context): Boolean =
        BiometricManager.from(context).canAuthenticate(BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

    /** "fingerprint", "face" or "biometrics", for texts such as "Unlock with fingerprint". */
    fun name(context: Context): String {
        val pm = context.packageManager
        val fingerprint = pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
        val face = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && pm.hasSystemFeature(PackageManager.FEATURE_FACE)
        return context.getString(
            when {
                // A fingerprint sensor is what strong biometrics means on almost every phone.
                fingerprint -> R.string.biometric_fingerprint
                face -> R.string.biometric_face
                else -> R.string.biometric_generic
            },
        )
    }

    fun hasKey(context: Context, uri: String): Boolean = prefs(context).contains(uri)

    fun delete(context: Context, uri: String) {
        prefs(context).edit().remove(uri).apply()
    }

    /** A cipher to encrypt a master key, to be authorised by the fingerprint prompt. */
    fun encryptCipher(context: Context): Cipher {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        try {
            cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        } catch (_: KeyPermanentlyInvalidatedException) {
            // Fingerprints changed: every stored key is unreadable now. Start again with a new key.
            forgetAll(context)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        }
        return cipher
    }

    /** Encrypts and keeps [rawKey] for the database, with a cipher the prompt authorised. */
    fun store(context: Context, uri: String, cipher: Cipher, rawKey: ByteArray) {
        val sealed = cipher.doFinal(rawKey)
        val value = b64(cipher.iv) + ":" + b64(sealed)
        prefs(context).edit().putString(uri, value).apply()
    }

    /**
     * A cipher to decrypt the database's stored key, to be authorised by the fingerprint prompt.
     * Null if nothing is stored.
     * @throws Invalidated if fingerprints or faces changed; all stored keys are then deleted.
     */
    fun decryptCipher(context: Context, uri: String): Cipher? {
        val stored = prefs(context).getString(uri, null) ?: return null
        val iv = Base64.decode(stored.substringBefore(':'), Base64.NO_WRAP)
        val key = existingSecretKey()
        if (key == null) {
            forgetAll(context)
            throw Invalidated()
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        try {
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        } catch (_: KeyPermanentlyInvalidatedException) {
            forgetAll(context)
            throw Invalidated()
        }
        return cipher
    }

    /**
     * Decrypts the stored key with a cipher the prompt authorised.
     * @throws Invalidated if it can't be decrypted; it is then deleted.
     */
    fun load(context: Context, uri: String, cipher: Cipher): ByteArray {
        val stored = prefs(context).getString(uri, null) ?: throw Invalidated()
        return try {
            cipher.doFinal(Base64.decode(stored.substringAfter(':'), Base64.NO_WRAP))
        } catch (_: AEADBadTagException) {
            delete(context, uri)
            throw Invalidated()
        }
    }

    private fun forgetAll(context: Context) {
        runCatching { keyStore().deleteEntry(ALIAS) }
        prefs(context).edit().clear().apply()
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun b64(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun keyStore() = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    private fun existingSecretKey(): SecretKey? = keyStore().getKey(ALIAS, null) as? SecretKey

    private fun secretKey(): SecretKey {
        existingSecretKey()?.let { return it }
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Every use needs a fresh strong-biometric check (no time window, no PIN instead).
            spec.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(spec.build())
        return generator.generateKey()
    }
}

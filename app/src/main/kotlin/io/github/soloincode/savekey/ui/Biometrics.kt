// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import android.content.Context
import android.content.ContextWrapper
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import javax.crypto.Cipher

/** Shows Android's fingerprint / face prompt to authorise a Keystore cipher. */
object Biometrics {
    sealed class Result {
        class Success(val cipher: Cipher) : Result()

        /** The user cancelled or chose to type the password. */
        data object Cancelled : Result()

        /** Too many attempts, sensor unavailable…: Android's own message. */
        class Failed(val message: String) : Result()
    }

    fun prompt(
        context: Context,
        title: String,
        subtitle: String,
        negativeButton: String,
        cipher: Cipher,
        onResult: (Result) -> Unit,
    ) {
        val activity = context.findActivity() ?: return onResult(Result.Cancelled)
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    val authorised = result.cryptoObject?.cipher
                    onResult(if (authorised != null) Result.Success(authorised) else Result.Cancelled)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onResult(
                        when (errorCode) {
                            BiometricPrompt.ERROR_USER_CANCELED,
                            BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                            BiometricPrompt.ERROR_CANCELED -> Result.Cancelled
                            else -> Result.Failed(errString.toString())
                        },
                    )
                }
                // onAuthenticationFailed (a finger not recognised): the prompt stays open and says so.
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButtonText(negativeButton)
            .setAllowedAuthenticators(BIOMETRIC_STRONG)
            .setConfirmationRequired(false)
            .build()
        prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
    }

    private fun Context.findActivity(): FragmentActivity? {
        var c: Context? = this
        while (c is ContextWrapper) {
            if (c is FragmentActivity) return c
            c = c.baseContext
        }
        return null
    }
}

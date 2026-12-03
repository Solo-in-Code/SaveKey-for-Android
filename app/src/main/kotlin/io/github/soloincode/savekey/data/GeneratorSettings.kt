// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.data

import android.content.Context
import io.github.soloincode.savekey.core.PassphraseOptions
import io.github.soloincode.savekey.core.PasswordOptions
import org.json.JSONObject

/** The generator's last settings, kept like the iPhone app's (they hold no secrets). */
object GeneratorSettings {
    private const val PREFS = "generator"

    fun usesPassphrase(context: Context): Boolean = prefs(context).getBoolean("passphrase", false)

    fun password(context: Context): PasswordOptions {
        val j = prefs(context).getString("password", null)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return PasswordOptions()
        val d = PasswordOptions()
        return PasswordOptions(
            length = j.optInt("length", d.length).coerceIn(4, 128),
            uppercase = j.optBoolean("uppercase", d.uppercase),
            lowercase = j.optBoolean("lowercase", d.lowercase),
            digits = j.optBoolean("digits", d.digits),
            minus = j.optBoolean("minus", d.minus),
            underline = j.optBoolean("underline", d.underline),
            space = j.optBoolean("space", d.space),
            special = j.optBoolean("special", d.special),
            brackets = j.optBoolean("brackets", d.brackets),
            extendedAscii = j.optBoolean("extendedAscii", d.extendedAscii),
            excludeAmbiguous = j.optBoolean("excludeAmbiguous", d.excludeAmbiguous),
            requireEveryGroup = j.optBoolean("requireEveryGroup", d.requireEveryGroup),
            customCharacters = j.optString("customCharacters", d.customCharacters),
            excludedCharacters = j.optString("excludedCharacters", d.excludedCharacters),
        )
    }

    fun passphrase(context: Context): PassphraseOptions {
        val j = prefs(context).getString("passphraseOptions", null)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return PassphraseOptions()
        val d = PassphraseOptions()
        return PassphraseOptions(
            wordCount = j.optInt("wordCount", d.wordCount).coerceIn(3, 12),
            separator = j.optString("separator", d.separator),
            capitalization = runCatching { PassphraseOptions.Capitalization.valueOf(j.optString("capitalization")) }.getOrDefault(d.capitalization),
            appendDigit = j.optBoolean("appendDigit", d.appendDigit),
        )
    }

    fun save(context: Context, usesPassphrase: Boolean, password: PasswordOptions, passphrase: PassphraseOptions) {
        val p = JSONObject()
            .put("length", password.length).put("uppercase", password.uppercase).put("lowercase", password.lowercase)
            .put("digits", password.digits).put("minus", password.minus).put("underline", password.underline)
            .put("space", password.space).put("special", password.special).put("brackets", password.brackets)
            .put("extendedAscii", password.extendedAscii).put("excludeAmbiguous", password.excludeAmbiguous)
            .put("requireEveryGroup", password.requireEveryGroup).put("customCharacters", password.customCharacters)
            .put("excludedCharacters", password.excludedCharacters)
        val pp = JSONObject()
            .put("wordCount", passphrase.wordCount).put("separator", passphrase.separator)
            .put("capitalization", passphrase.capitalization.name).put("appendDigit", passphrase.appendDigit)
        prefs(context).edit()
            .putBoolean("passphrase", usesPassphrase)
            .putString("password", p.toString())
            .putString("passphraseOptions", pp.toString())
            .apply()
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

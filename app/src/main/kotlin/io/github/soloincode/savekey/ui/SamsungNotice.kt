// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import android.content.Context
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.data.SecureClipboard

/**
 * Samsung phones save everything that is copied in their own clipboard history, which apps
 * can't delete from. After a secret is copied on a Samsung phone, this tells the user to
 * delete it there, until they choose "Don't show again".
 */
object SamsungNotice {
    private const val PREFS = "settings"
    private const val KEY_OFF = "samsung_notice_off"

    var visible by mutableStateOf(false)
        private set

    fun afterSecretCopied(context: Context) {
        // About the timer: shown only when there is one.
        if (!SecureClipboard.isSamsung || SecureClipboard.timeoutSeconds <= 0) return
        if (context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_OFF, false)) return
        visible = true
    }

    fun dismiss() {
        visible = false
    }

    fun turnOff(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_OFF, true).apply()
        visible = false
    }
}

@Composable
fun SamsungNoticeHost() {
    if (!SamsungNotice.visible) return
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = { SamsungNotice.dismiss() },
        title = { Text(stringResource(R.string.samsung_notice_title)) },
        text = {
            Text(stringResource(R.string.samsung_notice_text, shortDuration(context, SecureClipboard.timeoutSeconds)))
        },
        confirmButton = {
            TextButton(onClick = { SamsungNotice.dismiss() }) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = {
            TextButton(onClick = { SamsungNotice.turnOff(context) }) { Text(stringResource(R.string.dont_show_again)) }
        },
    )
}

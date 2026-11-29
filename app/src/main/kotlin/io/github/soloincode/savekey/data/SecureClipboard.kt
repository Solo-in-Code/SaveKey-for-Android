// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.data

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Copies secrets so that Android hides their preview (Android 13+), and clears them after
 * [TIMEOUT_SECONDS] and when the database locks, like the iPhone app.
 */
object SecureClipboard {
    const val TIMEOUT_SECONDS = 60
    private const val LABEL = "SaveKey"
    private const val EXTRA_IS_SENSITIVE = "android.content.extra.IS_SENSITIVE" // ClipDescription.EXTRA_IS_SENSITIVE

    private val handler = Handler(Looper.getMainLooper())
    private var owned = false

    fun copy(context: Context, text: String, sensitive: Boolean = true) {
        val app = context.applicationContext
        val cm = app.getSystemService(ClipboardManager::class.java) ?: return
        val clip = ClipData.newPlainText(LABEL, text)
        if (sensitive) clip.description.extras = PersistableBundle().apply { putBoolean(EXTRA_IS_SENSITIVE, true) }
        cm.setPrimaryClip(clip)
        owned = true
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ clearIfOwned(app) }, TIMEOUT_SECONDS * 1000L)
    }

    /**
     * Clears the clipboard if it still holds what SaveKey copied. Android 10+ hides the clipboard
     * from apps in the background; then SaveKey can't check and clears it anyway.
     */
    fun clearIfOwned(context: Context) {
        if (!owned) return
        owned = false
        handler.removeCallbacksAndMessages(null)
        val cm = context.applicationContext.getSystemService(ClipboardManager::class.java) ?: return
        val label = try {
            cm.primaryClipDescription?.label
        } catch (_: Exception) {
            null
        }
        if (label != null && label != LABEL) return // someone copied something else since
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            cm.clearPrimaryClip()
        } else {
            cm.setPrimaryClip(ClipData.newPlainText("", ""))
        }
    }
}

/** A short message at the bottom of the screen ("Password copied · clears in 60 s"). */
object Toasts {
    var message by mutableStateOf<String?>(null)
        private set
    var serial by mutableStateOf(0)
        private set

    fun show(text: String) {
        message = text
        serial++
    }

    fun dismiss(forSerial: Int) {
        if (serial == forSerial) message = null
    }
}

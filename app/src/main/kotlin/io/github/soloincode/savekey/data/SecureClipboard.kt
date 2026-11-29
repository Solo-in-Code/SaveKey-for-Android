// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.data

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Copies text like the iPhone app: secrets (passwords, protected fields) are hidden from the
 * clipboard preview on Android 13+ and cleared after [TIMEOUT_SECONDS] and when the database
 * locks; usernames and URLs are copied without a timer.
 *
 * The timer runs through WorkManager, not a timer inside the app: Android 14 pauses apps in the
 * background, so a timer in SaveKey would not fire until the user came back.
 */
object SecureClipboard {
    const val TIMEOUT_SECONDS = 60
    private const val LABEL = "SaveKey"
    private const val EXTRA_IS_SENSITIVE = "android.content.extra.IS_SENSITIVE" // ClipDescription.EXTRA_IS_SENSITIVE
    private const val WORK_NAME = "clear-clipboard"

    /** When the copied secret is due to be cleared (elapsedRealtime), or null. */
    private var clearAt: Long? = null

    fun copy(context: Context, text: String, sensitive: Boolean) {
        val app = context.applicationContext
        val cm = app.getSystemService(ClipboardManager::class.java) ?: return
        val clip = ClipData.newPlainText(LABEL, text)
        if (sensitive) clip.description.extras = PersistableBundle().apply { putBoolean(EXTRA_IS_SENSITIVE, true) }
        cm.setPrimaryClip(clip)
        val work = WorkManager.getInstance(app)
        if (sensitive) {
            clearAt = SystemClock.elapsedRealtime() + TIMEOUT_SECONDS * 1000L
            work.enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<ClearClipboardWorker>().setInitialDelay(TIMEOUT_SECONDS.toLong(), TimeUnit.SECONDS).build(),
            )
        } else {
            // A plain copy replaces the secret, so nothing is left to clear.
            clearAt = null
            work.cancelUniqueWork(WORK_NAME)
        }
    }

    /** On lock: clears a secret SaveKey copied that is still waiting to be cleared. */
    fun clearPending(context: Context) {
        if (clearAt == null) return
        clear(context)
    }

    /** When SaveKey comes back to the front: clears a secret whose time is up. */
    fun clearIfOverdue(context: Context) {
        val due = clearAt ?: return
        if (SystemClock.elapsedRealtime() >= due) clear(context)
    }

    /**
     * Clears the clipboard unless it visibly holds something else. In the background Android 10+
     * hides the clipboard from SaveKey; then it can't check and clears it anyway.
     */
    internal fun clear(context: Context) {
        clearAt = null
        val app = context.applicationContext
        WorkManager.getInstance(app).cancelUniqueWork(WORK_NAME)
        val cm = app.getSystemService(ClipboardManager::class.java) ?: return
        val label = try {
            cm.primaryClipDescription?.label
        } catch (_: Exception) {
            null
        }
        if (label != null && label != LABEL) return // the user copied something else since
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                cm.clearPrimaryClip()
            } else {
                cm.setPrimaryClip(ClipData.newPlainText("", ""))
            }
        } catch (_: Exception) {
        }
    }
}

/** Runs [SecureClipboard.TIMEOUT_SECONDS] after a secret was copied, even if SaveKey is paused. */
class ClearClipboardWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        SecureClipboard.clear(applicationContext)
        return Result.success()
    }
}

/** A short message at the bottom of the screen ("Password copied · clears in 1 min"). */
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

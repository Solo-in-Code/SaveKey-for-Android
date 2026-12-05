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
 * clipboard preview on Android 13+ and cleared after [timeoutSeconds] (the setting; 0 = never) and,
 * if set, when the database locks; usernames and URLs are copied without a timer.
 *
 * Android 14 pauses apps in the background and Samsung phones delay background jobs, so the
 * timer runs in [ClipboardClearService] (a short foreground service, as other Android password
 * managers do), with a WorkManager job as a backup if the service can't run.
 */
object SecureClipboard {
    /** The "Clear clipboard after" setting, in seconds; 0 = never. */
    val timeoutSeconds: Int get() = AppSettings.clipboardTimeout

    /** Android stops a short foreground service after about 3 minutes; longer timers use WorkManager only. */
    private const val SERVICE_LIMIT_SECONDS = 170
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
        val timeout = timeoutSeconds
        if (sensitive && timeout <= 0) {
            // "Never": no timer; still cleared on lock if that setting is on.
            ClipboardLog.add(app, "Secret copied, no timer (setting: never)")
            clearAt = Long.MAX_VALUE
            setPending(app, false)
            work.cancelUniqueWork(WORK_NAME)
            ClipboardClearService.stop(app)
        } else if (sensitive) {
            ClipboardLog.add(app, "Secret copied (Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER})")
            clearAt = SystemClock.elapsedRealtime() + timeout * 1000L
            lastSecretCopy = System.currentTimeMillis()
            setPending(app, true)
            if (timeout <= SERVICE_LIMIT_SECONDS) ClipboardClearService.start(app, timeout) else ClipboardClearService.stop(app)
            work.enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<ClearClipboardWorker>().setInitialDelay(timeout.toLong(), TimeUnit.SECONDS).build(),
            )
        } else {
            // A plain copy replaces the secret, so nothing is left to clear.
            clearAt = null
            setPending(app, false)
            work.cancelUniqueWork(WORK_NAME)
            ClipboardClearService.stop(app)
        }
    }

    /** On lock: clears a secret SaveKey copied that is still waiting to be cleared (if that setting is on). */
    fun clearPending(context: Context) {
        if (clearAt == null || !AppSettings.clearClipboardOnLock) return
        clear(context, "database locked")
    }

    /** When SaveKey comes back to the front: clears a secret whose time is up. */
    fun clearIfOverdue(context: Context) {
        val due = clearAt
        if (due != null && SystemClock.elapsedRealtime() >= due) clear(context, "back in SaveKey, time was up")
        checkAfterReturn(context)
    }

    /**
     * Whether a copied secret still waits to be cleared. Kept on the phone (not only in memory),
     * so the backup job knows the answer even if Android restarted SaveKey in between.
     */
    private fun setPending(context: Context, pending: Boolean) {
        context.getSharedPreferences("clipboard", Context.MODE_PRIVATE).edit().putBoolean("pending", pending).commit()
    }

    internal fun isPending(context: Context): Boolean =
        context.getSharedPreferences("clipboard", Context.MODE_PRIVATE).getBoolean("pending", false)

    /** Samsung phones keep their own clipboard history, which apps can't delete from. */
    val isSamsung: Boolean get() = Build.MANUFACTURER.equals("samsung", ignoreCase = true)

    /** When the last secret was copied (milliseconds since 1970), for the test log. */
    private var lastSecretCopy = 0L

    /**
     * Test log: when coming back to SaveKey within 10 minutes of copying a secret, records whether
     * the clipboard still holds SaveKey's copy. Only the label is read, never the content.
     */
    private fun checkAfterReturn(context: Context) {
        val since = System.currentTimeMillis() - lastSecretCopy
        if (lastSecretCopy == 0L || since > 10 * 60_000L || since < 5_000L) return
        val cm = context.applicationContext.getSystemService(ClipboardManager::class.java) ?: return
        val label = try {
            cm.primaryClipDescription?.label?.toString()
        } catch (e: Exception) {
            "error: ${e.javaClass.simpleName}"
        }
        val state = when {
            label == null -> "empty or not visible"
            label == LABEL -> "STILL HOLDS SAVEKEY'S COPY"
            label.isEmpty() -> "empty (cleared)"
            else -> "something else (label \"$label\")"
        }
        ClipboardLog.add(context, "Back in SaveKey after ${since / 1000} s: clipboard $state")
    }

    /**
     * Clears the clipboard unless it visibly holds something else. In the background Android 10+
     * hides the clipboard from SaveKey; then it can't check and clears it anyway.
     */
    internal fun clear(context: Context, reason: String) {
        clearAt = null
        val app = context.applicationContext
        setPending(app, false)
        ClipboardLog.add(app, "Clearing: $reason")
        WorkManager.getInstance(app).cancelUniqueWork(WORK_NAME)
        ClipboardClearService.stop(app)
        val cm = app.getSystemService(ClipboardManager::class.java) ?: return
        val label = try {
            cm.primaryClipDescription?.label
        } catch (_: Exception) {
            null
        }
        // The user copied something else since (only when Android lets SaveKey see it).
        if (!label.isNullOrEmpty() && label != LABEL) {
            ClipboardLog.add(app, "Skipped: clipboard holds something else (label \"$label\")")
            return
        }
        val steps = mutableListOf("seen: ${if (label == null) "not visible" else "SaveKey's copy"}")
        if (isSamsung) {
            // Samsung keeps its own clipboard history, which apps can't delete from, and pastes its
            // newest item even after the clipboard is cleared; an empty text is not kept there.
            // A blank space becomes the newest item instead, so Paste and the keyboard's
            // suggestion give a blank, not the password (1Password does the same).
            try {
                cm.setPrimaryClip(ClipData.newPlainText("", " "))
                steps.add("blank space set (Samsung)")
            } catch (e: Exception) {
                steps.add("blank space FAILED (${e.javaClass.simpleName})")
            }
        } else {
            // An empty clip first, then clear.
            try {
                cm.setPrimaryClip(ClipData.newPlainText("", ""))
                steps.add("empty clip set")
            } catch (e: Exception) {
                steps.add("empty clip FAILED (${e.javaClass.simpleName})")
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                try {
                    cm.clearPrimaryClip()
                    steps.add("cleared")
                } catch (e: Exception) {
                    steps.add("clear FAILED (${e.javaClass.simpleName})")
                }
            }
        }
        ClipboardLog.add(app, steps.joinToString(", "))
    }
}

/** Runs [SecureClipboard.timeoutSeconds] after a secret was copied, even if SaveKey is paused. */
class ClearClipboardWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        // The countdown service usually got there first; clearing twice would add a second
        // blank item to Samsung's clipboard history.
        if (SecureClipboard.isPending(applicationContext)) {
            SecureClipboard.clear(applicationContext, "background job (WorkManager)")
        }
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

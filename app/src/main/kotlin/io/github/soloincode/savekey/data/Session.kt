// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.data

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.soloincode.savekey.core.Database
import java.util.UUID

/** The screens of the app. The back stack lives in [Session] so it survives screen rotation. */
sealed interface Screen {
    data object Databases : Screen
    data class Unlock(val uri: String) : Screen
    data class Group(val uuid: UUID) : Screen
    data class Entry(val uuid: UUID) : Screen
}

/**
 * The open database, held only in memory. Locking drops it; the app process ending drops it too,
 * so a database is never left unlocked on disk.
 */
object Session {
    /** Seconds in the background before the database locks (iPhone default). */
    const val LOCK_TIMEOUT_SECONDS = 60

    var database by mutableStateOf<Database?>(null)
        private set
    var ref by mutableStateOf<DatabaseRef?>(null)
        private set

    val backStack = mutableStateListOf<Screen>(Screen.Databases)
    val current: Screen get() = backStack.last()

    private var backgroundedAt: Long? = null

    fun push(screen: Screen) {
        backStack.add(screen)
    }

    /** Goes back one screen. Leaving the top group of a database locks it. */
    fun back(context: Context) {
        if (backStack.size <= 1) return
        val top = backStack.last()
        if (top is Screen.Group && top.uuid == database?.root?.uuid) {
            lock(context)
        } else {
            backStack.removeAt(backStack.lastIndex)
        }
    }

    fun unlocked(ref: DatabaseRef, db: Database) {
        this.ref = ref
        database = db
        backStack.clear()
        backStack.add(Screen.Databases)
        backStack.add(Screen.Group(db.root.uuid))
    }

    fun lock(context: Context) {
        database = null
        ref = null
        backStack.clear()
        backStack.add(Screen.Databases)
        SecureClipboard.clearPending(context)
    }

    fun onBackground() {
        backgroundedAt = SystemClock.elapsedRealtime()
    }

    fun onForeground(context: Context) {
        SecureClipboard.clearIfOverdue(context)
        lockIfOverdue(context)
        backgroundedAt = null
    }

    /**
     * Locks if SaveKey has been in the background for [LOCK_TIMEOUT_SECONDS]. AutoFill calls this
     * before offering logins, because the lock otherwise only happens when SaveKey is reopened.
     */
    fun lockIfOverdue(context: Context) {
        val since = backgroundedAt ?: return
        val seconds = (SystemClock.elapsedRealtime() - since) / 1000
        if (database != null && seconds >= LOCK_TIMEOUT_SECONDS) lock(context)
    }
}

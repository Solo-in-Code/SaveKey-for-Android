// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.data

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.soloincode.savekey.core.CompositeKey
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.DatabaseSettings
import io.github.soloincode.savekey.core.EntryDraft
import io.github.soloincode.savekey.core.applySettings
import io.github.soloincode.savekey.core.noteMasterKeyChanged
import java.util.UUID

/** The screens of the app. The back stack lives in [Session] so it survives screen rotation. */
sealed interface Screen {
    data object Databases : Screen
    data class Unlock(val uri: String) : Screen
    data class Group(val uuid: UUID) : Screen
    data class Entry(val uuid: UUID) : Screen

    data object Settings : Screen
    data object NewDatabase : Screen
    data object DatabaseSettings : Screen
    data object ChangeMasterKey : Screen

    /** Edits the entry [uuid], or makes a new one in [group] when [uuid] is null. */
    /** [note]: edited as a secure note (see SpecialFolder.NOTES); a new one goes in the Notes folder. */
    data class EditEntry(val uuid: UUID?, val group: UUID, val note: Boolean = false) : Screen

    /** Edits the card [uuid], or makes a new one in [group] (the Banking folder when null). */
    data class EditCard(val uuid: UUID?, val group: UUID?) : Screen

    /** The previous versions of the entry [uuid], newest first. */
    data class History(val uuid: UUID) : Screen

    /** One previous version of the entry [uuid], found by its modification time (seconds since 1970). */
    data class HistoryVersion(val uuid: UUID, val modified: Long) : Screen

    /** Edits the group [uuid] (name, icon, notes, search), or makes a new one in [parent] when [uuid] is null. */
    data class EditGroup(val uuid: UUID?, val parent: UUID) : Screen
}

/** A database just opened: what [Session] needs to show and save it. */
class Unlocked(val database: Database, val key: CompositeKey, val fileHash: ByteArray)

/**
 * The open database and its key, held only in memory. Locking drops them; the app process ending
 * drops them too, so a database is never left unlocked on disk.
 */
object Session {
    var database by mutableStateOf<Database?>(null)
        private set
    var ref by mutableStateOf<DatabaseRef?>(null)
        private set

    /** Kept while unlocked, to save changes (as the iPhone app does). */
    var key: CompositeKey? = null
        private set

    /** False if Android gave SaveKey read-only access to the file, or it was opened read-only: no editing then. */
    var isWritable by mutableStateOf(false)
        private set

    /** Unlocked with "Open read-only": nothing is saved, and changes from elsewhere are shown as they are. */
    var openedReadOnly by mutableStateOf(false)
        private set

    /** Goes up after every change, so screens showing the database draw it again. */
    var changes by mutableIntStateOf(0)
        private set

    /**
     * Edits in progress, by screen. Kept here (in memory only, wiped on lock) rather than in the
     * activity's saved state, which Android may write to disk; it survives screen rotation.
     */
    val drafts = HashMap<Screen, EntryDraft>()

    /** Changes with every unlock, so a save that finishes after locking is ignored. */
    var unlockId = 0
        private set

    val backStack = mutableStateListOf<Screen>(Screen.Databases)
    val current: Screen get() = backStack.last()

    private var backgroundedAt: Long? = null

    fun push(screen: Screen) {
        backStack.add(screen)
    }

    /** Closes the screen on top without the lock rule of [back] (editors). */
    fun pop() {
        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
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

    fun unlocked(context: Context, ref: DatabaseRef, unlocked: Unlocked, readOnly: Boolean = ref.opensReadOnly) {
        this.ref = ref
        database = unlocked.database
        key = unlocked.key
        openedReadOnly = readOnly
        isWritable = !readOnly && DatabaseStore.isWritable(ref)
        unlockId++
        changes++
        drafts.clear()
        DatabaseSaver.reset(unlocked.fileHash, unlocked.key)
        backStack.clear()
        backStack.add(Screen.Databases)
        backStack.add(Screen.Group(unlocked.database.root.uuid))
    }

    /** Call after changing the database: redraws the screens and saves the file. */
    fun commit(context: Context) {
        changes++
        if (isWritable) DatabaseSaver.save(context)
    }

    /**
     * A new master key: saved at once. The file is still read with the old key until then, so
     * changes saved elsewhere meanwhile are merged in first.
     */
    fun changeMasterKey(context: Context, newKey: CompositeKey) {
        val db = database ?: return
        key = newKey
        db.noteMasterKeyChanged()
        commit(context)
    }

    /** New encryption settings (Database settings): saved at once, which derives the key again. */
    fun updateSettings(context: Context, settings: DatabaseSettings) {
        val db = database ?: return
        db.applySettings(settings)
        commit(context)
    }

    /** The open database's entry in the list changed (e.g. its remembered key file). */
    fun updateRef(updated: DatabaseRef) {
        if (ref?.uri == updated.uri) ref = updated
    }

    /** The database changed without an edit here (merged from elsewhere): redraw, don't save. */
    fun changed() {
        changes++
    }

    /** True while SaveKey is on screen; the file is checked for changes from elsewhere only then. */
    var visible = false
        private set

    fun lock(context: Context) {
        database = null
        ref = null
        key = null
        unlockId++
        drafts.clear()
        DatabaseSaver.reset(null, null)
        TemporaryFiles.clear(context)
        backStack.clear()
        backStack.add(Screen.Databases)
        SecureClipboard.clearPending(context)
    }

    fun onBackground() {
        visible = false
        backgroundedAt = SystemClock.elapsedRealtime()
    }

    fun onForeground(context: Context) {
        SecureClipboard.clearIfOverdue(context)
        lockIfOverdue(context)
        backgroundedAt = null
        visible = true
        // Back in SaveKey: pick up what was saved elsewhere meanwhile.
        DatabaseSaver.check(context)
    }

    /**
     * Locks if SaveKey has been in the background longer than the "Lock in background after" setting
     * (0 = immediately, -1 = never). AutoFill calls this
     * before offering logins, because the lock otherwise only happens when SaveKey is reopened.
     */
    fun lockIfOverdue(context: Context) {
        val since = backgroundedAt ?: return
        val seconds = (SystemClock.elapsedRealtime() - since) / 1000
        val limit = AppSettings.lockTimeout
        if (database != null && limit >= 0 && seconds >= limit) lock(context)
    }
}

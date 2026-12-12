// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.data

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.provider.DocumentsContract
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.core.CompositeKey
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.Kdbx
import io.github.soloincode.savekey.core.KdbxException
import io.github.soloincode.savekey.core.SyncConflictCopies
import io.github.soloincode.savekey.core.adoptContent
import io.github.soloincode.savekey.core.contentFingerprint
import io.github.soloincode.savekey.core.merge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/** What the last save did; the screens show a banner for [Failed] and [Conflict]. */
sealed interface SaveState {
    data object Idle : SaveState
    data object Saving : SaveState
    class Failed(val message: String) : SaveState

    /** The file was saved elsewhere with another master key: it can't be merged. Nothing was written. */
    data object Conflict : SaveState

    /**
     * Another device or sync tool put back a version without this phone's changes, twice in a row
     * right after SaveKey saved (such as a one-way copy): saving back stopped until the user says so.
     */
    data object Overwritten : SaveState
}

/** A copy of the database that a sync tool left next to it, in a followed folder. */
data class ConflictCopy(val name: String, val uri: Uri, val modified: Long?, val canDelete: Boolean)

/**
 * Saves the open database after every change and follows changes saved elsewhere, as the iPhone
 * app does.
 *
 * - Saving: the file is read first. If another device or app changed it, that version is opened
 *   and merged in (as KeePassXC merges), then the result is written. A version with another
 *   master key can't be merged: nothing is written ([SaveState.Conflict]).
 * - Following: while a database is on screen, [check] looks at the file every few seconds (date
 *   and size first, so cloud files aren't downloaded each time) and merges changes in.
 * - The database is read into XML on the main thread, where it is edited and merged
 *   ([Kdbx.prepareSave]); only encryption runs in the background.
 * - Before writing, the current file is kept as a private backup; after writing, the file is read
 *   back and must match byte for byte, or the backup is written back.
 * - A database that follows a folder is found by its name there each time; its conflict copies
 *   (rclone, Syncthing, Dropbox, Nextcloud, InLines) are offered for merging.
 */
object DatabaseSaver {
    var state by mutableStateOf<SaveState>(SaveState.Idle)
        private set

    /** The file SaveKey opened was replaced by a new copy: choosing its folder lets SaveKey follow it. */
    var needsFolder by mutableStateOf(false)
        private set

    /** Conflict copies next to the database (writable databases that follow a folder only). */
    var conflictCopies by mutableStateOf<List<ConflictCopy>>(emptyList())
        private set

    /** The conflict copy being merged. */
    var merging by mutableStateOf<String?>(null)
        private set

    /** Why the last conflict copy couldn't be merged. */
    var mergeError by mutableStateOf<String?>(null)

    private val scope = MainScope()
    private var knownHash: ByteArray? = null

    /**
     * The master key the file on disk has. It differs from [Session.key] after "Change master key"
     * until the next save: the file must still be read with the old key to merge changes from elsewhere.
     */
    private var fileKey: CompositeKey? = null
    private var knownState: FileState? = null
    private var busy = false
    private var pending = false
    private var pendingForce = false
    private var ticks = 0

    /** When SaveKey last wrote the file (elapsed time), and how often a version without its changes came back since. */
    private var lastWrite: Long? = null
    private var overwriteStrikes = 0
    private val ignoredCopies = HashSet<String>()

    /** After unlocking (hash of the file as read) or locking (null). */
    fun reset(fileHash: ByteArray?, key: CompositeKey?) {
        knownHash = fileHash
        fileKey = key
        knownState = null
        state = SaveState.Idle
        pending = false
        pendingForce = false
        needsFolder = false
        conflictCopies = emptyList()
        merging = null
        mergeError = null
        lastWrite = null
        overwriteStrikes = 0
        ignoredCopies.clear()
    }

    /** After "Save again" in the overwrite warning: save this version again. */
    fun saveAgain(context: Context) {
        overwriteStrikes = 0
        if (state is SaveState.Overwritten) state = SaveState.Idle
        save(context)
    }

    /** The open database follows its folder now (chosen after the file was replaced). */
    fun folderChosen(context: Context) {
        needsFolder = false
        // A save that failed because the file was gone is tried again; otherwise look at the file.
        if (state is SaveState.Failed) {
            state = SaveState.Idle
            save(context)
        } else {
            check(context)
        }
    }

    // MARK: Saving

    /** Saves now, or right after the work in progress. [force] writes even over a version that can't be merged. */
    fun save(context: Context, force: Boolean = false) {
        val app = context.applicationContext
        if (busy) {
            pending = true
            pendingForce = pendingForce || force
            return
        }
        busy = true
        scope.launch {
            try {
                runSaves(app, force)
            } finally {
                busy = false
            }
        }
    }

    /** Saves until nothing is pending; the caller holds [busy]. True if the last save wrote the file. */
    private suspend fun runSaves(context: Context, force: Boolean): Boolean {
        var f = force
        var attempts = 0
        while (true) {
            pending = false
            val result = saveOnce(context, f)
            f = pendingForce
            pendingForce = false
            // The file changed again between reading and writing: go round once more.
            if (result == Result.AGAIN && attempts++ < 3) continue
            if (result != Result.DONE || !pending) return result == Result.DONE
        }
    }

    private enum class Result { DONE, AGAIN, STOPPED }

    private suspend fun saveOnce(context: Context, force: Boolean): Result {
        val db = Session.database ?: return Result.STOPPED
        val key = Session.key ?: return Result.STOPPED
        val ref = Session.ref ?: return Result.STOPPED
        val unlockId = Session.unlockId
        state = SaveState.Saving
        val uri = try {
            withContext(Dispatchers.IO) { DatabaseStore.resolve(ref) }
        } catch (e: FileProblem) {
            state = SaveState.Failed(e.describe(context))
            return Result.STOPPED
        }
        if (Session.unlockId != unlockId) return Result.STOPPED
        var expected = knownHash
        var merged = false
        if (!force) {
            val readKey = fileKey ?: key
            val look = withContext(Dispatchers.IO) { look(context, uri, expected, readKey) }
            if (Session.unlockId != unlockId) return Result.STOPPED
            when (look) {
                is Look.Unchanged -> {}
                is Look.Changed -> {
                    val summary = db.merge(look.database, preferOtherSettingsOnTie = true)
                    merged = summary.itemChanges > 0 || summary.metadataChanged
                    expected = look.hash
                    Session.changed()
                }
                Look.OtherKey -> {
                    state = SaveState.Conflict
                    return Result.STOPPED
                }
                is Look.Failed -> {
                    state = SaveState.Failed(look.message)
                    return Result.STOPPED
                }
                Look.Missing -> {
                    if (!ref.followsFolder) needsFolder = true
                    state = SaveState.Failed(FileProblem.explain(java.io.FileNotFoundException(), ref)!!.describe(context))
                    return Result.STOPPED
                }
            }
        }
        val prepared = try {
            Kdbx.prepareSave(db, key)
        } catch (e: Exception) {
            state = SaveState.Failed(e.message ?: e.javaClass.simpleName)
            return Result.STOPPED
        }
        val outcome = withContext(Dispatchers.IO) { write(context, ref, uri, prepared, expected, force) }
        if (Session.unlockId != unlockId) return Result.STOPPED
        return when (outcome) {
            is Outcome.Written -> {
                knownHash = outcome.hash
                fileKey = key
                knownState = outcome.state
                lastWrite = SystemClock.elapsedRealtime()
                needsFolder = false
                state = SaveState.Idle
                if (merged) Toasts.show(context.getString(R.string.merged_changes))
                Result.DONE
            }
            Outcome.Changed -> {
                // Changed again after it was read: the next round compares with the version merged so far.
                if (expected != null) knownHash = expected
                Result.AGAIN
            }
            is Outcome.Error -> {
                if (outcome.missing && !ref.followsFolder) needsFolder = true
                state = SaveState.Failed(outcome.message)
                Result.STOPPED
            }
        }
    }

    private sealed interface Outcome {
        class Written(val hash: ByteArray, val state: FileState?) : Outcome
        data object Changed : Outcome
        class Error(val message: String, val missing: Boolean = false) : Outcome
    }

    private fun write(context: Context, ref: DatabaseRef, uri: Uri, prepared: Kdbx.PreparedSave, expected: ByteArray?, force: Boolean): Outcome {
        val current = try {
            Files.readBytes(context, uri)
        } catch (e: Exception) {
            FileProblem.explain(e, ref)?.let { return Outcome.Error(it.describe(context), missing = true) }
            return Outcome.Error(context.getString(R.string.file_unreachable))
        } catch (_: OutOfMemoryError) {
            return Outcome.Error(context.getString(R.string.out_of_memory))
        }
        return try {
            if (!force && expected != null && !sha256(current).contentEquals(expected)) return Outcome.Changed
            val data = prepared.bytes()
            backupFile(context, uri).writeBytes(current)
            Files.write(context, uri, data)
            if (!Files.readBytes(context, uri).contentEquals(data)) {
                // Not stored as written: put the previous version back rather than leave a damaged file.
                runCatching { Files.write(context, uri, current) }
                return Outcome.Error(context.getString(R.string.save_not_verified))
            }
            Outcome.Written(sha256(data), fileState(context, uri))
        } catch (e: KdbxException) {
            Outcome.Error(e.message ?: e.javaClass.simpleName)
        } catch (_: SecurityException) {
            Outcome.Error(context.getString(R.string.save_no_permission))
        } catch (_: java.io.IOException) {
            Outcome.Error(context.getString(R.string.file_unreachable))
        } catch (_: OutOfMemoryError) {
            Outcome.Error(context.getString(R.string.out_of_memory))
        } catch (e: Exception) {
            Outcome.Error(e.message ?: e.javaClass.simpleName)
        }
    }

    // MARK: Following changes saved elsewhere

    /**
     * Looks for a version saved elsewhere and merges it in (a file SaveKey can only read is shown
     * as it is), then for conflict copies. Called every few seconds while a database is on screen,
     * and when the app returns.
     */
    fun check(context: Context) {
        val app = context.applicationContext
        val db = Session.database ?: return
        val key = Session.key ?: return
        val ref = Session.ref ?: return
        // Not while saving or merging, after a stop the user must decide on, or under an open
        // editor (its changes are merged when it saves).
        val editing = Session.current.let { it is Screen.EditEntry || it is Screen.EditCard || it is Screen.EditGroup }
        if (busy || merging != null || state is SaveState.Conflict || state is SaveState.Overwritten || editing) return
        val unlockId = Session.unlockId
        busy = true
        scope.launch {
            try {
                val uri: Uri
                val meta: FileState?
                val folder = ref.folderUri
                if (folder != null) {
                    // One look at the folder finds the file by its name, and its conflict copies.
                    val items = withContext(Dispatchers.IO) { runCatching { Folders.list(app, folder) }.getOrNull() }
                    if (Session.unlockId != unlockId) return@launch
                    // The folder or the file can't be reached right now (still syncing?): try again next time.
                    val item = items?.firstOrNull { it.name == ref.name } ?: return@launch
                    showConflictCopies(ref, items)
                    uri = item.uri
                    meta = if (item.modified != null && item.size != null) FileState(item.modified, item.size) else null
                } else {
                    uri = ref.uri
                    meta = withContext(Dispatchers.IO) { fileState(app, uri) }
                }
                // Unknown date and size: read the content only every third check.
                if (meta == null && ticks++ % 3 != 0) return@launch
                if (meta != null && meta == knownState) return@launch
                val look = withContext(Dispatchers.IO) { look(app, uri, knownHash, fileKey ?: key) }
                if (Session.unlockId != unlockId || Session.database !== db) return@launch
                when (look) {
                    is Look.Unchanged -> knownState = meta
                    is Look.Changed -> {
                        knownHash = look.hash
                        knownState = meta
                        if (Session.isWritable) {
                            db.merge(look.database, preferOtherSettingsOnTie = true)
                            Session.changed()
                            if (db.contentFingerprint().contentEquals(look.database.contentFingerprint())) {
                                overwriteStrikes = 0
                            } else {
                                // The new version lacks changes made here, so save the merged result. If
                                // that keeps happening right after SaveKey saved, something overwrites the
                                // file (such as a one-way copy): stop and warn, as on iPhone.
                                val since = lastWrite?.let { SystemClock.elapsedRealtime() - it }
                                overwriteStrikes = if (since != null && since < 120_000) overwriteStrikes + 1 else 0
                                if (overwriteStrikes >= 2) state = SaveState.Overwritten else pending = true
                            }
                        } else {
                            db.adoptContent(look.database)
                            Session.changed()
                        }
                    }
                    Look.OtherKey -> state = SaveState.Conflict
                    is Look.Failed -> {} // perhaps half-written by a sync app: try again next time
                    Look.Missing -> if (!ref.followsFolder) needsFolder = true
                }
            } finally {
                busy = false
                if (pending) save(app)
            }
        }
    }

    private sealed interface Look {
        class Unchanged(val hash: ByteArray) : Look
        class Changed(val database: Database, val hash: ByteArray) : Look
        data object OtherKey : Look
        class Failed(val message: String) : Look

        /** The file is gone (replaced, moved or renamed), or SaveKey lost its permission. */
        data object Missing : Look
    }

    /** Reads the file; if it isn't the version last read or written, opens it. */
    private fun look(context: Context, uri: Uri, expected: ByteArray?, key: CompositeKey): Look {
        return try {
            val data = Files.readBytes(context, uri)
            val hash = sha256(data)
            if (expected == null || hash.contentEquals(expected)) return Look.Unchanged(hash)
            Look.Changed(Kdbx.open(data, key), hash)
        } catch (_: KdbxException.InvalidCredentials) {
            Look.OtherKey
        } catch (e: KdbxException) {
            Look.Failed(e.message ?: e.javaClass.simpleName)
        } catch (_: java.io.FileNotFoundException) {
            Look.Missing
        } catch (_: IllegalArgumentException) {
            Look.Missing
        } catch (_: SecurityException) {
            Look.Missing
        } catch (_: java.io.IOException) {
            Look.Failed(context.getString(R.string.file_unreachable))
        } catch (_: OutOfMemoryError) {
            Look.Failed(context.getString(R.string.out_of_memory))
        }
    }

    // MARK: Conflict copies

    private fun copyId(copy: ConflictCopy) = "${copy.name}:${copy.modified ?: 0}"

    private fun showConflictCopies(ref: DatabaseRef, items: List<FolderItem>) {
        val found = if (!Session.isWritable) emptyList() else items
            .filter { SyncConflictCopies.isConflictCopy(it.name, ref.name) }
            .map { ConflictCopy(it.name, it.uri, it.modified, it.canDelete) }
            .filter { copyId(it) !in ignoredCopies }
        if (found != conflictCopies) conflictCopies = found
    }

    /** Hides a conflict copy until the database is locked. */
    fun ignore(copy: ConflictCopy) {
        ignoredCopies.add(copyId(copy))
        conflictCopies = conflictCopies - copy
    }

    /**
     * Merges a conflict copy into the database (as KeePassXC merges), saves, and only then deletes
     * the copy, when its folder's app allows it.
     */
    fun merge(context: Context, copy: ConflictCopy) {
        val app = context.applicationContext
        val db = Session.database ?: return
        val key = Session.key ?: return
        if (!Session.isWritable || merging != null) return
        val unlockId = Session.unlockId
        merging = copy.name
        scope.launch {
            try {
                while (busy) delay(100)
                if (Session.unlockId != unlockId) return@launch
                busy = true
                try {
                    val other = try {
                        withContext(Dispatchers.IO) { openCopy(app, copy, listOfNotNull(fileKey, key).distinct()) }
                    } catch (_: KdbxException.InvalidCredentials) {
                        mergeError = app.getString(R.string.merge_other_key, copy.name)
                        return@launch
                    } catch (e: KdbxException) {
                        mergeError = e.message ?: e.javaClass.simpleName
                        return@launch
                    } catch (_: OutOfMemoryError) {
                        mergeError = app.getString(R.string.out_of_memory)
                        return@launch
                    } catch (_: Exception) {
                        mergeError = app.getString(R.string.file_unreachable)
                        return@launch
                    }
                    if (Session.unlockId != unlockId || Session.database !== db) return@launch
                    db.merge(other)
                    Session.changed()
                    // Keep the copy until the merged database is safely saved.
                    if (!runSaves(app, false) || Session.unlockId != unlockId) return@launch
                    val deleted = copy.canDelete && withContext(Dispatchers.IO) { Folders.delete(app, copy.uri) }
                    ignoredCopies.add(copyId(copy))
                    conflictCopies = conflictCopies - copy
                    Toasts.show(app.getString(if (deleted) R.string.merged_copy_deleted else R.string.merged_copy_delete_yourself, copy.name))
                } finally {
                    busy = false
                    if (pending) save(app)
                }
            } finally {
                merging = null
            }
        }
    }

    /** Opens a conflict copy with the database's key (the old one too, right after "Change master key"). */
    private fun openCopy(context: Context, copy: ConflictCopy, keys: List<CompositeKey>): Database {
        val data = Files.readBytes(context, copy.uri)
        for (k in keys) {
            try {
                return Kdbx.open(data, k)
            } catch (_: KdbxException.InvalidCredentials) {
            }
        }
        throw KdbxException.InvalidCredentials
    }

    /** The file's date and size, if its provider tells them. */
    private data class FileState(val modified: Long, val size: Long)

    private fun fileState(context: Context, uri: Uri): FileState? = try {
        context.contentResolver.query(
            uri,
            arrayOf(DocumentsContract.Document.COLUMN_LAST_MODIFIED, DocumentsContract.Document.COLUMN_SIZE),
            null,
            null,
            null,
        )?.use { c ->
            if (c.moveToFirst() && !c.isNull(0) && !c.isNull(1)) FileState(c.getLong(0), c.getLong(1)).takeIf { it.modified > 0 } else null
        }
    } catch (_: Exception) {
        null
    }

    /**
     * The version of the file before the last save, in SaveKey's private storage (not backed up,
     * still encrypted). One per database.
     */
    fun backupFile(context: Context, uri: Uri): File {
        val dir = File(context.noBackupFilesDir, "backups").apply { mkdirs() }
        return File(dir, sha256(uri.toString().toByteArray()).joinToString("") { "%02x".format(it) }.take(24) + ".kdbx")
    }

    fun sha256(data: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(data)
}

// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.core.CompositeKey
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.Kdbx
import io.github.soloincode.savekey.core.KdbxException
import io.github.soloincode.savekey.core.adoptContent
import io.github.soloincode.savekey.core.contentFingerprint
import io.github.soloincode.savekey.core.merge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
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
}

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
 */
object DatabaseSaver {
    var state by mutableStateOf<SaveState>(SaveState.Idle)
        private set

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

    /** After unlocking (hash of the file as read) or locking (null). */
    fun reset(fileHash: ByteArray?, key: CompositeKey?) {
        knownHash = fileHash
        fileKey = key
        knownState = null
        state = SaveState.Idle
        pending = false
        pendingForce = false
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
            var f = force
            var attempts = 0
            try {
                while (true) {
                    pending = false
                    val result = saveOnce(app, f)
                    f = pendingForce
                    pendingForce = false
                    // The file changed again between reading and writing: go round once more.
                    if (result == Result.AGAIN && attempts++ < 3) continue
                    if (result != Result.DONE || !pending) break
                }
            } finally {
                busy = false
            }
        }
    }

    private enum class Result { DONE, AGAIN, STOPPED }

    private suspend fun saveOnce(context: Context, force: Boolean): Result {
        val db = Session.database ?: return Result.STOPPED
        val key = Session.key ?: return Result.STOPPED
        val ref = Session.ref ?: return Result.STOPPED
        val unlockId = Session.unlockId
        state = SaveState.Saving
        var expected = knownHash
        var merged = false
        if (!force) {
            val readKey = fileKey ?: key
            val look = withContext(Dispatchers.IO) { look(context, ref.uri, expected, readKey) }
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
            }
        }
        val prepared = try {
            Kdbx.prepareSave(db, key)
        } catch (e: Exception) {
            state = SaveState.Failed(e.message ?: e.javaClass.simpleName)
            return Result.STOPPED
        }
        val outcome = withContext(Dispatchers.IO) { write(context, ref.uri, prepared, expected, force) }
        if (Session.unlockId != unlockId) return Result.STOPPED
        return when (outcome) {
            is Outcome.Written -> {
                knownHash = outcome.hash
                fileKey = key
                knownState = outcome.state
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
                state = SaveState.Failed(outcome.message)
                Result.STOPPED
            }
        }
    }

    private sealed interface Outcome {
        class Written(val hash: ByteArray, val state: FileState?) : Outcome
        data object Changed : Outcome
        class Error(val message: String) : Outcome
    }

    private fun write(context: Context, uri: Uri, prepared: Kdbx.PreparedSave, expected: ByteArray?, force: Boolean): Outcome {
        return try {
            val current = Files.readBytes(context, uri)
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
     * as it is). Called every few seconds while a database is on screen, and when the app returns.
     */
    fun check(context: Context) {
        val app = context.applicationContext
        val db = Session.database ?: return
        val key = Session.key ?: return
        val ref = Session.ref ?: return
        // Not while saving, after a stop the user must decide on, or under an open editor (its
        // changes are merged when it saves).
        if (busy || state is SaveState.Conflict || Session.current is Screen.EditEntry) return
        val unlockId = Session.unlockId
        busy = true
        scope.launch {
            try {
                val meta = withContext(Dispatchers.IO) { fileState(app, ref.uri) }
                // Unknown date and size: read the content only every third check.
                if (meta == null && ticks++ % 3 != 0) return@launch
                if (meta != null && meta == knownState) return@launch
                val look = withContext(Dispatchers.IO) { look(app, ref.uri, knownHash, fileKey ?: key) }
                if (Session.unlockId != unlockId || Session.database !== db) return@launch
                when (look) {
                    is Look.Unchanged -> knownState = meta
                    is Look.Changed -> {
                        if (Session.isWritable) {
                            db.merge(look.database, preferOtherSettingsOnTie = true)
                            // This copy has changes the file lacks: save them.
                            if (!db.contentFingerprint().contentEquals(look.database.contentFingerprint())) pending = true
                        } else {
                            db.adoptContent(look.database)
                        }
                        knownHash = look.hash
                        knownState = meta
                        Session.changed()
                    }
                    Look.OtherKey -> state = SaveState.Conflict
                    is Look.Failed -> {} // perhaps half-written by a sync app: try again next time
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
        } catch (_: SecurityException) {
            Look.Failed(context.getString(R.string.file_unreachable))
        } catch (_: java.io.IOException) {
            Look.Failed(context.getString(R.string.file_unreachable))
        } catch (_: OutOfMemoryError) {
            Look.Failed(context.getString(R.string.out_of_memory))
        }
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

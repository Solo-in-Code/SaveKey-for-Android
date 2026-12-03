// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.data

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.core.Kdbx
import io.github.soloincode.savekey.core.KdbxException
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

    /** The file was changed elsewhere since SaveKey read it. Nothing was written. */
    data object Conflict : SaveState
}

/**
 * Saves the open database to its file after every change, as the iPhone app does.
 *
 * Safety, in order:
 * 1. The database is read into XML on the main thread, where it is edited ([Kdbx.prepareSave]);
 *    only encryption runs in the background, so a save never sees a half-made change.
 * 2. Before writing, the file is read again. If it isn't the version SaveKey last read or wrote
 *    (another device or app changed it), nothing is written: [SaveState.Conflict]. Merging those
 *    changes comes in a later version.
 * 3. The current file is kept as a backup copy in SaveKey's private storage.
 * 4. After writing, the file is read back and must match byte for byte; if not, the backup is
 *    written back and the save reports an error.
 */
object DatabaseSaver {
    var state by mutableStateOf<SaveState>(SaveState.Idle)
        private set

    private val scope = MainScope()
    private var knownHash: ByteArray? = null
    private var running = false
    private var pending = false
    private var pendingForce = false

    /** After unlocking (hash of the file as read) or locking (null). */
    fun reset(fileHash: ByteArray?) {
        knownHash = fileHash
        state = SaveState.Idle
        pending = false
        pendingForce = false
    }

    /** Saves now, or right after the save in progress. [force] writes even if the file changed elsewhere. */
    fun save(context: Context, force: Boolean = false) {
        val app = context.applicationContext
        if (running) {
            pending = true
            pendingForce = pendingForce || force
            return
        }
        running = true
        scope.launch {
            var f = force
            try {
                while (true) {
                    pending = false
                    val ok = saveOnce(app, f)
                    f = pendingForce
                    pendingForce = false
                    if (!ok || !pending) break
                }
            } finally {
                running = false
            }
        }
    }

    private sealed interface Outcome {
        class Written(val hash: ByteArray) : Outcome
        data object Changed : Outcome
        class Error(val message: String) : Outcome
    }

    private suspend fun saveOnce(context: Context, force: Boolean): Boolean {
        val db = Session.database ?: return false
        val key = Session.key ?: return false
        val ref = Session.ref ?: return false
        val unlockId = Session.unlockId
        val expected = knownHash
        state = SaveState.Saving
        val prepared = try {
            Kdbx.prepareSave(db, key)
        } catch (e: Exception) {
            state = SaveState.Failed(e.message ?: e.javaClass.simpleName)
            return false
        }
        val outcome = withContext(Dispatchers.IO) { write(context, ref.uri, prepared, expected, force) }
        // Locked, or another database opened, while saving: that result is no longer shown.
        if (Session.unlockId != unlockId) return false
        return when (outcome) {
            is Outcome.Written -> {
                knownHash = outcome.hash
                state = SaveState.Idle
                true
            }
            Outcome.Changed -> {
                state = SaveState.Conflict
                false
            }
            is Outcome.Error -> {
                state = SaveState.Failed(outcome.message)
                false
            }
        }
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
            Outcome.Written(sha256(data))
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

    /**
     * After a conflict: opens the file as it is now, in place of this device's version (whose
     * unsaved changes are dropped). Returns an error message, or null.
     */
    suspend fun reload(context: Context): String? {
        val key = Session.key ?: return null
        val ref = Session.ref ?: return null
        val unlockId = Session.unlockId
        return try {
            val (db, hash) = withContext(Dispatchers.IO) {
                val data = Files.readBytes(context, ref.uri)
                Kdbx.open(data, key) to sha256(data)
            }
            if (Session.unlockId == unlockId) Session.reloaded(db, hash)
            null
        } catch (_: KdbxException.InvalidCredentials) {
            context.getString(R.string.reload_other_key)
        } catch (e: KdbxException) {
            e.message
        } catch (_: java.io.IOException) {
            context.getString(R.string.file_unreachable)
        } catch (_: SecurityException) {
            context.getString(R.string.file_unreachable)
        }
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

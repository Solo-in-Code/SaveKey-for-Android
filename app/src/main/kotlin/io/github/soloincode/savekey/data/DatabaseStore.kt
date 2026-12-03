// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.mutableStateListOf
import io.github.soloincode.savekey.core.Kdbx
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** A database the user opened before, and the key file to use with it, if remembered. */
data class DatabaseRef(
    val uri: Uri,
    val name: String,
    val keyFileUri: Uri? = null,
    val keyFileName: String? = null,
    /** When it was last unlocked (milliseconds since 1970), for "2 hours ago". */
    val lastOpened: Long? = null,
) {
    /** The name shown in lists: the file name without ".kdbx". */
    val displayName: String get() = name.removeSuffix(".kdbx").removeSuffix(".KDBX").ifEmpty { name }
}

/**
 * The list of databases on the start screen. Files are reached through Android's file picker
 * (Storage Access Framework), so SaveKey keeps a lasting permission for each one it remembers.
 */
object DatabaseStore {
    private const val PREFS = "databases"
    private const val KEY = "list"

    private lateinit var app: Context

    /** Observed by the start screen. */
    val databases = mutableStateListOf<DatabaseRef>()

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        databases.clear()
        databases.addAll(load())
    }

    fun find(uri: String): DatabaseRef? = databases.firstOrNull { it.uri.toString() == uri }

    /** Adds a file chosen in the file picker. Returns null when it is not a KeePass database. */
    suspend fun add(uri: Uri): DatabaseRef? {
        val name = withContext(Dispatchers.IO) {
            Files.takePermission(app, uri)
            val head = try {
                Files.readHead(app, uri, 12)
            } catch (_: Exception) {
                null
            }
            if (head == null || !Kdbx.isKeePassFile(head)) {
                Files.releasePermission(app, uri)
                null
            } else {
                Files.displayName(app, uri)
            }
        } ?: return null
        find(uri.toString())?.let { return it }
        val ref = DatabaseRef(uri, name)
        databases.add(0, ref)
        persist()
        return ref
    }

    fun remove(ref: DatabaseRef) {
        databases.removeAll { it.uri == ref.uri }
        BiometricKeys.delete(app, ref.uri.toString())
        Files.releasePermission(app, ref.uri)
        ref.keyFileUri?.let { k -> if (databases.none { it.keyFileUri == k }) Files.releasePermission(app, k) }
        persist()
    }

    /** Remembers (or forgets, with null) the key file used for [ref]. */
    fun setKeyFile(ref: DatabaseRef, keyFile: Uri?): DatabaseRef {
        val old = ref.keyFileUri
        if (keyFile != null) Files.takePermission(app, keyFile)
        val updated = ref.copy(keyFileUri = keyFile, keyFileName = keyFile?.let { Files.displayName(app, it) })
        val i = databases.indexOfFirst { it.uri == ref.uri }
        if (i >= 0) databases[i] = updated
        if (old != null && old != keyFile && databases.none { it.keyFileUri == old }) Files.releasePermission(app, old)
        persist()
        return updated
    }

    /** Records that [ref] was just unlocked and moves it to the top of the list. */
    fun touch(ref: DatabaseRef): DatabaseRef {
        val updated = ref.copy(lastOpened = System.currentTimeMillis())
        val i = databases.indexOfFirst { it.uri == ref.uri }
        if (i >= 0) databases.removeAt(i)
        databases.add(0, updated)
        persist()
        return updated
    }

    private fun load(): List<DatabaseRef> {
        val json = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                DatabaseRef(
                    uri = Uri.parse(o.getString("uri")),
                    name = o.optString("name"),
                    keyFileUri = o.optString("keyFile").takeIf { it.isNotEmpty() }?.let(Uri::parse),
                    keyFileName = o.optString("keyFileName").takeIf { it.isNotEmpty() },
                    lastOpened = o.optLong("lastOpened", 0L).takeIf { it > 0L },
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun persist() {
        val arr = JSONArray()
        for (d in databases) {
            arr.put(
                JSONObject()
                    .put("uri", d.uri.toString())
                    .put("name", d.name)
                    .put("keyFile", d.keyFileUri?.toString() ?: "")
                    .put("keyFileName", d.keyFileName ?: "")
                    .put("lastOpened", d.lastOpened ?: 0L),
            )
        }
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }
}

/** Small helpers around Android's content URIs. */
object Files {
    fun readBytes(context: Context, uri: Uri): ByteArray =
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw java.io.IOException("cannot open $uri")

    fun readHead(context: Context, uri: Uri, count: Int): ByteArray =
        context.contentResolver.openInputStream(uri)?.use { input ->
            val buf = ByteArray(count)
            var n = 0
            while (n < count) {
                val r = input.read(buf, n, count - n)
                if (r < 0) break
                n += r
            }
            buf.copyOf(n)
        } ?: throw java.io.IOException("cannot open $uri")

    /**
     * Replaces the file's content. Mode "wt" truncates: with plain "w" some providers keep the old
     * end of a longer file. The caller reads the file back to check it.
     */
    fun write(context: Context, uri: Uri, data: ByteArray) {
        val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw java.io.IOException("cannot write $uri")
        out.use {
            it.write(data)
            it.flush()
        }
    }

    /** True if SaveKey kept permission to write the file (asked for when the database was added). */
    fun isWritable(context: Context, uri: Uri): Boolean =
        context.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isWritePermission }

    fun displayName(context: Context, uri: Uri): String {
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val name = c.getString(0)
                    if (!name.isNullOrBlank()) return name
                }
            }
        } catch (_: Exception) {
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: uri.toString()
    }

    /** Keeps access after restarts. Asks for read and write (needed once editing arrives), else read only. */
    fun takePermission(context: Context, uri: Uri) {
        val cr = context.contentResolver
        try {
            cr.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        } catch (_: SecurityException) {
            try {
                cr.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
                // The provider gives no lasting access; the file works until the app restarts.
            }
        }
    }

    fun releasePermission(context: Context, uri: Uri) {
        val cr = context.contentResolver
        for (flags in listOf(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )) {
            try {
                cr.releasePersistableUriPermission(uri, flags)
                return
            } catch (_: SecurityException) {
            }
        }
    }
}

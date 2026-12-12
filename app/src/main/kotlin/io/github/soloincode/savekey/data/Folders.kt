// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import io.github.soloincode.savekey.R

/** A file in a folder chosen with "Open from a synced folder" or "Follow in folder…". */
data class FolderItem(
    val name: String,
    val uri: Uri,
    /** Date and size, if the folder's app tells them (milliseconds since 1970, bytes). */
    val modified: Long?,
    val size: Long?,
    val canDelete: Boolean,
)

/**
 * Folders chosen in Android's folder picker (document trees). SaveKey keeps a lasting permission
 * for each folder it follows, and finds database files in it by name.
 */
object Folders {
    /** The files (not subfolders) directly in [tree]. Blocks; throws when the folder can't be read. */
    fun list(context: Context, tree: Uri): List<FolderItem> {
        val parent = DocumentsContract.getTreeDocumentId(tree)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
        val columns = arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_LAST_MODIFIED, Document.COLUMN_SIZE, Document.COLUMN_FLAGS,
        )
        val cursor = context.contentResolver.query(children, columns, null, null, null)
            ?: throw java.io.IOException("cannot list $tree")
        return cursor.use { c ->
            buildList {
                while (c.moveToNext()) {
                    if (c.getString(2) == Document.MIME_TYPE_DIR) continue
                    val name = c.getString(1) ?: continue
                    add(
                        FolderItem(
                            name = name,
                            uri = DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)),
                            modified = if (c.isNull(3)) null else c.getLong(3).takeIf { it > 0 },
                            size = if (c.isNull(4)) null else c.getLong(4),
                            canDelete = !c.isNull(5) && (c.getInt(5) and Document.FLAG_SUPPORTS_DELETE) != 0,
                        ),
                    )
                }
            }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        }
    }

    /** The folder's name, as its app shows it. */
    fun name(context: Context, tree: Uri): String {
        val doc = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        return Files.displayName(context, doc)
    }

    /** Deletes a file in a followed folder. False if its app doesn't allow it. */
    fun delete(context: Context, uri: Uri): Boolean = try {
        DocumentsContract.deleteDocument(context.contentResolver, uri)
    } catch (_: Exception) {
        false
    }
}

/** Why a database's file can't be found; choosing its folder (again) fixes it, as on iPhone. */
sealed class FileProblem : Exception() {
    /** The file SaveKey opened was replaced by a new copy, moved or renamed. */
    class Replaced(val file: String) : FileProblem()

    /** The followed folder no longer has a file with that name. */
    class NotInFolder(val file: String, val folder: String) : FileProblem()

    /** The followed folder can't be reached. */
    class FolderUnavailable(val folder: String) : FileProblem()

    fun describe(context: Context): String = when (this) {
        is Replaced -> context.getString(R.string.file_replaced_error, file)
        is NotInFolder -> context.getString(R.string.not_in_folder_error, file, folder)
        is FolderUnavailable -> context.getString(R.string.folder_unavailable_error, folder)
    }

    companion object {
        /** A read or write of the database's file that failed because the file is gone, or null. */
        fun explain(e: Exception, ref: DatabaseRef): FileProblem? {
            val missing = e is java.io.FileNotFoundException || e is IllegalArgumentException || e is SecurityException
            if (!missing) return null
            return if (ref.followsFolder) NotInFolder(ref.name, ref.folderName ?: "") else Replaced(ref.name)
        }
    }
}

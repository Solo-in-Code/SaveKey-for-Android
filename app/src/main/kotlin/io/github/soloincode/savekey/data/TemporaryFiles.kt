// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.data

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID

/**
 * Decrypted copies of attachments, for opening or sharing them with another app (as the iPhone
 * app does). They live in SaveKey's cache and are deleted when the database locks and when SaveKey
 * starts. "Save to…" writes straight to the chosen place without a copy here.
 */
object TemporaryFiles {
    private const val DIR = "attachments"

    /** Writes [data] as [name] and returns a content:// address other apps can be allowed to read. */
    fun write(context: Context, name: String, data: ByteArray): Uri {
        val folder = File(File(context.cacheDir, DIR), UUID.randomUUID().toString()).apply { mkdirs() }
        val file = File(folder, safeName(name))
        file.writeBytes(data)
        return FileProvider.getUriForFile(context, context.packageName + ".files", file)
    }

    fun clear(context: Context) {
        File(context.cacheDir, DIR).deleteRecursively()
    }

    /** A file name without folders or characters file systems refuse. */
    fun safeName(name: String): String =
        name.replace(Regex("[/\\\\:*?\"<>|\\u0000-\\u001f]"), "_").trimStart('.').ifBlank { "attachment" }.take(120)
}

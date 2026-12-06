// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.text.format.Formatter
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.core.Attachment
import io.github.soloincode.savekey.data.TemporaryFiles
import io.github.soloincode.savekey.data.Toasts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The entry's attachments; tap one for Open, Share or Save to…, as on iPhone. */
@Composable
fun AttachmentList(attachments: List<Attachment>) {
    val context = LocalContext.current
    val c = SK.colors
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf<Attachment?>(null) }
    val saveTo = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val a = saving ?: return@rememberLauncherForActivityResult
        saving = null
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(a.data) } != null }.getOrDefault(false)
            }
            Toasts.show(context.getString(if (ok) R.string.attachment_saved else R.string.attachment_not_saved, a.name))
        }
    }

    attachments.forEachIndexed { i, a ->
        var menu by remember { mutableStateOf(false) }
        Box {
            GroupedRow(i, attachments.size, onClick = { menu = true }, dividerStart = 52.dp) {
                Icon(painterResource(R.drawable.ms_description_outline), contentDescription = null, tint = c.secondaryText, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(a.name, fontSize = 17.sp, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(Formatter.formatShortFileSize(context, a.data.size.toLong()), fontSize = 12.sp, color = c.secondaryText)
                }
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.open)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ms_description_outline), contentDescription = null) },
                    onClick = {
                        menu = false
                        openAttachment(context, a)
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.share)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ms_ios_share), contentDescription = null) },
                    onClick = {
                        menu = false
                        shareAttachment(context, a)
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.save_to)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ms_folder_outline), contentDescription = null) },
                    onClick = {
                        menu = false
                        saving = a
                        saveTo.launch(TemporaryFiles.safeName(a.name))
                    },
                )
            }
        }
    }
}

private fun mimeType(name: String): String {
    val ext = name.substringAfterLast('.', "").lowercase()
    return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
}

internal fun openAttachment(context: Context, a: Attachment) {
    val uri = TemporaryFiles.write(context, a.name, a.data)
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, mimeType(a.name))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toasts.show(context.getString(R.string.no_app_opens, a.name))
    }
}

private fun shareAttachment(context: Context, a: Attachment) {
    val uri = TemporaryFiles.write(context, a.name, a.data)
    val intent = Intent(Intent.ACTION_SEND)
        .setType(mimeType(a.name))
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    intent.clipData = ClipData.newRawUri(a.name, uri)
    context.startActivity(Intent.createChooser(intent, a.name))
}

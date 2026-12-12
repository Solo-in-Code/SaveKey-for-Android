// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import android.content.Context
import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.core.SyncConflictCopies
import io.github.soloincode.savekey.data.DatabaseRef
import io.github.soloincode.savekey.data.DatabaseSaver
import io.github.soloincode.savekey.data.DatabaseStore
import io.github.soloincode.savekey.data.Files
import io.github.soloincode.savekey.data.FolderItem
import io.github.soloincode.savekey.data.Folders
import io.github.soloincode.savekey.data.Session
import io.github.soloincode.savekey.data.Toasts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A folder chosen for opening a database by name; [following] is the database that will follow the chosen file, or null to add one. */
class FolderChoice(val folder: Uri, val folderName: String, val items: List<FolderItem>, val following: DatabaseRef?)

/**
 * "Open from a synced folder" (with null) and "Follow in folder…" (with the database), as on iPhone:
 * Android's folder picker, then the databases in that folder. A database followed in a folder is
 * found by its name there, so it keeps working when a sync tool replaces the file.
 *
 * [onAdded] gets a database just added from a folder; [onFollowed] one that follows a folder now.
 */
@Composable
fun rememberFolderFlow(
    onAdded: (DatabaseRef) -> Unit = {},
    onFollowed: (DatabaseRef) -> Unit = {},
): (DatabaseRef?) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var following by remember { mutableStateOf<DatabaseRef?>(null) }
    var choice by remember { mutableStateOf<FolderChoice?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) {
            Files.takePermission(context, tree)
            scope.launch {
                val ref = following
                val listed = withContext(Dispatchers.IO) { runCatching { Folders.name(context, tree) to Folders.list(context, tree) } }
                val (name, items) = listed.getOrElse {
                    DatabaseStore.releaseFolderIfUnused(tree)
                    Toasts.show(context.getString(R.string.file_unreachable))
                    return@launch
                }
                if (ref != null && items.any { it.name == ref.name }) {
                    onFollowed(follow(context, ref, tree, name, ref.name))
                } else {
                    choice = FolderChoice(tree, name, items, ref)
                }
            }
        }
    }

    choice?.let { ch ->
        FolderDatabasePicker(
            ch,
            onDismiss = {
                choice = null
                DatabaseStore.releaseFolderIfUnused(ch.folder)
            },
            onPick = { item ->
                choice = null
                val ref = ch.following
                if (ref != null) {
                    onFollowed(follow(context, ref, ch.folder, ch.folderName, item.name))
                } else {
                    scope.launch {
                        val added = DatabaseStore.add(ch.folder, ch.folderName, item)
                        if (added == null) {
                            DatabaseStore.releaseFolderIfUnused(ch.folder)
                            Toasts.show(context.getString(R.string.not_a_keepass_file))
                        } else {
                            onAdded(added)
                        }
                    }
                }
            },
        )
    }

    return { ref ->
        following = ref
        picker.launch(null)
    }
}

/** Makes [ref] follow [fileName] in [folder]; the open database too, if it is that one. */
private fun follow(context: Context, ref: DatabaseRef, folder: Uri, folderName: String, fileName: String): DatabaseRef {
    val updated = DatabaseStore.follow(ref, folder, folderName, fileName)
    if (Session.ref?.uri == updated.uri) {
        Session.updateRef(updated)
        DatabaseSaver.folderChosen(context)
    }
    Toasts.show(context.getString(R.string.now_follows, fileName, folderName))
    return updated
}

/** Lists the KeePass databases in a folder so one can be opened, or followed, by its name. */
@Composable
private fun FolderDatabasePicker(choice: FolderChoice, onDismiss: () -> Unit, onPick: (FolderItem) -> Unit) {
    val c = SK.colors
    val context = LocalContext.current
    var showAll by remember { mutableStateOf(false) }
    val databases = remember(choice) { choice.items.filter { it.name.endsWith(".kdbx", ignoreCase = true) } }
    val listed = if (showAll) choice.items else databases
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            containerColor = c.background,
            topBar = {
                InlineTitleBar(
                    stringResource(R.string.choose_database),
                    navigation = { GlassButton(R.drawable.ms_close, stringResource(R.string.cancel), onDismiss) },
                )
            },
        ) { padding ->
            LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                item { SectionHeader(choice.folderName) }
                if (listed.isEmpty()) {
                    item {
                        GroupedRow(0, 1) { Text(stringResource(R.string.no_databases_in_folder), fontSize = 17.sp, color = c.secondaryText) }
                    }
                }
                itemsIndexed(listed, key = { _, item -> item.uri.toString() }) { i, item ->
                    val isCopy = choice.items.any { SyncConflictCopies.isConflictCopy(item.name, it.name) }
                    GroupedRow(i, listed.size, onClick = { onPick(item) }, dividerStart = 66.dp) {
                        SymbolTile(
                            if (isCopy) R.drawable.ms_content_copy_outline else R.drawable.ms_database,
                            size = 36.dp, tile = c.iconTile, symbol = c.iconSymbol, corner = 9.dp,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.name, fontSize = 17.sp, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val details = listOfNotNull(
                                if (isCopy) stringResource(R.string.conflict_copy) else null,
                                item.modified?.let {
                                    DateUtils.formatDateTime(
                                        context, it,
                                        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
                                    )
                                },
                            )
                            if (details.isNotEmpty()) {
                                Text(details.joinToString(" · "), fontSize = 12.sp, color = c.secondaryText, maxLines = 1)
                            }
                        }
                    }
                }
                item { SectionFooter(stringResource(R.string.folder_picker_footer)) }
                if (!showAll && databases.size != choice.items.size) {
                    item { Spacer(Modifier.height(24.dp)) }
                    item {
                        GroupedRow(0, 1, onClick = { showAll = true }) {
                            Text(stringResource(R.string.show_all_files), fontSize = 17.sp, color = c.accent)
                        }
                    }
                }
                item { Spacer(Modifier.height(40.dp)) }
            }
        }
    }
}

/**
 * Notices about the open database's file, at the top of its main group: the file was replaced by
 * a sync tool, or conflict copies to merge (as on iPhone).
 */
@Composable
fun SyncBanners() {
    val context = LocalContext.current
    val c = SK.colors
    val chooseFolder = rememberFolderFlow()
    Column {
        if (DatabaseSaver.needsFolder) {
            Spacer(Modifier.height(12.dp))
            GroupedRow(0, 2) {
                Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.ms_sync), contentDescription = null, tint = c.accent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.file_replaced_title), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.text)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(R.string.file_replaced_text), fontSize = 14.sp, color = c.secondaryText)
                }
            }
            GroupedRow(1, 2, onClick = { Session.ref?.let { chooseFolder(it) } }) {
                Icon(painterResource(R.drawable.ms_folder_outline), contentDescription = null, tint = c.accent, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.choose_folder), fontSize = 17.sp, color = c.accent)
            }
        }
        for (copy in DatabaseSaver.conflictCopies) {
            val mergingThis = DatabaseSaver.merging == copy.name
            val rows = if (mergingThis) 2 else 3
            Spacer(Modifier.height(12.dp))
            GroupedRow(0, rows) {
                Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.ms_content_copy_outline), contentDescription = null, tint = c.accent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.conflict_copy_found), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.text)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(copy.name, fontSize = 13.sp, fontFamily = FontFamily.Monospace, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(R.string.conflict_copy_text), fontSize = 14.sp, color = c.secondaryText)
                }
            }
            if (mergingThis) {
                GroupedRow(1, 2) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = c.secondaryText)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.merging), fontSize = 17.sp, color = c.secondaryText)
                }
            } else {
                val canMerge = DatabaseSaver.merging == null
                GroupedRow(1, 3, onClick = if (canMerge) ({ DatabaseSaver.merge(context, copy) }) else null) {
                    Icon(painterResource(R.drawable.ms_merge), contentDescription = null, tint = if (canMerge) c.accent else c.tertiaryText, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.merge), fontSize = 17.sp, color = if (canMerge) c.accent else c.tertiaryText)
                }
                GroupedRow(2, 3, onClick = { DatabaseSaver.ignore(copy) }) {
                    Icon(painterResource(R.drawable.ms_visibility_off_outline), contentDescription = null, tint = c.accent, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.ignore_for_now), fontSize = 17.sp, color = c.accent)
                }
            }
        }
    }
    DatabaseSaver.mergeError?.let { message ->
        AlertDialog(
            onDismissRequest = { DatabaseSaver.mergeError = null },
            title = { Text(stringResource(R.string.merge_failed_title)) },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { DatabaseSaver.mergeError = null }) { Text(stringResource(R.string.ok), color = c.accent) } },
        )
    }
}

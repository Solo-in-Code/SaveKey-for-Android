// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.soloincode.savekey.BuildConfig
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.data.BiometricKeys
import io.github.soloincode.savekey.data.ClipboardLog
import io.github.soloincode.savekey.data.DatabaseRef
import io.github.soloincode.savekey.data.DatabaseStore
import io.github.soloincode.savekey.data.Screen
import io.github.soloincode.savekey.data.Session
import io.github.soloincode.savekey.data.Toasts
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatabasesScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val c = SK.colors
    var toRemove by remember { mutableStateOf<DatabaseRef?>(null) }
    var generator by remember { mutableStateOf(false) }
    var addMenu by remember { mutableStateOf(false) }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val ref = DatabaseStore.add(uri)
                if (ref == null) {
                    Toasts.show(context.getString(R.string.not_a_keepass_file))
                } else {
                    Session.push(Screen.Unlock(ref.uri.toString()))
                }
            }
        }
    }
    // KeePass files have no standard type, so every file is offered and checked after.
    val openDatabase = { picker.launch(arrayOf("*/*")) }
    // "Open from a synced folder" (null) and "Follow in folder…" (a database), as on iPhone.
    val folderFlow = rememberFolderFlow(onAdded = { Session.push(Screen.Unlock(it.uri.toString())) })
    val openFromFolder = { folderFlow(null) }

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        containerColor = c.background,
        topBar = {
            // As on iPhone: settings on the left; the generator and "open" on the right.
            LargeTitleBar(
                stringResource(R.string.databases),
                scroll,
                navigation = { GlassButton(R.drawable.ms_settings, stringResource(R.string.settings)) { Session.push(Screen.Settings) } },
                actions = {
                    GlassButton(R.drawable.ms_dice, stringResource(R.string.password_generator)) { generator = true }
                    // As on iPhone: open a database, or make a new one.
                    Box {
                        GlassButton(R.drawable.ms_add, stringResource(R.string.add)) { addMenu = true }
                        DropdownMenu(expanded = addMenu, onDismissRequest = { addMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.open_existing_database)) },
                                leadingIcon = { Icon(painterResource(R.drawable.ms_description_outline), contentDescription = null) },
                                onClick = {
                                    addMenu = false
                                    openDatabase()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.open_from_synced_folder)) },
                                leadingIcon = { Icon(painterResource(R.drawable.ms_folder_managed_outline), contentDescription = null) },
                                onClick = {
                                    addMenu = false
                                    openFromFolder()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.new_database)) },
                                leadingIcon = { Icon(painterResource(R.drawable.ms_database), contentDescription = null) },
                                onClick = {
                                    addMenu = false
                                    Session.push(Screen.NewDatabase)
                                },
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        val list = DatabaseStore.databases
        if (list.isEmpty()) {
            EmptyDatabases(Modifier.padding(padding), openDatabase, openFromFolder) { Session.push(Screen.NewDatabase) }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                item { Spacer(Modifier.height(16.dp)) }
                itemsIndexed(list, key = { _, ref -> ref.uri.toString() }) { i, ref ->
                    DatabaseRow(
                        ref = ref,
                        index = i,
                        count = list.size,
                        onOpen = { Session.push(Screen.Unlock(ref.uri.toString())) },
                        onFollow = { folderFlow(ref) },
                        onRemove = { toRemove = ref },
                    )
                }
                item { SectionFooter(stringResource(R.string.databases_footer)) }
                item { SectionFooter(stringResource(R.string.databases_footer_follow)) }
                if (BuildConfig.DEBUG) item { ClipboardTestLog() }
                item { Spacer(Modifier.height(32.dp)) }
            }
        }
    }

    if (generator) GeneratorDialog(onDismiss = { generator = false })
    toRemove?.let { ref ->
        AlertDialog(
            onDismissRequest = { toRemove = null },
            title = { Text(stringResource(R.string.remove_from_list_question)) },
            text = { Text(stringResource(R.string.remove_from_list_text, ref.name)) },
            confirmButton = {
                TextButton(onClick = {
                    DatabaseStore.remove(ref)
                    toRemove = null
                }) { Text(stringResource(R.string.remove), color = c.red) }
            },
            dismissButton = { TextButton(onClick = { toRemove = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** Test builds only: the clipboard steps recorded by [ClipboardLog], to find out why a phone doesn't clear. */
@Composable
private fun ClipboardTestLog() {
    val context = LocalContext.current
    val c = SK.colors
    val lines = ClipboardLog.lines
    // One lazy-list item: its rows must be stacked in a Column, not drawn on top of each other.
    Column {
        SectionHeader("Clipboard test log (test builds only)")
        if (lines.isEmpty()) {
            GroupedRow(0, 1) { Text("Copy a password, wait, then come back here.", fontSize = 13.sp, color = c.secondaryText) }
        } else {
            lines.forEachIndexed { i, line ->
                GroupedRow(i, lines.size + 1) {
                    Text(line, fontSize = 12.sp, color = c.text, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                }
            }
            GroupedRow(lines.size, lines.size + 1, onClick = { ClipboardLog.clear(context) }) {
                Text("Clear log", fontSize = 15.sp, color = c.accent)
            }
        }
    }
}

@Composable
private fun EmptyDatabases(modifier: Modifier, onOpen: () -> Unit, onOpenFolder: () -> Unit, onNew: () -> Unit) {
    val c = SK.colors
    Column(
        modifier.fillMaxSize().padding(horizontal = 40.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(painterResource(R.drawable.logo), contentDescription = null, modifier = Modifier.size(130.dp))
        Spacer(Modifier.height(20.dp))
        Text(stringResource(R.string.no_databases_yet), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = c.text)
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.no_databases_text),
            fontSize = 17.sp,
            color = c.secondaryText,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onOpen,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = androidx.compose.ui.graphics.Color.White),
            modifier = Modifier.fillMaxWidth().height(50.dp),
        ) {
            Icon(painterResource(R.drawable.ms_description_outline), contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.open_existing_database), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onOpenFolder, modifier = Modifier.fillMaxWidth().height(50.dp)) {
            Icon(painterResource(R.drawable.ms_folder_managed_outline), contentDescription = null, tint = c.accent, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.open_from_synced_folder), fontSize = 17.sp, color = c.accent)
        }
        TextButton(onClick = onNew, modifier = Modifier.fillMaxWidth().height(50.dp)) {
            Text(stringResource(R.string.new_database), fontSize = 17.sp, color = c.accent)
        }
    }
}

@Composable
private fun DatabaseRow(ref: DatabaseRef, index: Int, count: Int, onOpen: () -> Unit, onFollow: () -> Unit, onRemove: () -> Unit) {
    val c = SK.colors
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val opened = ref.lastOpened?.let {
        DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
    }
    Box {
        GroupedRow(index, count, onClick = onOpen, onLongClick = { menu = true }, dividerStart = 74.dp) {
            SymbolTile(R.drawable.ms_database, size = 44.dp, tile = c.iconTile, symbol = c.iconSymbol, corner = 11.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                Text(ref.displayName, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(ref.name, opened).joinToString(" · "),
                    fontSize = 12.sp,
                    color = c.secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (ref.followsFolder) {
                Icon(painterResource(R.drawable.ms_folder_managed_outline), contentDescription = stringResource(R.string.follows_folder), tint = c.secondaryText, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(6.dp))
            }
            if (ref.opensReadOnly) {
                Icon(painterResource(R.drawable.ms_edit_off), contentDescription = stringResource(R.string.opens_read_only), tint = c.secondaryText, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(6.dp))
            }
            // As on iPhone: the fingerprint icon shows that fingerprint unlock is set up.
            if (BiometricKeys.hasKey(context, ref.uri.toString())) {
                Icon(painterResource(R.drawable.ms_fingerprint), contentDescription = stringResource(R.string.unlock_with, BiometricKeys.name(context)), tint = c.secondaryText, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(6.dp))
            }
            if (ref.keyFileName != null) {
                Icon(painterResource(R.drawable.ms_description_outline), contentDescription = stringResource(R.string.key_file), tint = c.secondaryText, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(6.dp))
            }
            Chevron()
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.follow_in_folder)) },
                leadingIcon = { Icon(painterResource(R.drawable.ms_folder_managed_outline), contentDescription = null) },
                onClick = {
                    menu = false
                    onFollow()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.remove_from_list), color = c.red) },
                onClick = {
                    menu = false
                    onRemove()
                },
            )
        }
    }
}

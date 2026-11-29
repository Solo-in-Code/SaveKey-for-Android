// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.soloincode.savekey.R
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
    var toRemove by remember { mutableStateOf<DatabaseRef?>(null) }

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

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.databases)) }) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                text = { Text(stringResource(R.string.open_existing_database)) },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                // KeePass files have no standard type, so every file is offered and checked after.
                onClick = { picker.launch(arrayOf("*/*")) },
            )
        },
    ) { padding ->
        if (DatabaseStore.databases.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(padding).padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(
                    painter = painterResource(R.mipmap.ic_launcher),
                    contentDescription = null,
                    modifier = Modifier.size(88.dp).clip(RoundedCornerShape(20.dp)),
                )
                Spacer(Modifier.height(20.dp))
                Text(stringResource(R.string.no_databases_yet), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.no_databases_text),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                items(DatabaseStore.databases, key = { it.uri.toString() }) { ref ->
                    DatabaseRow(
                        ref = ref,
                        onOpen = { Session.push(Screen.Unlock(ref.uri.toString())) },
                        onRemove = { toRemove = ref },
                    )
                    HorizontalDivider()
                }
            }
        }
    }

    toRemove?.let { ref ->
        AlertDialog(
            onDismissRequest = { toRemove = null },
            title = { Text(stringResource(R.string.remove_from_list_question)) },
            text = { Text(stringResource(R.string.remove_from_list_text)) },
            confirmButton = {
                TextButton(onClick = {
                    DatabaseStore.remove(ref)
                    toRemove = null
                }) { Text(stringResource(R.string.remove)) }
            },
            dismissButton = { TextButton(onClick = { toRemove = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun DatabaseRow(ref: DatabaseRef, onOpen: () -> Unit, onRemove: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val keyFileName = ref.keyFileName
    ListItem(
        modifier = Modifier.clickable(onClick = onOpen),
        headlineContent = { Text(ref.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = if (keyFileName != null) {
            { Text(stringResource(R.string.with_key_file, keyFileName), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        } else {
            null
        },
        leadingContent = {
            Icon(painterResource(R.drawable.ic_database), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        },
        trailingContent = {
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.more))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.remove_from_list)) },
                        onClick = {
                            menu = false
                            onRemove()
                        },
                    )
                }
            }
        },
    )
}

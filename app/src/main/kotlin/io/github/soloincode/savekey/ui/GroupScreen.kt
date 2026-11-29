// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.data.Screen
import io.github.soloincode.savekey.data.Session
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupScreen(uuid: UUID) {
    val context = LocalContext.current
    val db = Session.database ?: return
    val group = db.group(uuid)
    if (group == null) {
        LaunchedEffect(uuid) { Session.back(context) }
        return
    }
    val isRoot = group === db.root
    val bin = db.recycleBin
    val isBin = group === bin
    // Groups by name, the Recycle Bin last; then entries by title.
    val groups = group.groups.sortedWith(
        compareBy<io.github.soloincode.savekey.core.KPGroup> { it === bin }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name },
    )
    val entries = sortedEntries(group.entries)
    val title = if (isRoot) db.meta.databaseName.ifEmpty { Session.ref?.name ?: group.name } else group.name

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { if (!isRoot) BackButton() },
                actions = {
                    IconButton(onClick = { Session.push(Screen.Search) }) {
                        Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.search))
                    }
                    IconButton(onClick = { Session.lock(context) }) {
                        Icon(Icons.Filled.Lock, contentDescription = stringResource(R.string.lock))
                    }
                },
            )
        },
    ) { padding ->
        if (groups.isEmpty() && entries.isEmpty()) {
            EmptyMessage(
                stringResource(if (isBin) R.string.recycle_bin_is_empty else R.string.this_group_is_empty),
                Modifier.padding(padding),
            )
            return@Scaffold
        }
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            if (isRoot) {
                item {
                    Text(
                        stringResource(R.string.read_only_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
            items(groups, key = { "g" + it.uuid }) { g ->
                GroupRow(g, isRecycleBin = g === bin) { Session.push(Screen.Group(g.uuid)) }
                HorizontalDivider()
            }
            items(entries, key = { "e" + it.uuid }) { e ->
                EntryRow(e) { Session.push(Screen.Entry(e.uuid)) }
                HorizontalDivider()
            }
        }
    }
}

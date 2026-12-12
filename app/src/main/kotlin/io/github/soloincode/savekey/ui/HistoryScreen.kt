// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.data.Screen
import io.github.soloincode.savekey.data.Session
import java.util.UUID

/**
 * The previous versions of an entry, newest first, as on iPhone: each opens read-only with
 * "Restore"; a long press deletes a version.
 */
@Composable
fun HistoryScreen(uuid: UUID) {
    val context = LocalContext.current
    val c = SK.colors
    val db = Session.database ?: return
    val changes = Session.changes
    val entry = remember(db, uuid, changes) { db.entry(uuid) }
    if (entry == null || entry.history.isEmpty()) {
        LaunchedEffect(uuid) { Session.back(context) }
        return
    }
    val versions = remember(entry, changes) { entry.history.reversed() }
    Scaffold(
        containerColor = c.background,
        topBar = { InlineTitleBar(stringResource(R.string.history)) },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item { Spacer(Modifier.height(16.dp)) }
            itemsIndexed(versions, key = { i, v -> "${v.times.lastModification.epochSecond}/$i/$changes" }) { i, version ->
                var menu by remember { mutableStateOf(false) }
                Box {
                    GroupedRow(
                        i, versions.size,
                        onClick = { Session.push(Screen.HistoryVersion(uuid, version.times.lastModification.epochSecond)) },
                        onLongClick = if (Session.isWritable) ({ menu = true }) else null,
                    ) {
                        Column(Modifier.weight(1f).padding(vertical = 2.dp)) {
                            Text(
                                version.title.ifEmpty { stringResource(R.string.no_title) },
                                fontSize = 17.sp, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            Text(formatDate(version.times.lastModification), fontSize = 12.sp, color = c.secondaryText)
                        }
                        Chevron()
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.delete), color = c.red) },
                            leadingIcon = { Icon(painterResource(R.drawable.ms_delete), contentDescription = null, tint = c.red) },
                            onClick = {
                                menu = false
                                entry.history.remove(version)
                                Session.commit(context)
                            },
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(40.dp)) }
        }
    }
}

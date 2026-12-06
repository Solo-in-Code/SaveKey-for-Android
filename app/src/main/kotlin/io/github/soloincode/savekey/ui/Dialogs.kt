// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.KPGroup

/** Asks for a group name (new group or rename). */
@Composable
fun GroupNameDialog(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    val c = SK.colors
    var name by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                placeholder = { Text(stringResource(R.string.group_name)) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = c.accent, cursorColor = c.accent),
                modifier = Modifier.focusRequester(focus),
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(name.trim()) }, enabled = name.isNotBlank()) {
                Text(stringResource(R.string.save), color = if (name.isNotBlank()) c.accent else c.tertiaryText)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), color = c.accent) } },
    )
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}

/** Asks before something that removes or replaces data. */
@Composable
fun ConfirmDialog(
    title: String,
    text: String?,
    confirm: String,
    onDismiss: () -> Unit,
    confirmColor: Color? = null,
    dismissLabel: String? = null,
    onConfirm: () -> Unit,
) {
    val c = SK.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = text?.let { { Text(it) } },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm, color = confirmColor ?: c.red) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(dismissLabel ?: stringResource(R.string.cancel), color = c.accent) } },
    )
}

/**
 * Chooses a group to move something into: every group with its nesting, the Recycle Bin left out.
 * [allowed] greys out groups it can't go to (itself and its subgroups, when moving a group).
 */
@Composable
fun GroupPickerDialog(
    db: Database,
    title: String,
    current: KPGroup?,
    allowed: (KPGroup) -> Boolean,
    onDismiss: () -> Unit,
    onPick: (KPGroup) -> Unit,
) {
    val c = SK.colors
    val bin = db.recycleBin
    val rows = remember(db) {
        buildList {
            fun walk(g: KPGroup, depth: Int) {
                if (g === bin) return
                add(g to depth)
                g.groups.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }).forEach { walk(it, depth + 1) }
            }
            walk(db.root, 0)
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            containerColor = c.background,
            topBar = { InlineTitleBar(title, navigation = { GlassButton(R.drawable.ms_close, stringResource(R.string.cancel), onDismiss) }) },
        ) { padding ->
            LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                item { Spacer(Modifier.height(16.dp)) }
                itemsIndexed(rows, key = { _, (g, _) -> g.uuid }) { i, (g, depth) ->
                    val ok = allowed(g)
                    GroupedRow(i, rows.size, onClick = if (ok) ({ onPick(g) }) else null, dividerStart = 64.dp) {
                        Spacer(Modifier.width((depth * 16).dp))
                        KeePassIcon(g.iconID, db.meta.customIcon(g.customIconUUID), size = 30.dp, dimmed = !ok)
                        Spacer(Modifier.width(12.dp))
                        val name = if (g === db.root) db.meta.databaseName.ifEmpty { g.name } else g.name.ifEmpty { stringResource(R.string.unnamed) }
                        Text(name, fontSize = 17.sp, color = if (ok) c.text else c.tertiaryText, modifier = Modifier.weight(1f))
                        if (g === current) Icon(painterResource(R.drawable.ms_check), contentDescription = null, tint = c.accent, modifier = Modifier.size(20.dp))
                    }
                }
                item { Spacer(Modifier.height(40.dp)) }
            }
        }
    }
}

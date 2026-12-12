// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.data.DatabaseSaver
import io.github.soloincode.savekey.data.SaveState
import io.github.soloincode.savekey.data.Session

/**
 * Shown above the content when the last save failed, when the file was saved elsewhere with
 * another master key (which can't be merged), or when something keeps overwriting the file.
 * Nothing is shown while saves succeed, as on iPhone.
 */
@Composable
fun SaveBanner() {
    val context = LocalContext.current
    val c = SK.colors
    var confirm by remember { mutableStateOf(false) }
    val state = DatabaseSaver.state
    if (state !is SaveState.Failed && state !is SaveState.Conflict && state !is SaveState.Overwritten) return

    Spacer(Modifier.height(12.dp))
    GroupedRow(0, 1) {
        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ms_warning), contentDescription = null, tint = c.red, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(
                        when (state) {
                            is SaveState.Conflict -> R.string.not_saved_changed_elsewhere
                            is SaveState.Overwritten -> R.string.overwritten_title
                            else -> R.string.not_saved
                        },
                    ),
                    fontSize = 16.sp,
                    color = c.text,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                when (state) {
                    is SaveState.Failed -> state.message
                    is SaveState.Overwritten -> stringResource(R.string.overwritten_text)
                    else -> stringResource(R.string.changed_elsewhere_text)
                },
                fontSize = 14.sp,
                color = c.secondaryText,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (state is SaveState.Overwritten) {
                    TextButton(onClick = { DatabaseSaver.saveAgain(context) }) { Text(stringResource(R.string.save_again), color = c.accent) }
                } else if (state is SaveState.Conflict) {
                    TextButton(onClick = { Session.lock(context) }) { Text(stringResource(R.string.lock), color = c.accent) }
                    TextButton(onClick = { confirm = true }) { Text(stringResource(R.string.keep_my_version), color = c.accent) }
                } else {
                    TextButton(onClick = { DatabaseSaver.save(context) }) { Text(stringResource(R.string.try_again), color = c.accent) }
                }
            }
        }
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.keep_my_version_title)) },
            text = { Text(stringResource(R.string.keep_my_version_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    DatabaseSaver.save(context, force = true)
                }) { Text(stringResource(R.string.keep_my_version), color = c.red) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

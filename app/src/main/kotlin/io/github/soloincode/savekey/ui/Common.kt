// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.core.KPEntry
import io.github.soloincode.savekey.core.KPGroup
import io.github.soloincode.savekey.data.SecureClipboard
import io.github.soloincode.savekey.data.Session
import io.github.soloincode.savekey.data.Toasts
import kotlinx.coroutines.delay

@Composable
fun BackButton() {
    val context = LocalContext.current
    IconButton(onClick = { Session.back(context) }) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
    }
}

/** Copies [text] and shows "[label] copied · clears in 60 s". */
fun copyWithToast(context: Context, label: String, text: String) {
    SecureClipboard.copy(context, text)
    Toasts.show(context.getString(R.string.copied_clears_in, label, SecureClipboard.TIMEOUT_SECONDS))
}

/** Entries sorted by title like the iPhone app; untitled entries last. */
fun sortedEntries(entries: List<KPEntry>): List<KPEntry> =
    entries.sortedWith(compareBy<KPEntry> { it.title.isEmpty() }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.title })

@Composable
fun EntryRow(entry: KPEntry, subtitle: String? = null, onClick: () -> Unit) {
    val context = LocalContext.current
    val passwordLabel = stringResource(R.string.password)
    val untitled = stringResource(R.string.no_title)
    val secondLine = subtitle ?: entry.userName
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        headlineContent = {
            Text(entry.title.ifEmpty { untitled }, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = if (secondLine.isNotEmpty()) {
            { Text(secondLine, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        } else {
            null
        },
        leadingContent = {
            Icon(
                painterResource(R.drawable.ic_key),
                contentDescription = null,
                tint = if (entry.times.isExpired) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
        },
        trailingContent = if (entry.password.isNotEmpty()) {
            {
                IconButton(onClick = { copyWithToast(context, passwordLabel, entry.password) }) {
                    Icon(painterResource(R.drawable.ic_copy), contentDescription = stringResource(R.string.copy_password))
                }
            }
        } else {
            null
        },
    )
}

@Composable
fun GroupRow(group: KPGroup, isRecycleBin: Boolean, onClick: () -> Unit) {
    val context = LocalContext.current
    val count = group.allEntries.size
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        headlineContent = { Text(group.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(context.resources.getQuantityString(R.plurals.entry_count, count, count)) },
        leadingContent = {
            if (isRecycleBin) {
                Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Icon(painterResource(R.drawable.ic_folder), contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
            }
        },
    )
}

/** Shows [Toasts.message] at the bottom of the screen for two seconds. */
@Composable
fun ToastHost() {
    val message = Toasts.message ?: return
    val serial = Toasts.serial
    LaunchedEffect(serial) {
        delay(2500)
        Toasts.dismiss(serial)
    }
    Box(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 32.dp), contentAlignment = Alignment.BottomCenter) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            shadowElevation = 4.dp,
        ) {
            Text(message, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** A centred grey message for empty lists. */
@Composable
fun EmptyMessage(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

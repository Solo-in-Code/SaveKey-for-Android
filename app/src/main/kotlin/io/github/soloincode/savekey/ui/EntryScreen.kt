// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.core.KPEntry
import io.github.soloincode.savekey.data.Session
import io.github.soloincode.savekey.data.Toasts
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID

/** Hidden values always show the same number of dots, so their length is not revealed. */
private const val MASK = "••••••••"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryScreen(uuid: UUID) {
    val context = LocalContext.current
    val db = Session.database ?: return
    val entry = db.entry(uuid)
    if (entry == null) {
        LaunchedEffect(uuid) { Session.back(context) }
        return
    }
    val untitled = stringResource(R.string.no_title)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(entry.title.ifEmpty { untitled }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { BackButton() },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (entry.times.isExpired) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.entry_expired, formatDate(entry.times.expiry)),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            MainFields(entry)

            val custom = entry.customFields
            if (custom.isNotEmpty()) {
                Section(stringResource(R.string.fields)) {
                    custom.forEachIndexed { i, f ->
                        if (i > 0) HorizontalDivider()
                        FieldRow(label = f.key, value = f.value, secret = f.isProtected)
                    }
                }
            }

            if (entry.notes.isNotEmpty()) {
                Section(stringResource(R.string.notes)) {
                    SelectionContainer {
                        Text(entry.notes, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(16.dp))
                    }
                }
            }

            if (entry.tags.isNotEmpty()) {
                Section(stringResource(R.string.tags)) {
                    Text(entry.tags.joinToString(", "), modifier = Modifier.padding(16.dp))
                }
            }

            if (entry.attachments.isNotEmpty()) {
                val later = stringResource(R.string.attachments_later)
                Section(stringResource(R.string.attachments)) {
                    entry.attachments.forEachIndexed { i, a ->
                        if (i > 0) HorizontalDivider()
                        Row(
                            Modifier.fillMaxWidth().clickable { Toasts.show(later) }.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(painterResource(R.drawable.ic_attach_file), contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(a.name, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                Formatter.formatShortFileSize(context, a.data.size.toLong()),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            Section(stringResource(R.string.details)) {
                DetailRow(stringResource(R.string.created), formatDate(entry.times.creation))
                HorizontalDivider()
                DetailRow(stringResource(R.string.modified), formatDate(entry.times.lastModification))
                if (entry.times.expires) {
                    HorizontalDivider()
                    DetailRow(stringResource(R.string.expires), formatDate(entry.times.expiry))
                }
            }
        }
    }
}

@Composable
private fun MainFields(entry: KPEntry) {
    val context = LocalContext.current
    val hasUser = entry.userName.isNotEmpty()
    val hasPassword = entry.password.isNotEmpty()
    val hasUrl = entry.url.isNotEmpty()
    if (!hasUser && !hasPassword && !hasUrl) return
    val noBrowser = stringResource(R.string.no_browser)
    Section(null) {
        if (hasUser) {
            FieldRow(stringResource(R.string.username), entry.userName, secret = false)
        }
        if (hasPassword) {
            if (hasUser) HorizontalDivider()
            FieldRow(stringResource(R.string.password), entry.password, secret = true, monospace = true)
        }
        if (hasUrl) {
            if (hasUser || hasPassword) HorizontalDivider()
            FieldRow(stringResource(R.string.url), entry.url, secret = false) {
                IconButton(onClick = { openUrl(context, entry.url, noBrowser) }) {
                    Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = stringResource(R.string.open_in_browser))
                }
            }
        }
    }
}

@Composable
private fun Section(title: String?, content: @Composable () -> Unit) {
    Column {
        if (title != null) {
            Text(
                title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
            )
        }
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(Modifier.fillMaxWidth()) { content() }
        }
    }
}

/** A labelled value with copy, and show/hide for secrets. [extra] adds more buttons. */
@Composable
private fun FieldRow(
    label: String,
    value: String,
    secret: Boolean,
    monospace: Boolean = false,
    extra: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    var shown by rememberSaveable(label) { mutableStateOf(false) }
    val visible = !secret || shown
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                if (visible) value else MASK,
                style = MaterialTheme.typography.bodyLarge,
                fontFamily = if (monospace && visible) FontFamily.Monospace else null,
            )
        }
        if (secret) {
            IconButton(onClick = { shown = !shown }) {
                Icon(
                    painterResource(if (shown) R.drawable.ic_visibility_off else R.drawable.ic_visibility),
                    contentDescription = stringResource(if (shown) R.string.hide_named else R.string.show_named, label),
                )
            }
        }
        extra?.invoke()
        IconButton(onClick = { copyWithToast(context, label, value) }) {
            Icon(painterResource(R.drawable.ic_copy), contentDescription = stringResource(R.string.copy_named, label))
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(16.dp)) {
        Text(label, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value)
    }
}

private val dateFormat: DateTimeFormatter =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withZone(ZoneId.systemDefault())

private fun formatDate(instant: Instant): String = dateFormat.format(instant)

private fun openUrl(context: android.content.Context, url: String, noBrowserMessage: String) {
    val full = if (url.contains("://")) url else "https://$url"
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(full)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        Toasts.show(noBrowserMessage)
    } catch (_: SecurityException) {
        Toasts.show(noBrowserMessage)
    }
}

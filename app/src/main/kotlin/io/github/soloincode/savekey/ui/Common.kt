// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.core.CustomIcon
import io.github.soloincode.savekey.core.KPEntry
import io.github.soloincode.savekey.core.PaymentCard
import io.github.soloincode.savekey.core.KPGroup
import io.github.soloincode.savekey.data.SecureClipboard
import io.github.soloincode.savekey.data.AppSettings
import io.github.soloincode.savekey.data.Toasts

/** Copies a secret and shows "Password copied · clears in 1 min". */
fun copySecret(context: Context, label: String, text: String) {
    SecureClipboard.copy(context, text, sensitive = true)
    askForNotificationsOnce(context)
    val timeout = SecureClipboard.timeoutSeconds
    Toasts.show(
        if (timeout > 0) context.getString(R.string.copied_clears_in, label, shortDuration(context, timeout))
        else context.getString(R.string.copied, label),
    )
    SamsungNotice.afterSecretCopied(context)
}

/** Copies something that is not secret (username, URL) and shows "Username copied". */
fun copyPlain(context: Context, label: String, text: String) {
    SecureClipboard.copy(context, text, sensitive = false)
    Toasts.show(context.getString(R.string.copied, label))
}

/**
 * Android 13+: the first time a secret is copied, asks once to show notifications, so the
 * clipboard countdown (with "Clear now") is visible. Clearing works either way.
 */
private fun askForNotificationsOnce(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val activity = context as? Activity ?: return
    if (activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
    val prefs = activity.getSharedPreferences("settings", Context.MODE_PRIVATE)
    if (prefs.getBoolean("asked_notifications", false)) return
    prefs.edit().putBoolean("asked_notifications", true).apply()
    activity.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
}

fun shortDuration(context: Context, seconds: Int): String = when {
    seconds < 60 -> context.getString(R.string.duration_seconds, seconds)
    seconds < 3600 -> context.getString(R.string.duration_minutes, seconds / 60)
    else -> context.getString(R.string.duration_hours, seconds / 3600)
}

/** Entries in the order chosen in Settings (by title by default, untitled last, as on iPhone). */
fun sortedEntries(entries: List<KPEntry>): List<KPEntry> = AppSettings.sort(entries)

/**
 * An entry in a list: icon tile, title, a second line, and a long-press menu to copy. The second
 * line is the username, or for a card "Visa •••• 1111 · 12/27", or for a secure note ([isNote])
 * without a username the date it was changed (its text stays private), as on iPhone; with
 * [showPath], also where the entry is.
 */
@Composable
fun EntryRow(
    entry: KPEntry,
    customIcon: CustomIcon?,
    index: Int,
    count: Int,
    subtitle: String? = null,
    isNote: Boolean = false,
    showPath: Boolean = false,
    copyMenu: Boolean = true,
    chevron: Boolean = true,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val c = SK.colors
    var menu by remember { mutableStateOf(false) }
    val expired = entry.times.isExpired
    val card = PaymentCard.from(entry)
    val cardWord = stringResource(R.string.card_word)
    val primary = when {
        card != null -> buildString {
            append(if (card.number.isEmpty()) card.brandName else "${card.brandName.ifEmpty { cardWord }} •••• ${card.last4}")
            card.expiry?.let { append(" · ").append(it.shortString) }
        }
        isNote && entry.userName.isEmpty() -> formatDay(entry.times.lastModification)
        else -> entry.userName
    }
    val secondLine = subtitle ?: if (showPath && entry.path.isNotEmpty()) listOf(primary, entry.path).filter { it.isNotEmpty() }.joinToString(" · ") else primary
    val noteLabel = stringResource(R.string.note)
    val usernameLabel = stringResource(R.string.username)
    val passwordLabel = stringResource(R.string.password)
    Box {
        GroupedRow(index, count, onClick = onClick, onLongClick = if (copyMenu) ({ menu = true }) else null, dividerStart = 64.dp) {
            EntryIcon(entry, customIcon, size = 34.dp, dimmed = expired)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    entry.title.ifEmpty { stringResource(R.string.no_title) },
                    fontSize = 17.sp,
                    color = c.text,
                    textDecoration = if (expired) TextDecoration.LineThrough else null,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (secondLine.isNotEmpty()) {
                    Text(secondLine, fontSize = 12.sp, color = c.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (card == null && entry.attachments.isNotEmpty()) {
                Icon(
                    painterResource(R.drawable.ms_attach_file),
                    contentDescription = null,
                    tint = c.secondaryText,
                    modifier = Modifier.size(14.dp),
                )
            }
            if (chevron) Chevron()
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (isNote && entry.notes.isNotEmpty()) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.copy_note)) },
                    onClick = {
                        menu = false
                        copySecret(context, noteLabel, entry.notes)
                    },
                )
            }
            if (entry.userName.isNotEmpty()) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.copy_username)) },
                    onClick = {
                        menu = false
                        copyPlain(context, usernameLabel, entry.userName)
                    },
                )
            }
            if (entry.password.isNotEmpty()) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.copy_password)) },
                    onClick = {
                        menu = false
                        copySecret(context, passwordLabel, entry.password)
                    },
                )
            }
        }
    }
}

/** A group in a list: icon tile, name and the number of entries in it. */
@Composable
fun GroupRow(
    group: KPGroup,
    customIcon: CustomIcon?,
    index: Int,
    count: Int,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val c = SK.colors
    GroupedRow(index, count, onClick = onClick, onLongClick = onLongClick, dividerStart = 64.dp) {
        KeePassIcon(group.iconID, customIcon, size = 34.dp)
        Spacer(Modifier.width(12.dp))
        Text(
            group.name.ifEmpty { stringResource(R.string.unnamed) },
            fontSize = 17.sp,
            color = c.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(group.allEntries.size.toString(), fontSize = 16.sp, color = c.secondaryText)
        Spacer(Modifier.width(4.dp))
        Chevron()
    }
}

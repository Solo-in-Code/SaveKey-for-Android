// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.core.KPEntry
import io.github.soloincode.savekey.core.OTPConfig
import io.github.soloincode.savekey.core.PasswordStrength
import io.github.soloincode.savekey.core.PaymentCard
import io.github.soloincode.savekey.core.SpecialFolder
import io.github.soloincode.savekey.data.AppSettings
import io.github.soloincode.savekey.data.Screen
import io.github.soloincode.savekey.data.Session
import io.github.soloincode.savekey.data.Toasts
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID

/**
 * An entry, card or note. With [version] (a modification time in seconds), one of its previous
 * versions instead, read-only with "Restore", as on iPhone.
 */
@Composable
fun EntryScreen(uuid: UUID, version: Long? = null) {
    val context = LocalContext.current
    val c = SK.colors
    val db = Session.database ?: return
    // Session.changes: read again after every edit.
    val changes = Session.changes
    val owner = remember(db, uuid, changes) { db.entry(uuid) }
    val entry = remember(owner, version, changes) {
        if (version == null) owner else owner?.history?.firstOrNull { it.times.lastModification.epochSecond == version }
    }
    if (owner == null || entry == null) {
        LaunchedEffect(uuid, version) { Session.back(context) }
        return
    }
    val isHistory = version != null
    val notesName = stringResource(R.string.notes)
    // A payment card or a secure note is shown the way the iPhone app shows it.
    val card = remember(entry, changes) { PaymentCard.from(entry) }
    val isNote = card == null && SpecialFolder.NOTES.contains(owner, db, notesName)
    val untitled = stringResource(
        when {
            card != null -> R.string.card_word
            isNote -> R.string.note
            else -> R.string.no_title
        },
    )
    val writable = Session.isWritable
    val revealCard = rememberSaveable(uuid) { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf(false) }
    var restoring by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = c.background,
        topBar = {
            InlineTitleBar(if (isHistory) stringResource(R.string.previous_version) else entry.title.ifEmpty { untitled }) {
                if (isHistory && writable) {
                    GlassButton(R.drawable.ms_history, stringResource(R.string.restore)) { restoring = true }
                } else if (writable) {
                    GlassButton(R.drawable.ms_edit, stringResource(R.string.edit)) {
                        if (card != null) {
                            Session.push(Screen.EditCard(entry.uuid, null))
                        } else {
                            Session.push(Screen.EditEntry(entry.uuid, entry.parent?.uuid ?: db.root.uuid, note = isNote))
                        }
                    }
                    Box {
                        GlassButton(R.drawable.ms_more_horiz, stringResource(R.string.more)) { menu = true }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            if (card != null) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.edit_all_fields)) },
                                    leadingIcon = { Icon(painterResource(R.drawable.ms_edit), contentDescription = null) },
                                    onClick = {
                                        menu = false
                                        Session.push(Screen.EditEntry(entry.uuid, entry.parent?.uuid ?: db.root.uuid))
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.duplicate)) },
                                leadingIcon = { Icon(painterResource(R.drawable.ms_library_add), contentDescription = null) },
                                onClick = {
                                    menu = false
                                    // As on iPhone: "Title (copy)" in the same group, without the history.
                                    entry.parent?.let { parent ->
                                        parent.add(entry.duplicate(context.getString(R.string.copy_of, entry.title)))
                                        Session.commit(context)
                                        Toasts.show(context.getString(R.string.entry_duplicated))
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.move)) },
                                leadingIcon = { Icon(painterResource(R.drawable.ms_folder_outline), contentDescription = null) },
                                onClick = {
                                    menu = false
                                    moving = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.delete), color = c.red) },
                                leadingIcon = { Icon(painterResource(R.drawable.ms_delete), contentDescription = null, tint = c.red) },
                                onClick = {
                                    menu = false
                                    deleting = true
                                },
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            // Drawn again after every change (an edit, or a merge from another device): the entry is
            // the same object, so Compose would otherwise keep what it drew before.
            key(changes) {
                SaveBanner()
                Spacer(Modifier.height(16.dp))
                Header(entry, db.meta.customIcon(entry.customIconUUID))

                if (entry.times.isExpired) {
                    Spacer(Modifier.height(16.dp))
                    GroupedRow(0, 1) {
                        Icon(painterResource(R.drawable.ms_warning), contentDescription = null, tint = c.red, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            stringResource(
                                when {
                                    card != null -> R.string.card_expired
                                    isNote -> R.string.note_expired
                                    else -> R.string.entry_expired
                                },
                                formatDate(entry.times.expiry),
                            ),
                            fontSize = 15.sp,
                            color = c.red,
                        )
                    }
                }

                if (card != null) {
                    CardPreview(card, entry.title, revealCard)
                    CardDetails(entry, card, revealCard)
                }

                if (isNote && entry.notes.isNotEmpty()) NotesBlock(entry.notes, isNote = true)

                Credentials(entry)

                OTPConfig.from(entry)?.let { otp ->
                    SectionHeader(stringResource(R.string.one_time_password))
                    GroupedRow(0, 1) {
                        OtpCode(otp, onAdvance = if (writable && !isHistory) ({
                            // HOTP: the next code; the counter is saved, as on iPhone.
                            entry.backupToHistory(db.meta.historyMaxItems, db.meta.historyMaxSize)
                            otp.advanced().applyTo(entry)
                            entry.times.touch(modified = true)
                            Session.commit(context)
                        }) else null)
                    }
                }

                val cardKeys = card?.fieldKeys.orEmpty()
                val custom = entry.customFields.filter { !OTPConfig.isOtpField(it.key) && it.key !in cardKeys }
                if (custom.isNotEmpty()) {
                    SectionHeader(stringResource(R.string.fields))
                    custom.forEachIndexed { i, f ->
                        if (f.isProtected) {
                            SecretRow(f.key, f.value, i, custom.size, showStrength = false)
                        } else {
                            ValueRow(f.key, f.value, i, custom.size, secret = false)
                        }
                    }
                }

                if (!isNote && entry.notes.isNotEmpty()) NotesBlock(entry.notes, isNote = false)

                // A card's photos are shown with the card.
                val files = if (card == null) entry.attachments else entry.attachments.filter { it.name !in PaymentCard.IMAGE_NAMES }
                if (files.isNotEmpty()) {
                    SectionHeader(stringResource(R.string.attachments))
                    AttachmentList(files)
                }

                SectionHeader(stringResource(R.string.details))
                val details = buildList {
                    add(stringResource(R.string.created) to formatDate(entry.times.creation))
                    add(stringResource(R.string.modified) to formatDate(entry.times.lastModification))
                    if (entry.times.expires) add(stringResource(R.string.expires) to formatDate(entry.times.expiry))
                }
                val history = !isHistory && entry.history.isNotEmpty()
                val rows = details.size + if (history) 1 else 0
                details.forEachIndexed { i, (label, value) ->
                    GroupedRow(i, rows) {
                        Text(label, fontSize = 17.sp, color = c.text, modifier = Modifier.weight(1f))
                        Text(value, fontSize = 17.sp, color = c.secondaryText)
                    }
                }
                if (history) {
                    GroupedRow(details.size, rows, onClick = { Session.push(Screen.History(entry.uuid)) }) {
                        Text(stringResource(R.string.history), fontSize = 17.sp, color = c.text, modifier = Modifier.weight(1f))
                        Text(entry.history.size.toString(), fontSize = 17.sp, color = c.secondaryText)
                        Chevron()
                    }
                }
                Spacer(Modifier.height(40.dp))
            }
        }
    }

    if (moving) {
        GroupPickerDialog(
            db,
            stringResource(R.string.move_to),
            current = entry.parent,
            allowed = { true },
            onDismiss = { moving = false },
        ) { target ->
            moving = false
            if (target !== entry.parent) {
                db.move(entry, target)
                Session.commit(context)
            }
        }
    }
    if (restoring) {
        ConfirmDialog(
            stringResource(R.string.restore_version_title),
            stringResource(R.string.restore_version_text),
            stringResource(R.string.restore),
            onDismiss = { restoring = false },
            confirmColor = c.accent,
        ) {
            restoring = false
            // The current version goes into the history first, as on iPhone.
            owner.backupToHistory(db.meta.historyMaxItems, db.meta.historyMaxSize)
            owner.restore(from = entry)
            Session.commit(context)
            Session.pop()
            Toasts.show(context.getString(R.string.version_restored))
        }
    }
    if (deleting) {
        val permanent = db.isInRecycleBin(entry) || !db.meta.recycleBinEnabled
        ConfirmDialog(
            stringResource(R.string.delete_entry_title, entry.title.ifEmpty { untitled }),
            stringResource(if (permanent) R.string.delete_entry_permanent else R.string.delete_entry_to_bin),
            stringResource(R.string.delete),
            onDismiss = { deleting = false },
        ) {
            deleting = false
            db.delete(entry)
            Session.commit(context)
            Session.back(context)
        }
    }
}

/** The notes (a secure note's "Note"), selectable, with a long-press to copy. */
@Composable
private fun NotesBlock(notes: String, isNote: Boolean) {
    val context = LocalContext.current
    val c = SK.colors
    val label = stringResource(if (isNote) R.string.note else R.string.notes)
    SectionHeader(label)
    GroupedRow(0, 1) {
        SelectionContainer(Modifier.weight(1f)) {
            Text(notes, fontSize = 16.sp, color = c.text, modifier = Modifier.padding(vertical = 4.dp))
        }
        // A secure note is copied like a password (cleared from the clipboard after a while).
        IconButton(onClick = { if (isNote) copySecret(context, label, notes) else copyPlain(context, label, notes) }, modifier = Modifier.size(40.dp)) {
            Icon(
                painterResource(R.drawable.ms_content_copy_outline),
                contentDescription = stringResource(R.string.copy_named, label),
                tint = c.accent,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** Large icon, title, the group it is in, and tags as small capsules. */
@Composable
private fun Header(entry: KPEntry, customIcon: io.github.soloincode.savekey.core.CustomIcon?) {
    val c = SK.colors
    GroupedRow(0, 1) {
        EntryIcon(entry, customIcon, size = 52.dp, dimmed = entry.times.isExpired)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f).padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SelectionContainer {
                Text(entry.title.ifEmpty { stringResource(R.string.no_title) }, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = c.text)
            }
            if (entry.path.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ms_folder_outline), contentDescription = null, tint = c.secondaryText, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(entry.path, fontSize = 12.sp, color = c.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (entry.tags.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    entry.tags.forEach { tag ->
                        Text(
                            tag,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = c.text,
                            modifier = Modifier
                                .background(c.accent.copy(alpha = 0.15f), RoundedCornerShape(50))
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Username, password (with strength) and URL, in one section. */
@Composable
private fun Credentials(entry: KPEntry) {
    val context = LocalContext.current
    val rows = listOfNotNull(
        "user".takeIf { entry.userName.isNotEmpty() },
        "password".takeIf { entry.password.isNotEmpty() },
        "url".takeIf { entry.url.isNotEmpty() },
    )
    if (rows.isEmpty()) return
    val noBrowser = stringResource(R.string.no_browser)
    Spacer(Modifier.height(24.dp))
    rows.forEachIndexed { i, kind ->
        when (kind) {
            "user" -> ValueRow(stringResource(R.string.username), entry.userName, i, rows.size, secret = false)
            "password" -> SecretRow(stringResource(R.string.password), entry.password, i, rows.size, showStrength = true)
            else -> ValueRow(stringResource(R.string.url), entry.url, i, rows.size, secret = false, valueColor = SK.colors.accent) {
                IconButton(onClick = { openUrl(context, entry.url, noBrowser) }, modifier = Modifier.size(40.dp)) {
                    Icon(
                        painterResource(R.drawable.ms_open_in_new),
                        contentDescription = stringResource(R.string.open_in_browser),
                        tint = SK.colors.accent,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

/** A field: small grey label over the value, and a copy button. Tapping the row copies too. */
@Composable
internal fun ValueRow(
    label: String,
    value: String,
    index: Int,
    count: Int,
    secret: Boolean,
    valueColor: Color? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    val c = SK.colors
    val copy = { if (secret) copySecret(context, label, value) else copyPlain(context, label, value) }
    GroupedRow(index, count, onClick = copy) {
        Column(Modifier.weight(1f).padding(vertical = 2.dp)) {
            Text(label, fontSize = 12.sp, color = c.secondaryText)
            Text(value, fontSize = 17.sp, color = valueColor ?: c.text, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        trailing?.invoke()
        CopyButton(label, copy)
    }
}

/**
 * A secret: dots until shown, then the value with digits in blue and symbols in red (as on
 * iPhone), and for passwords a strength bar.
 */
@Composable
internal fun SecretRow(
    label: String,
    value: String,
    index: Int,
    count: Int,
    showStrength: Boolean,
    display: String = value,
    shownState: MutableState<Boolean>? = null,
) {
    val context = LocalContext.current
    val c = SK.colors
    val own = rememberSaveable(label) { mutableStateOf(AppSettings.showPasswordsByDefault) }
    var shown by (shownState ?: own)
    val copy = { copySecret(context, label, value) }
    GroupedRow(index, count, onClick = copy) {
        Column(Modifier.weight(1f).padding(vertical = 2.dp)) {
            Text(label, fontSize = 12.sp, color = c.secondaryText)
            if (shown) {
                SelectionContainer {
                    Text(colouredPassword(display, c), fontSize = 17.sp, fontFamily = FontFamily.Monospace)
                }
            } else {
                // Between 8 and 16 dots, as on iPhone.
                Text("•".repeat(value.length.coerceIn(8, 16)), fontSize = 17.sp, fontFamily = FontFamily.Monospace, color = c.text)
            }
            if (showStrength) {
                Spacer(Modifier.height(6.dp))
                StrengthBar(PasswordStrength.estimateBits(value))
            }
        }
        IconButton(onClick = { shown = !shown }, modifier = Modifier.size(40.dp)) {
            Icon(
                painterResource(if (shown) R.drawable.ms_visibility_off_outline else R.drawable.ms_visibility_outline),
                contentDescription = stringResource(if (shown) R.string.hide_named else R.string.show_named, label),
                tint = c.accent,
                modifier = Modifier.size(22.dp),
            )
        }
        CopyButton(label, copy)
    }
}

@Composable
private fun CopyButton(label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(40.dp)) {
        Icon(
            painterResource(R.drawable.ms_content_copy_outline),
            contentDescription = stringResource(R.string.copy_named, label),
            tint = SK.colors.accent,
            modifier = Modifier.size(20.dp),
        )
    }
}

internal fun colouredPassword(value: String, c: SaveKeyPalette): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < value.length) {
        val cp = value.codePointAt(i)
        val colour = when {
            Character.isDigit(cp) -> c.blue
            Character.isLetter(cp) -> c.text
            else -> c.red
        }
        withStyle(SpanStyle(color = colour)) { appendCodePoint(cp) }
        i += Character.charCount(cp)
    }
}

private fun AnnotatedString.Builder.appendCodePoint(cp: Int) = append(String(Character.toChars(cp)))

/** Coloured bar and "Strong · 87 bits", like the iPhone app. */
@Composable
internal fun StrengthBar(bits: Double) {
    val c = SK.colors
    val strength = PasswordStrength.of(bits)
    val colour = when (strength) {
        PasswordStrength.VERY_WEAK -> c.red
        PasswordStrength.WEAK -> c.orange
        PasswordStrength.FAIR -> c.yellow
        PasswordStrength.STRONG -> c.green
        PasswordStrength.VERY_STRONG -> c.mint
    }
    val label = stringResource(
        when (strength) {
            PasswordStrength.VERY_WEAK -> R.string.strength_very_weak
            PasswordStrength.WEAK -> R.string.strength_weak
            PasswordStrength.FAIR -> R.string.strength_fair
            PasswordStrength.STRONG -> R.string.strength_strong
            PasswordStrength.VERY_STRONG -> R.string.strength_very_strong
        },
    )
    Box(Modifier.fillMaxWidth().height(5.dp).background(c.secondaryText.copy(alpha = 0.2f), RoundedCornerShape(50))) {
        Box(
            Modifier
                .fillMaxWidth((bits / 128).coerceIn(0.0, 1.0).toFloat())
                .fillMaxHeight()
                .background(colour, RoundedCornerShape(50)),
        )
    }
    Spacer(Modifier.height(3.dp))
    Text(stringResource(R.string.strength_bits, label, bits.toInt()), fontSize = 11.sp, color = c.secondaryText)
}

private val dateFormat: DateTimeFormatter =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withZone(ZoneId.systemDefault())

internal fun formatDate(instant: Instant): String = dateFormat.format(instant)

/** The day only, e.g. "6 Dec 2026" (a secure note's second line in lists). */
internal fun formatDay(instant: Instant): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault()).format(instant)

private fun openUrl(context: Context, url: String, noBrowserMessage: String) {
    val full = if (url.contains("://")) url else "https://$url"
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(full)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        Toasts.show(noBrowserMessage)
    } catch (_: SecurityException) {
        Toasts.show(noBrowserMessage)
    }
}

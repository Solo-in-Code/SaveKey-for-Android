// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.core.EntryDraft
import io.github.soloincode.savekey.core.OTPConfig
import io.github.soloincode.savekey.core.PasswordStrength
import io.github.soloincode.savekey.core.SpecialFolder
import io.github.soloincode.savekey.data.Files
import io.github.soloincode.savekey.data.Session
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Edits an entry, or makes a new one in [groupUuid] when [uuid] is null. Layout as on iPhone.
 * A [note] puts the note first and leaves out the login and one-time password unless the entry
 * already has them; a new note outside the Notes folder goes into it (created if needed).
 */
@Composable
fun EditEntryScreen(uuid: UUID?, groupUuid: UUID, note: Boolean = false) {
    val context = LocalContext.current
    val c = SK.colors
    val db = Session.database ?: return
    val entry = uuid?.let { db.entry(it) }
    val group = db.group(groupUuid)
    if ((uuid != null && entry == null) || group == null || !Session.isWritable) {
        LaunchedEffect(uuid) { Session.pop() }
        return
    }
    val screen = Session.current
    val notesName = stringResource(R.string.notes)
    val original = remember(uuid) {
        entry?.let { EntryDraft.of(it) }
            ?: if (note) EntryDraft.new(db).copy(userName = "", iconID = SpecialFolder.NOTES.iconID) else EntryDraft.new(db)
    }
    // A note shows the login and the one-time password only if it already has them.
    val showsCredentials = !note || original.userName.isNotEmpty() || original.password.isNotEmpty() || original.url.isNotEmpty()
    val showsOtp = !note || original.otp != null
    var draft by remember(uuid) { mutableStateOf(Session.drafts[screen] ?: original) }
    fun update(d: EntryDraft) {
        draft = d
        Session.drafts[screen] = d
    }
    var showPassword by remember { mutableStateOf(entry == null) }
    var revealed by remember { mutableStateOf(setOf<Long>()) }
    var generator by remember { mutableStateOf(false) }
    var iconPicker by remember { mutableStateOf(false) }
    var otpSetup by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val addFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            var d = draft
            for (uri in uris) {
                val file = withContext(Dispatchers.IO) {
                    runCatching { Files.displayName(context, uri) to Files.readBytes(context, uri) }.getOrNull()
                }
                if (file == null) {
                    problem = context.getString(R.string.attachment_unreadable)
                } else {
                    d = d.withAttachment(file.first, file.second)
                }
            }
            update(d)
        }
    }
    val changed = !draft.sameAs(original)

    fun close() {
        Session.drafts.remove(screen)
        Session.pop()
    }

    fun save() {
        when (val p = draft.problem()) {
            null -> {}
            EntryDraft.Problem.FieldWithoutName -> {
                problem = context.getString(R.string.field_needs_name)
                return
            }
            is EntryDraft.Problem.ReservedName -> {
                problem = context.getString(R.string.field_name_reserved, p.name)
                return
            }
            is EntryDraft.Problem.DuplicateName -> {
                problem = context.getString(R.string.field_name_twice, p.name)
                return
            }
            is EntryDraft.Problem.DuplicateAttachment -> {
                problem = context.getString(R.string.attachment_name_twice, p.name)
                return
            }
        }
        if (entry == null) {
            val target = if (note && !SpecialFolder.NOTES.contains(group, db, notesName)) SpecialFolder.NOTES.findOrCreate(db, notesName) else group
            draft.saveNew(target, db)
        } else if (changed) {
            draft.saveEdit(entry, db)
        }
        if (entry == null || changed) Session.commit(context)
        close()
    }

    BackHandler { if (changed) confirmDiscard = true else close() }

    Scaffold(
        containerColor = c.background,
        topBar = {
            InlineTitleBar(
                stringResource(
                    when {
                        note -> if (entry == null) R.string.new_note else R.string.edit_note
                        else -> if (entry == null) R.string.new_entry else R.string.edit_entry
                    },
                ),
                navigation = { GlassButton(R.drawable.ms_close, stringResource(R.string.cancel)) { if (changed) confirmDiscard = true else close() } },
                actions = { GlassButton(R.drawable.ms_check, stringResource(R.string.save)) { save() } },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            KeyboardNotice()
            Spacer(Modifier.height(16.dp))
            GroupedRow(0, 1) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .clickable { iconPicker = true },
                ) {
                    KeePassIcon(draft.iconID, db.meta.customIcon(draft.customIconUUID), size = 40.dp)
                }
                Spacer(Modifier.width(12.dp))
                FormField(draft.title, { update(draft.copy(title = it)) }, stringResource(R.string.title), capitalization = KeyboardCapitalization.Sentences)
            }

            if (note) NotesSection(draft.notes, isNote = true) { update(draft.copy(notes = it)) }

            if (showsCredentials) {
                SectionHeader(stringResource(R.string.credentials))
                GroupedRow(0, 3) {
                    FormField(draft.userName, { update(draft.copy(userName = it)) }, stringResource(R.string.username), keyboard = KeyboardType.Email)
                }
                GroupedRow(1, 3) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            FormField(draft.password, { update(draft.copy(password = it)) }, stringResource(R.string.password), hidden = !showPassword, monospace = true)
                            IconButton(onClick = { showPassword = !showPassword }, modifier = Modifier.size(36.dp)) {
                                Icon(
                                    painterResource(if (showPassword) R.drawable.ms_visibility_off_outline else R.drawable.ms_visibility_outline),
                                    contentDescription = stringResource(if (showPassword) R.string.hide else R.string.show),
                                    tint = c.accent,
                                )
                            }
                            IconButton(onClick = { generator = true }, modifier = Modifier.size(36.dp)) {
                                Icon(painterResource(R.drawable.ms_dice), contentDescription = stringResource(R.string.generate_password), tint = c.accent)
                            }
                        }
                        if (draft.password.isNotEmpty()) {
                            StrengthBar(PasswordStrength.estimateBits(draft.password))
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                }
                GroupedRow(2, 3) {
                    FormField(draft.url, { update(draft.copy(url = it)) }, stringResource(R.string.url), keyboard = KeyboardType.Uri)
                }
            }

            if (showsOtp) {
                SectionHeader(stringResource(R.string.one_time_password))
                val otp = draft.otp
                if (otp == null) {
                    GroupedRow(0, 1, onClick = { otpSetup = true }) {
                        Icon(painterResource(R.drawable.ms_add_circle_outline), contentDescription = null, tint = c.accent, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.otp_set_up), fontSize = 17.sp, color = c.accent)
                    }
                } else {
                    GroupedRow(0, 2, onClick = { otpSetup = true }) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                listOf(otp.issuer, otp.account).filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { stringResource(R.string.one_time_password) },
                                fontSize = 17.sp,
                                color = c.text,
                            )
                            Text(otpSummary(otp), fontSize = 13.sp, color = c.secondaryText)
                        }
                        Chevron()
                    }
                    GroupedRow(1, 2, onClick = { update(draft.copy(otp = null)) }) {
                        Icon(painterResource(R.drawable.ms_do_not_disturb_on), contentDescription = null, tint = c.red, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.otp_remove), fontSize = 17.sp, color = c.red)
                    }
                }
            }

            SectionHeader(stringResource(R.string.custom_fields))
            val fields = draft.fields
            val rows = fields.size + 1
            fields.forEachIndexed { i, f ->
                GroupedRow(i, rows) {
                    Column(Modifier.weight(1f)) {
                        Row {
                            FormField(
                                f.key,
                                { v -> update(draft.copy(fields = fields.map { if (it.id == f.id) it.copy(key = v) else it })) },
                                stringResource(R.string.field_name),
                                fontSize = 13.sp,
                            )
                        }
                        Row {
                            FormField(
                                f.value,
                                { v -> update(draft.copy(fields = fields.map { if (it.id == f.id) it.copy(value = v) else it })) },
                                stringResource(R.string.value),
                                hidden = f.isProtected && f.id !in revealed,
                            )
                        }
                    }
                    if (f.isProtected) {
                        IconButton(onClick = { revealed = if (f.id in revealed) revealed - f.id else revealed + f.id }, modifier = Modifier.size(36.dp)) {
                            Icon(
                                painterResource(if (f.id in revealed) R.drawable.ms_visibility_off_outline else R.drawable.ms_visibility_outline),
                                contentDescription = stringResource(if (f.id in revealed) R.string.hide else R.string.show),
                                tint = c.accent,
                            )
                        }
                    }
                    IconButton(
                        onClick = { update(draft.copy(fields = fields.map { if (it.id == f.id) it.copy(isProtected = !it.isProtected) else it })) },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            painterResource(if (f.isProtected) R.drawable.ms_lock else R.drawable.ms_lock_open),
                            contentDescription = stringResource(if (f.isProtected) R.string.protected_field else R.string.not_protected_field),
                            tint = if (f.isProtected) c.accent else c.tertiaryText,
                        )
                    }
                    IconButton(onClick = { update(draft.copy(fields = fields.filter { it.id != f.id })) }, modifier = Modifier.size(36.dp)) {
                        Icon(painterResource(R.drawable.ms_do_not_disturb_on), contentDescription = stringResource(R.string.remove_field), tint = c.red)
                    }
                }
            }
            GroupedRow(fields.size, rows, onClick = { update(draft.withField()) }) {
                Icon(painterResource(R.drawable.ms_add_circle_outline), contentDescription = null, tint = c.accent, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.add_field), fontSize = 17.sp, color = c.accent)
            }
            SectionFooter(stringResource(R.string.custom_fields_footer))

            SectionHeader(stringResource(R.string.attachments))
            val files = draft.attachments
            files.forEachIndexed { i, a ->
                GroupedRow(i, files.size + 1, dividerStart = 52.dp) {
                    Icon(painterResource(R.drawable.ms_description_outline), contentDescription = null, tint = c.secondaryText, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(a.name, fontSize = 17.sp, color = c.text, maxLines = 1)
                        Text(Formatter.formatShortFileSize(context, a.data.size.toLong()), fontSize = 12.sp, color = c.secondaryText)
                    }
                    IconButton(onClick = { update(draft.copy(attachments = files.filter { it !== a })) }, modifier = Modifier.size(36.dp)) {
                        Icon(painterResource(R.drawable.ms_do_not_disturb_on), contentDescription = stringResource(R.string.remove_attachment, a.name), tint = c.red)
                    }
                }
            }
            GroupedRow(files.size, files.size + 1, onClick = { addFiles.launch(arrayOf("*/*")) }) {
                Icon(painterResource(R.drawable.ms_attach_file), contentDescription = null, tint = c.accent, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.add_attachment), fontSize = 17.sp, color = c.accent)
            }

            if (!note) NotesSection(draft.notes, isNote = false) { update(draft.copy(notes = it)) }

            SectionHeader(stringResource(R.string.tags))
            GroupedRow(0, 1) {
                FormField(draft.tags, { update(draft.copy(tags = it)) }, stringResource(R.string.tags_placeholder))
            }

            SectionHeader(stringResource(R.string.expiration))
            SwitchRow(stringResource(R.string.expires), draft.expires, 0, if (draft.expires) 2 else 1) { update(draft.copy(expires = it)) }
            if (draft.expires) {
                GroupedRow(1, 2, onClick = {
                    pickDateTime(context, draft.expiry) { update(draft.copy(expiry = it)) }
                }) {
                    Text(stringResource(R.string.expires_on), fontSize = 17.sp, color = c.text, modifier = Modifier.weight(1f))
                    Text(formatDate(draft.expiry), fontSize = 17.sp, color = c.accent)
                }
            }

            if (note && entry == null && !SpecialFolder.NOTES.contains(group, db, notesName)) {
                Spacer(Modifier.height(26.dp))
                GroupedRow(0, 1) {
                    Icon(painterResource(R.drawable.ms_folder_outline), contentDescription = null, tint = c.secondaryText, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.saved_in, SpecialFolder.NOTES.find(db, notesName)?.name ?: notesName), fontSize = 15.sp, color = c.secondaryText)
                }
            }

            Spacer(Modifier.height(40.dp))
        }
    }

    if (otpSetup) {
        OtpSetupDialog(draft.otp, issuer = draft.title, account = draft.userName, onDismiss = { otpSetup = false }) {
            update(draft.copy(otp = it))
            otpSetup = false
        }
    }
    if (iconPicker) {
        IconPickerDialog(db, draft.iconID, draft.customIconUUID, onDismiss = { iconPicker = false }) { id, custom ->
            update(draft.copy(iconID = id, customIconUUID = custom))
            iconPicker = false
        }
    }
    if (generator) {
        GeneratorDialog(onDismiss = { generator = false }) {
            update(draft.copy(password = it))
            showPassword = true
            generator = false
        }
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.discard_changes_title)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    close()
                }) { Text(stringResource(R.string.discard_changes), color = c.red) }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(R.string.keep_editing)) } },
        )
    }
    problem?.let { message ->
        AlertDialog(
            onDismissRequest = { problem = null },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { problem = null }) { Text(stringResource(R.string.ok)) } },
        )
    }
}

/** Android's date picker, then its time picker; [onPick] gets the chosen moment (local time). */
private fun pickDateTime(context: Context, start: Instant, onPick: (Instant) -> Unit) {
    val zone = ZoneId.systemDefault()
    val now = start.atZone(zone)
    DatePickerDialog(context, { _, year, month, day ->
        TimePickerDialog(context, { _, hour, minute ->
            onPick(ZonedDateTime.of(year, month + 1, day, hour, minute, 0, 0, zone).toInstant())
        }, now.hour, now.minute, DateFormat.is24HourFormat(context)).show()
    }, now.year, now.monthValue - 1, now.dayOfMonth).show()
}

/** "TOTP · 6 digits · 30 s", for the edit screen. */
@Composable
private fun otpSummary(otp: OTPConfig): String = when (val k = otp.kind) {
    OTPConfig.Kind.Steam -> "Steam"
    is OTPConfig.Kind.Hotp -> stringResource(R.string.otp_summary_hotp, otp.digits, k.counter)
    OTPConfig.Kind.Totp -> stringResource(R.string.otp_summary_totp, otp.digits, otp.period)
}

/** "Notes" (or "Note" for a secure note, taller and first on the screen). */
@Composable
internal fun NotesSection(notes: String, isNote: Boolean, onChange: (String) -> Unit) {
    SectionHeader(stringResource(if (isNote) R.string.note else R.string.notes))
    GroupedRow(0, 1) {
        FormField(
            notes,
            onChange,
            stringResource(if (isNote) R.string.note else R.string.notes),
            singleLine = false,
            capitalization = KeyboardCapitalization.Sentences,
            minHeight = if (isNote) 220.dp else 100.dp,
        )
    }
}

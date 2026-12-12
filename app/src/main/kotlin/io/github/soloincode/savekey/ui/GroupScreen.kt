// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.core.KPEntry
import io.github.soloincode.savekey.core.KPGroup
import io.github.soloincode.savekey.core.SpecialFolder
import io.github.soloincode.savekey.data.AppSettings
import io.github.soloincode.savekey.data.Screen
import io.github.soloincode.savekey.data.Session
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupScreen(uuid: UUID) {
    val context = LocalContext.current
    val c = SK.colors
    val db = Session.database ?: return
    val group = db.group(uuid)
    if (group == null) {
        LaunchedEffect(uuid) { Session.back(context) }
        return
    }
    var query by rememberSaveable(uuid) { mutableStateOf("") }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val isRoot = group === db.root
    val bin = db.recycleBin
    val isBin = group === bin
    // Session.changes: computed again after every edit, and part of each row's key so rows are
    // drawn again too (a group or entry is the same object after an edit or a merge).
    val changes = Session.changes
    // Groups by name with the Recycle Bin last, then entries by title, as on iPhone.
    val showBin = AppSettings.showRecycleBin
    val entrySort = AppSettings.entrySort
    val groups = remember(group, changes, showBin) {
        group.groups.filter { showBin || it !== bin }
            .sortedWith(compareBy<KPGroup> { it === bin }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }
    val entries = remember(group, changes, entrySort) { sortedEntries(group.entries) }
    val title = if (isRoot) db.meta.databaseName.ifEmpty { Session.ref?.displayName ?: group.name } else group.name
    val searching = query.isNotBlank()
    val results = remember(query, changes, entrySort) { if (searching) sortedEntries(db.search(query)) else emptyList() }
    val writable = Session.isWritable
    // Cards go in the Banking folder and notes in the Notes folder, as on iPhone.
    val bankingName = stringResource(R.string.group_banking)
    val notesName = stringResource(R.string.notes)
    val notesFolder = remember(changes) { SpecialFolder.NOTES.find(db, notesName) }
    val isBanking = remember(group, changes) { SpecialFolder.BANKING.contains(group, db, bankingName) }
    val isNotes = remember(group, changes) { SpecialFolder.NOTES.contains(group, db, notesName) }
    fun inNotes(e: KPEntry): Boolean {
        val folder = notesFolder ?: return false
        val parent = e.parent ?: return false
        return parent === folder || parent.isDescendantOf(folder)
    }
    val newEntry = { Session.push(Screen.EditEntry(null, group.uuid)) }
    val newCard = { Session.push(Screen.EditCard(null, if (isBanking) group.uuid else null)) }
    val newNote = { Session.push(Screen.EditEntry(null, group.uuid, note = true)) }
    var addMenu by remember { mutableStateOf(false) }
    var newGroup by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<KPGroup?>(null) }
    var deleting by remember { mutableStateOf<KPGroup?>(null) }
    var moving by remember { mutableStateOf<KPGroup?>(null) }
    var choosingIcon by remember { mutableStateOf<KPGroup?>(null) }
    var emptyingBin by remember { mutableStateOf(false) }
    var generator by remember { mutableStateOf(false) }

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        containerColor = c.background,
        topBar = {
            LargeTitleBar(
                title,
                scroll,
                navigation = {
                    // The top group shows the lock button where other groups show "back", as on iPhone.
                    if (isRoot) {
                        GlassButton(R.drawable.ms_lock, stringResource(R.string.lock)) { Session.lock(context) }
                    } else {
                        BackButton()
                    }
                },
                actions = {
                    if (writable && !isBin) {
                        Box {
                            GlassButton(R.drawable.ms_add, stringResource(R.string.add)) { addMenu = true }
                            DropdownMenu(expanded = addMenu, onDismissRequest = { addMenu = false }) {
                                @Composable
                                fun item(label: Int, icon: Int, action: () -> Unit) = DropdownMenuItem(
                                    text = { Text(stringResource(label)) },
                                    leadingIcon = { Icon(painterResource(icon), contentDescription = null) },
                                    onClick = {
                                        addMenu = false
                                        action()
                                    },
                                )
                                when {
                                    isNotes -> item(R.string.new_note, R.drawable.ms_sticky_note_2, newNote)
                                    isBanking -> {
                                        item(R.string.new_card, R.drawable.ms_credit_card, newCard)
                                        item(R.string.new_entry, R.drawable.ms_key_vertical, newEntry)
                                        item(R.string.new_note_in_notes, R.drawable.ms_sticky_note_2, newNote)
                                    }
                                    else -> {
                                        item(R.string.new_entry, R.drawable.ms_key_vertical, newEntry)
                                        item(R.string.new_card_in_banking, R.drawable.ms_credit_card, newCard)
                                        item(R.string.new_note_in_notes, R.drawable.ms_sticky_note_2, newNote)
                                    }
                                }
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.new_group)) },
                                    leadingIcon = { Icon(painterResource(R.drawable.ms_folder_outline), contentDescription = null) },
                                    onClick = {
                                        addMenu = false
                                        newGroup = true
                                    },
                                )
                            }
                        }
                    }
                    MoreMenu(
                        onEmptyBin = if (writable && isBin && (groups.isNotEmpty() || entries.isNotEmpty())) ({ emptyingBin = true }) else null,
                        onRename = if (writable && !isRoot && !isBin) ({ renaming = group }) else null,
                        onChangeIcon = if (writable && !isRoot && !isBin) ({ choosingIcon = group }) else null,
                        onGenerator = { generator = true },
                    )
                },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item { SaveBanner() }
            if (isRoot) item { SyncBanners() }
            item { SearchField(query) { query = it } }

            if (searching) {
                if (results.isEmpty()) {
                    item { CenteredNote(stringResource(R.string.no_matching_entries)) }
                } else {
                    item {
                        SectionHeader(
                            if (results.size == 1) stringResource(R.string.one_result)
                            else stringResource(R.string.n_results, results.size),
                        )
                    }
                    itemsIndexed(results, key = { _, e -> "r${e.uuid}/$changes" }) { i, e ->
                        EntryRow(e, db.meta.customIcon(e.customIconUUID), i, results.size, isNote = inNotes(e), showPath = true) {
                            Session.push(Screen.Entry(e.uuid))
                        }
                    }
                }
            } else {
                if (isRoot && (!writable || Session.openedReadOnly)) {
                    item { Spacer(Modifier.height(8.dp)) }
                    item {
                        GroupedRow(0, 1) {
                            Icon(painterResource(R.drawable.ms_lock), contentDescription = null, tint = c.secondaryText, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                stringResource(if (Session.openedReadOnly) R.string.opened_read_only else R.string.read_only_notice),
                                fontSize = 13.sp,
                                color = c.secondaryText,
                            )
                        }
                    }
                }
                if (groups.isEmpty() && entries.isEmpty()) {
                    item {
                        EmptyGroup(
                            isBin,
                            isNotes,
                            onNewNote = newNote.takeIf { writable && isNotes },
                            onNewCard = newCard.takeIf { writable && isBanking },
                            onNewEntry = newEntry.takeIf { writable && !isBin && !isNotes },
                        )
                    }
                }
                if (groups.isNotEmpty()) {
                    item { SectionHeader(stringResource(R.string.groups)) }
                    itemsIndexed(groups, key = { _, g -> "g${g.uuid}/$changes" }) { i, g ->
                        var menu by remember { mutableStateOf(false) }
                        Box {
                            GroupRow(
                                g, db.meta.customIcon(g.customIconUUID), i, groups.size,
                                onLongClick = if (writable) ({ menu = true }) else null,
                            ) { Session.push(Screen.Group(g.uuid)) }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                if (g !== bin) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.rename)) },
                                        leadingIcon = { Icon(painterResource(R.drawable.ms_edit), contentDescription = null) },
                                        onClick = {
                                            menu = false
                                            renaming = g
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.change_icon)) },
                                        leadingIcon = { Icon(painterResource(R.drawable.ms_image), contentDescription = null) },
                                        onClick = {
                                            menu = false
                                            choosingIcon = g
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.move)) },
                                        leadingIcon = { Icon(painterResource(R.drawable.ms_folder_outline), contentDescription = null) },
                                        onClick = {
                                            menu = false
                                            moving = g
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.delete), color = c.red) },
                                    leadingIcon = { Icon(painterResource(R.drawable.ms_delete), contentDescription = null, tint = c.red) },
                                    onClick = {
                                        menu = false
                                        deleting = g
                                    },
                                )
                            }
                        }
                    }
                }
                if (entries.isNotEmpty()) {
                    item { SectionHeader(stringResource(R.string.entries)) }
                    itemsIndexed(entries, key = { _, e -> "e${e.uuid}/$changes" }) { i, e ->
                        EntryRow(e, db.meta.customIcon(e.customIconUUID), i, entries.size, isNote = isNotes) { Session.push(Screen.Entry(e.uuid)) }
                    }
                }
            }
            item { Spacer(Modifier.height(40.dp)) }
        }
    }

    if (generator) GeneratorDialog(onDismiss = { generator = false })
    if (newGroup) {
        GroupNameDialog(stringResource(R.string.new_group), "", onDismiss = { newGroup = false }) { name ->
            newGroup = false
            db.createGroup(name, group)
            Session.commit(context)
        }
    }
    renaming?.let { g ->
        GroupNameDialog(stringResource(R.string.rename_group), g.name, onDismiss = { renaming = null }) { name ->
            renaming = null
            if (name != g.name) {
                g.name = name
                g.times.touch(modified = true)
                Session.commit(context)
            }
        }
    }
    moving?.let { g ->
        GroupPickerDialog(
            db,
            stringResource(R.string.move_to),
            current = g.parent,
            allowed = { it !== g && !it.isDescendantOf(g) },
            onDismiss = { moving = null },
        ) { target ->
            moving = null
            if (target !== g.parent && db.move(g, target)) Session.commit(context)
        }
    }
    choosingIcon?.let { g ->
        IconPickerDialog(db, g.iconID, g.customIconUUID, onDismiss = { choosingIcon = null }) { id, custom ->
            choosingIcon = null
            g.iconID = id
            g.customIconUUID = custom
            g.times.touch(modified = true)
            Session.commit(context)
        }
    }
    deleting?.let { g ->
        val permanent = g === bin || db.isInRecycleBin(g) || !db.meta.recycleBinEnabled
        ConfirmDialog(
            stringResource(R.string.delete_group_title, g.name.ifEmpty { stringResource(R.string.unnamed) }),
            stringResource(if (permanent) R.string.delete_group_permanent else R.string.delete_group_to_bin),
            stringResource(R.string.delete),
            onDismiss = { deleting = null },
        ) {
            deleting = null
            db.delete(g)
            Session.commit(context)
        }
    }
    if (emptyingBin) {
        ConfirmDialog(
            stringResource(R.string.empty_recycle_bin_title),
            stringResource(R.string.empty_recycle_bin_text),
            stringResource(R.string.empty_recycle_bin),
            onDismiss = { emptyingBin = false },
        ) {
            emptyingBin = false
            db.emptyRecycleBin()
            Session.commit(context)
        }
    }
}

/** The grey rounded search box under the title, like the iPhone's search bar. */
@Composable
fun SearchField(query: String, placeholder: String = stringResource(R.string.search_all_entries), onChange: (String) -> Unit) {
    val c = SK.colors
    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .fillMaxWidth()
            .height(44.dp)
            .background(c.searchFill, RoundedCornerShape(50))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ms_search), contentDescription = null, tint = c.secondaryText, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(6.dp))
        BasicTextField(
            value = query,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(fontSize = 17.sp, color = c.text),
            cursorBrush = SolidColor(c.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) Text(placeholder, fontSize = 17.sp, color = c.secondaryText)
                    inner()
                }
            },
        )
        if (query.isNotEmpty()) {
            IconButton(onClick = { onChange("") }, modifier = Modifier.size(28.dp)) {
                Icon(painterResource(R.drawable.ms_cancel), contentDescription = stringResource(R.string.clear_search), tint = c.tertiaryText, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** Shown in a group with nothing in it; in the Notes or Banking folder, with buttons to add one (as on iPhone). */
@Composable
private fun EmptyGroup(isRecycleBin: Boolean, isNotes: Boolean, onNewNote: (() -> Unit)?, onNewCard: (() -> Unit)?, onNewEntry: (() -> Unit)?) {
    val c = SK.colors
    Column(
        Modifier.fillMaxWidth().padding(top = 120.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            painterResource(
                when {
                    isRecycleBin -> R.drawable.ms_delete
                    isNotes -> R.drawable.ms_sticky_note_2
                    else -> R.drawable.ms_inbox_outline
                },
            ),
            contentDescription = null,
            tint = c.tertiaryText,
            modifier = Modifier.size(40.dp),
        )
        Text(
            stringResource(
                when {
                    isRecycleBin -> R.string.recycle_bin_is_empty
                    isNotes -> R.string.no_notes_yet
                    else -> R.string.this_group_is_empty
                },
            ),
            fontSize = 17.sp,
            color = c.secondaryText,
        )
        // Buttons only where the iPhone app shows them: in the Notes and Banking folders.
        if (onNewNote != null || onNewCard != null) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                onNewNote?.let { Button(onClick = it, colors = ButtonDefaults.buttonColors(containerColor = c.accent)) { Text(stringResource(R.string.add_note)) } }
                onNewCard?.let { Button(onClick = it, colors = ButtonDefaults.buttonColors(containerColor = c.accent)) { Text(stringResource(R.string.add_card)) } }
                if (onNewCard != null && onNewEntry != null) {
                    OutlinedButton(onClick = onNewEntry) { Text(stringResource(R.string.add_entry), color = c.accent) }
                }
            }
        }
    }
}

@Composable
private fun CenteredNote(text: String) {
    Box(Modifier.fillMaxWidth().padding(top = 80.dp), contentAlignment = Alignment.Center) {
        Text(text, fontSize = 17.sp, color = SK.colors.secondaryText)
    }
}

/**
 * The "⋯" menu of every group, as on iPhone: sort order, what can be done with this group, the
 * password generator, settings and locking.
 */
@Composable
private fun MoreMenu(onEmptyBin: (() -> Unit)?, onRename: (() -> Unit)?, onChangeIcon: (() -> Unit)?, onGenerator: () -> Unit) {
    val context = LocalContext.current
    val c = SK.colors
    var open by remember { mutableStateOf(false) }
    fun pick(action: () -> Unit) {
        open = false
        action()
    }
    Box {
        GlassButton(R.drawable.ms_more, stringResource(R.string.more)) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val sorts = listOf(
                AppSettings.EntrySort.TITLE to R.string.title,
                AppSettings.EntrySort.MODIFIED to R.string.last_modified,
                AppSettings.EntrySort.CREATED to R.string.created,
                AppSettings.EntrySort.USERNAME to R.string.username,
            )
            for ((sort, label) in sorts) {
                DropdownMenuItem(
                    text = { Text(stringResource(label)) },
                    leadingIcon = {
                        if (AppSettings.entrySort == sort) {
                            Icon(painterResource(R.drawable.ms_check), contentDescription = null)
                        } else {
                            Spacer(Modifier.size(24.dp))
                        }
                    },
                    onClick = { pick { AppSettings.changeEntrySort(sort) } },
                )
            }
            HorizontalDivider()
            if (onEmptyBin != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.empty_recycle_bin), color = c.red) },
                    leadingIcon = { Icon(painterResource(R.drawable.ms_delete), contentDescription = null, tint = c.red) },
                    onClick = { pick(onEmptyBin) },
                )
            }
            if (onRename != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.rename_group)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ms_edit), contentDescription = null) },
                    onClick = { pick(onRename) },
                )
            }
            if (onChangeIcon != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.change_icon)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ms_image), contentDescription = null) },
                    onClick = { pick(onChangeIcon) },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.password_generator)) },
                leadingIcon = { Icon(painterResource(R.drawable.ms_dice), contentDescription = null) },
                onClick = { pick(onGenerator) },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.database_settings)) },
                leadingIcon = { Icon(painterResource(R.drawable.ms_database), contentDescription = null) },
                onClick = { pick { Session.push(Screen.DatabaseSettings) } },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.app_settings)) },
                leadingIcon = { Icon(painterResource(R.drawable.ms_settings), contentDescription = null) },
                onClick = { pick { Session.push(Screen.Settings) } },
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.lock_database)) },
                leadingIcon = { Icon(painterResource(R.drawable.ms_lock), contentDescription = null) },
                onClick = { pick { Session.lock(context) } },
            )
        }
    }
}

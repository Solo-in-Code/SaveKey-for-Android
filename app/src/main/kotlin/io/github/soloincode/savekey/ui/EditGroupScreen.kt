// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.data.Session
import java.util.UUID

/**
 * Edits a group, or makes a new one in [parentUuid] when [uuid] is null, as on iPhone: icon,
 * name, notes, and whether its entries are included in search.
 */
@Composable
fun EditGroupScreen(uuid: UUID?, parentUuid: UUID) {
    val context = LocalContext.current
    val db = Session.database ?: return
    val group = uuid?.let { db.group(it) }
    val parent = db.group(parentUuid)
    if ((uuid != null && group == null) || parent == null || !Session.isWritable) {
        LaunchedEffect(uuid) { Session.pop() }
        return
    }
    var name by rememberSaveable { mutableStateOf(group?.name ?: "") }
    var notes by rememberSaveable { mutableStateOf(group?.notes ?: "") }
    // A new group takes its parent's icon (the folder icon at the top), as Database.createGroup does.
    var iconID by rememberSaveable { mutableIntStateOf(group?.iconID ?: if (parent === db.root) 48 else parent.iconID) }
    var customIcon by rememberSaveable { mutableStateOf(group?.customIconUUID?.toString()) }
    // 0 = inherit, 1 = yes, 2 = no (KeePass's EnableSearching).
    var search by rememberSaveable {
        mutableIntStateOf(
            when (group?.enableSearching) {
                null -> 0
                true -> 1
                false -> 2
            },
        )
    }
    var iconPicker by rememberSaveable { mutableStateOf(false) }
    val customIconUUID = customIcon?.let(UUID::fromString)
    val canSave = name.isNotBlank()

    fun save() {
        if (!canSave) return
        val target = group ?: db.createGroup(name.trim(), parent)
        val searching = when (search) {
            0 -> null
            1 -> true
            else -> false
        }
        val changed = group == null || target.name != name.trim() || target.notes != notes || target.iconID != iconID ||
            target.customIconUUID != customIconUUID || target.enableSearching != searching
        if (changed) {
            target.name = name.trim()
            target.notes = notes
            target.iconID = iconID
            target.customIconUUID = customIconUUID
            target.enableSearching = searching
            target.times.touch(modified = true)
            Session.commit(context)
        }
        Session.pop()
    }

    Scaffold(
        containerColor = SK.colors.background,
        topBar = {
            InlineTitleBar(
                stringResource(if (group == null) R.string.new_group else R.string.edit_group),
                navigation = { GlassButton(R.drawable.ms_close, stringResource(R.string.cancel)) { Session.pop() } },
                actions = { if (canSave) GlassButton(R.drawable.ms_check, stringResource(R.string.save)) { save() } },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            Spacer(Modifier.height(16.dp))
            GroupedRow(0, 1) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .clickable { iconPicker = true },
                ) {
                    KeePassIcon(iconID, db.meta.customIcon(customIconUUID), size = 40.dp)
                }
                Spacer(Modifier.width(12.dp))
                FormField(name, { name = it }, stringResource(R.string.group_name), capitalization = KeyboardCapitalization.Sentences)
            }
            NotesSection(notes, isNote = false) { notes = it }
            Spacer(Modifier.height(24.dp))
            PickerRow(
                stringResource(R.string.include_in_search), 0, 1,
                listOf(0 to stringResource(R.string.inherit), 1 to stringResource(R.string.yes), 2 to stringResource(R.string.no)),
                search,
            ) { search = it }
            Spacer(Modifier.height(40.dp))
        }
    }

    if (iconPicker) {
        IconPickerDialog(db, iconID, customIconUUID, onDismiss = { iconPicker = false }) { id, custom ->
            iconPicker = false
            iconID = id
            customIcon = custom?.toString()
        }
    }
}

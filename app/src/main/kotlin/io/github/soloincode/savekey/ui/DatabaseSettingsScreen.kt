// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.core.CompositeKey
import io.github.soloincode.savekey.core.SecurityDraft
import io.github.soloincode.savekey.core.updateGeneral
import io.github.soloincode.savekey.data.AppSettings
import io.github.soloincode.savekey.data.BiometricKeys
import io.github.soloincode.savekey.data.DatabaseStore
import io.github.soloincode.savekey.data.Screen
import io.github.soloincode.savekey.data.Session
import io.github.soloincode.savekey.data.Toasts

private const val MIB = 1024 * 1024

/** Database settings, as on iPhone: name, Recycle Bin, history, encryption, master key, information. */
@Composable
fun DatabaseSettingsScreen() {
    val context = LocalContext.current
    val c = SK.colors
    val db = Session.database ?: return
    val ref = Session.ref
    val writable = Session.isWritable
    val changes = Session.changes
    val meta = db.meta

    var name by rememberSaveable { mutableStateOf(meta.databaseName) }
    var description by rememberSaveable { mutableStateOf(meta.databaseDescription) }
    var defaultUserName by rememberSaveable { mutableStateOf(meta.defaultUserName) }
    var useBin by rememberSaveable { mutableStateOf(meta.recycleBinEnabled) }
    var historyItems by rememberSaveable { mutableIntStateOf(meta.historyMaxItems.coerceIn(0, 100)) }
    var historyMiB by rememberSaveable { mutableIntStateOf((meta.historyMaxSize / MIB).coerceIn(1, 100)) }
    val original = remember { SecurityDraft.from(db.settings) }
    var security by remember { mutableStateOf(original) }
    var emptyingBin by remember { mutableStateOf(false) }

    fun save() {
        val general = db.updateGeneral(name, description, defaultUserName, useBin, historyItems, historyMiB * MIB)
        when {
            security != original -> Session.updateSettings(context, security.makeSettings(db.settings))
            general -> Session.commit(context)
        }
        Session.back(context)
    }

    Scaffold(
        containerColor = c.background,
        topBar = {
            InlineTitleBar(
                stringResource(R.string.database_settings),
                navigation = { GlassButton(R.drawable.ms_close, stringResource(R.string.cancel)) { Session.back(context) } },
                actions = { if (writable) GlassButton(R.drawable.ms_check, stringResource(R.string.save)) { save() } },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState()),
        ) {
            if (!writable) SectionFooter(stringResource(R.string.read_only_notice))

            SectionHeader(stringResource(R.string.general))
            GroupedRow(0, 3) {
                FormField(name, { if (writable) name = it }, stringResource(R.string.database_name), capitalization = KeyboardCapitalization.Sentences)
            }
            GroupedRow(1, 3) {
                FormField(description, { if (writable) description = it }, stringResource(R.string.description), singleLine = false, capitalization = KeyboardCapitalization.Sentences)
            }
            GroupedRow(2, 3) {
                FormField(defaultUserName, { if (writable) defaultUserName = it }, stringResource(R.string.default_username), keyboard = KeyboardType.Email)
            }

            SectionHeader(stringResource(R.string.recycle_bin))
            val bin = db.recycleBin
            val binRows = if (bin != null && writable) 2 else 1
            SwitchRow(stringResource(R.string.use_recycle_bin), useBin, 0, binRows, enabled = writable) { useBin = it }
            if (bin != null && writable) {
                GroupedRow(1, binRows, onClick = { emptyingBin = true }) {
                    Text(stringResource(R.string.empty_recycle_bin), fontSize = 17.sp, color = c.red)
                }
            }
            SectionFooter(stringResource(R.string.recycle_bin_footer))

            SectionHeader(stringResource(R.string.history))
            StepperRow(
                stringResource(R.string.history_keep_versions, historyItems), 0, 2,
                canMinus = historyItems > 0, canPlus = historyItems < 100, enabled = writable,
                onMinus = { historyItems-- }, onPlus = { historyItems++ },
            )
            StepperRow(
                stringResource(R.string.history_max_size, historyMiB), 1, 2,
                canMinus = historyMiB > 1, canPlus = historyMiB < 100, enabled = writable,
                onMinus = { historyMiB-- }, onPlus = { historyMiB++ },
            )

            SecuritySection(security, enabled = writable) { security = it }

            SectionHeader(stringResource(R.string.master_key))
            GroupedRow(0, 1, onClick = if (writable) ({ Session.push(Screen.ChangeMasterKey) }) else null) {
                Text(stringResource(R.string.change_master_key_ellipsis), fontSize = 17.sp, color = if (writable) c.accent else c.tertiaryText, modifier = Modifier.weight(1f))
                Chevron()
            }

            SectionHeader(stringResource(R.string.information))
            // Recomputed when the database changes (merges, removing icons).
            val info = remember(changes) {
                listOf(
                    R.string.file to (ref?.name ?: ""),
                    R.string.format to db.settings.versionString,
                    R.string.entries to db.allEntries.size.toString(),
                    R.string.groups to (db.allGroups.size - 1).toString(),
                    R.string.master_key_changed to formatDate(meta.masterKeyChanged),
                )
            }
            val pruneRow = writable && meta.customIcons.isNotEmpty()
            val infoRows = info.size + if (pruneRow) 1 else 0
            info.forEachIndexed { i, (label, value) ->
                GroupedRow(i, infoRows) {
                    Text(stringResource(label), fontSize = 17.sp, color = c.text, modifier = Modifier.weight(1f))
                    Text(value, fontSize = 17.sp, color = c.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                }
            }
            if (pruneRow) {
                GroupedRow(info.size, infoRows, onClick = {
                    db.pruneUnusedCustomIcons()
                    Session.commit(context)
                }) {
                    Text(stringResource(R.string.remove_unused_icons), fontSize = 17.sp, color = c.accent)
                }
            }
            Spacer(Modifier.height(40.dp))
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

/**
 * "Change master key": a new password and/or key file. Saved at once; fingerprint unlock is set
 * up again for the new key with one fingerprint check, or turned off.
 */
@Composable
fun ChangeMasterKeyScreen() {
    val context = LocalContext.current
    val c = SK.colors
    val ref = Session.ref ?: return
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var keyFile by remember { mutableStateOf(KeyFileChoice()) }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val canChange = password == confirm && (password.isNotEmpty() || keyFile.data != null) && !working

    fun done() {
        working = false
        Toasts.show(context.getString(R.string.master_key_changed))
        Session.back(context)
    }

    fun change() {
        if (!canChange) return
        val key = try {
            CompositeKey.of(password.ifEmpty { null }, keyFile.data)
        } catch (e: Throwable) {
            error = describe(context, e) ?: throw e
            return
        }
        working = true
        Session.changeMasterKey(context, key)
        // The key file to offer when unlocking next time.
        val current = DatabaseStore.find(ref.uri.toString()) ?: ref
        val keyUri = keyFile.uri
        Session.updateRef(DatabaseStore.setKeyFile(current, if (AppSettings.rememberKeyFiles) keyUri else null))

        val uri = ref.uri.toString()
        if (!BiometricKeys.hasKey(context, uri)) return done()
        // The stored key is the old one: replace it (one fingerprint check), or turn fingerprint unlock off.
        BiometricKeys.delete(context, uri)
        val cipher = runCatching { BiometricKeys.encryptCipher(context) }.getOrNull() ?: return done()
        val bioName = BiometricKeys.name(context)
        Biometrics.prompt(
            context,
            title = context.getString(R.string.biometric_turn_on, bioName),
            subtitle = ref.displayName,
            negativeButton = context.getString(R.string.not_now),
            cipher = cipher,
        ) { result ->
            if (result is Biometrics.Result.Success) {
                runCatching { BiometricKeys.store(context, uri, result.cipher, key.rawKey) }
            }
            done()
        }
    }

    Scaffold(
        containerColor = c.background,
        topBar = {
            InlineTitleBar(
                stringResource(R.string.change_master_key),
                navigation = { GlassButton(R.drawable.ms_close, stringResource(R.string.cancel)) { Session.back(context) } },
                actions = {
                    if (working) {
                        CircularProgressIndicator(strokeWidth = 2.dp, color = c.accent, modifier = Modifier.padding(horizontal = 18.dp).size(22.dp))
                    } else if (canChange) {
                        GlassButton(R.drawable.ms_check, stringResource(R.string.change)) { change() }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState()),
        ) {
            KeyboardNotice()
            NewPasswordSection(
                header = stringResource(R.string.password),
                password = password,
                confirm = confirm,
                onPassword = { password = it },
                onConfirm = { confirm = it },
                footer = stringResource(R.string.master_password_footer),
                passwordLabel = stringResource(R.string.new_password),
            )
            KeyFileSection(keyFile) { keyFile = it }
            error?.let { SectionError(it) }
            Spacer(Modifier.height(40.dp))
        }
    }
}

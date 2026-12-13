// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.core.CompositeKey
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.Kdbx
import io.github.soloincode.savekey.core.PasswordGenerator
import io.github.soloincode.savekey.core.PasswordOptions
import io.github.soloincode.savekey.core.SecurityDraft
import io.github.soloincode.savekey.data.AppSettings
import io.github.soloincode.savekey.data.BiometricKeys
import io.github.soloincode.savekey.data.DatabaseRef
import io.github.soloincode.savekey.data.DatabaseSaver
import io.github.soloincode.savekey.data.DatabaseStore
import io.github.soloincode.savekey.data.Files
import io.github.soloincode.savekey.data.Session
import io.github.soloincode.savekey.data.Unlocked
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * "New database", as on iPhone: name, master password and/or key file, fingerprint unlock and,
 * if wanted, the encryption. The file is saved where the user chooses (on the phone, Google
 * Drive…), with starter groups and a sample entry, then opened.
 */
@Composable
fun NewDatabaseScreen() {
    val context = LocalContext.current
    val c = SK.colors
    val scope = rememberCoroutineScope()
    val defaultName = stringResource(R.string.passwords)
    var name by rememberSaveable { mutableStateOf(defaultName) }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var keyFile by remember { mutableStateOf(KeyFileChoice()) }
    var security by remember { mutableStateOf(SecurityDraft()) }
    var customize by rememberSaveable { mutableStateOf(false) }
    val bioAvailable = remember { BiometricKeys.isAvailable(context) }
    val bioName = remember { BiometricKeys.name(context) }
    var useBio by rememberSaveable { mutableStateOf(bioAvailable) }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<Created?>(null) }

    val canCreate = name.isNotBlank() && password == confirm && (password.isNotEmpty() || keyFile.data != null) && !working

    fun open(created: Created, ref: DatabaseRef) {
        working = false
        Session.unlocked(context, ref, Unlocked(created.database, created.key, created.hash))
    }

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val created = pending
        if (uri == null || created == null) {
            working = false // no place chosen
            return@rememberLauncherForActivityResult
        }
        pending = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) { Files.write(context, uri, created.data) }
                var ref = DatabaseStore.add(uri) ?: throw IllegalStateException(context.getString(R.string.not_a_keepass_file))
                val keyUri = keyFile.uri
                if (keyUri != null && AppSettings.rememberKeyFiles) ref = DatabaseStore.setKeyFile(ref, keyUri)
                ref = DatabaseStore.touch(ref)
                val cipher = if (useBio && bioAvailable) runCatching { BiometricKeys.encryptCipher(context) }.getOrNull() else null
                if (cipher == null) {
                    open(created, ref)
                    return@launch
                }
                val finalRef = ref
                Biometrics.prompt(
                    context,
                    title = context.getString(R.string.biometric_turn_on, bioName),
                    subtitle = finalRef.displayName,
                    negativeButton = context.getString(R.string.not_now),
                    cipher = cipher,
                ) { result ->
                    if (result is Biometrics.Result.Success) {
                        runCatching { BiometricKeys.store(context, finalRef.uri.toString(), result.cipher, created.key.rawKey) }
                    }
                    open(created, finalRef)
                }
            } catch (e: Throwable) {
                working = false
                error = describe(context, e) ?: throw e
            }
        }
    }

    // Starter groups and the sample entry in SaveKey's language, as on iPhone.
    val groups = listOf(
        stringResource(R.string.group_general) to 48,
        stringResource(R.string.group_email) to 19,
        stringResource(R.string.group_internet) to 1,
        stringResource(R.string.group_banking) to 37,
        stringResource(R.string.notes) to 7,
    )
    val sampleTitle = stringResource(R.string.sample_entry)
    val sampleNotes = stringResource(R.string.sample_entry_notes)

    fun create() {
        if (!canCreate) return
        error = null
        working = true
        val dbName = name.trim()
        val settings = security.makeSettings(null)
        val pw = password
        val kf = keyFile.data
        scope.launch {
            try {
                val created = withContext(Dispatchers.Default) {
                    val key = CompositeKey.of(pw.ifEmpty { null }, kf)
                    val db = Database.create(dbName, settings, groups)
                    val internet = db.root.groups.firstOrNull { it.iconID == 1 } ?: db.root
                    db.createEntry(internet).also { e ->
                        e.title = sampleTitle
                        e.userName = "user@example.com"
                        e.password = PasswordGenerator.generate(PasswordOptions())
                        e.url = "https://keepass.info"
                        e.notes = sampleNotes
                    }
                    val data = Kdbx.save(db, key)
                    Created(db, key, data, DatabaseSaver.sha256(data))
                }
                pending = created
                saver.launch(dbName.replace('/', '-') + ".kdbx")
            } catch (e: Throwable) {
                working = false
                error = describe(context, e) ?: throw e
            }
        }
    }

    Scaffold(
        containerColor = c.background,
        topBar = {
            InlineTitleBar(
                stringResource(R.string.new_database),
                navigation = { GlassButton(R.drawable.ms_close, stringResource(R.string.cancel)) { Session.back(context) } },
                actions = {
                    if (working) {
                        CircularProgressIndicator(strokeWidth = 2.dp, color = c.accent, modifier = Modifier.padding(horizontal = 18.dp).size(22.dp))
                    } else if (canCreate) {
                        GlassButton(R.drawable.ms_check, stringResource(R.string.create)) { create() }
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
            SectionHeader(stringResource(R.string.name))
            GroupedRow(0, 1) {
                FormField(name, { name = it }, stringResource(R.string.database_name), capitalization = KeyboardCapitalization.Sentences)
            }

            NewPasswordSection(
                header = stringResource(R.string.master_password),
                password = password,
                confirm = confirm,
                onPassword = { password = it },
                onConfirm = { confirm = it },
                footer = stringResource(R.string.master_password_footer),
                passwordLabel = stringResource(R.string.master_password),
            )

            KeyFileSection(keyFile) { keyFile = it }

            if (bioAvailable) {
                Spacer(Modifier.height(26.dp))
                SwitchRow(stringResource(R.string.unlock_with, bioName), useBio, 0, 1) { useBio = it }
            }

            Spacer(Modifier.height(26.dp))
            SwitchRow(stringResource(R.string.customize_encryption), customize, 0, 1) { customize = it }
            if (customize) {
                SecuritySection(security) { security = it }
            } else {
                SectionFooter(stringResource(R.string.default_encryption))
            }

            error?.let { SectionError(it) }
            Spacer(Modifier.height(40.dp))
        }
    }
}

/** A new database, saved in memory, waiting for the user to choose where the file goes. */
private class Created(val database: Database, val key: CompositeKey, val data: ByteArray, val hash: ByteArray)

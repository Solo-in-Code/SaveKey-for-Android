// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.core.CompositeKey
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.Kdbx
import io.github.soloincode.savekey.core.KdbxException
import io.github.soloincode.savekey.data.AppSettings
import io.github.soloincode.savekey.data.BiometricKeys
import io.github.soloincode.savekey.data.DatabaseSaver
import io.github.soloincode.savekey.data.DatabaseRef
import io.github.soloincode.savekey.data.DatabaseStore
import io.github.soloincode.savekey.data.FileProblem
import io.github.soloincode.savekey.data.Files
import io.github.soloincode.savekey.data.Session
import io.github.soloincode.savekey.data.Unlocked
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The unlock form. In the app, unlocking opens the database's top group; AutoFill passes its own
 * [onUnlocked] and title-bar buttons.
 */
@Composable
fun UnlockScreen(
    uri: String,
    onUnlocked: ((DatabaseRef, Unlocked) -> Unit)? = null,
    navigation: @Composable () -> Unit = { BackButton() },
    actions: @Composable RowScope.() -> Unit = {},
) {
    val context = LocalContext.current
    val ref = DatabaseStore.find(uri)
    if (ref == null) {
        LaunchedEffect(Unit) { Session.back(context) }
        return
    }
    val c = SK.colors
    val scope = rememberCoroutineScope()
    var password by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    // "Remember key files" (on by default, as on iPhone).
    var keyFile by remember { mutableStateOf(if (AppSettings.rememberKeyFiles) ref.keyFileUri else null) }
    var keyFileName by remember { mutableStateOf(if (AppSettings.rememberKeyFiles) ref.keyFileName else null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // The file was replaced, moved or renamed: choosing its folder fixes it (as on iPhone).
    var needsFolder by remember { mutableStateOf(false) }
    val inApp = onUnlocked == null
    // "Open read-only", remembered for each database (the app only; AutoFill uses the remembered choice).
    var readOnly by rememberSaveable { mutableStateOf(ref.opensReadOnly) }
    val chooseFolder = rememberFolderFlow(onFollowed = {
        error = null
        needsFolder = false
    })
    val focus = remember { FocusRequester() }
    val canUnlock = !busy && (password.isNotEmpty() || keyFile != null)
    val dbKey = ref.uri.toString()
    val bioAvailable = remember { BiometricKeys.isAvailable(context) }
    val bioName = remember { BiometricKeys.name(context) }
    var hasBioKey by remember { mutableStateOf(BiometricKeys.hasKey(context, dbKey)) }
    var useBio by rememberSaveable { mutableStateOf(hasBioKey) }
    var autoPrompted by rememberSaveable { mutableStateOf(false) }

    fun focusPassword() {
        try {
            focus.requestFocus()
        } catch (_: IllegalStateException) {
        }
    }

    fun finish(updated: DatabaseRef, unlocked: Unlocked) {
        password = ""
        busy = false
        if (onUnlocked != null) {
            onUnlocked(updated, unlocked)
        } else {
            Session.unlocked(context, DatabaseStore.setOpensReadOnly(updated, readOnly), unlocked)
        }
    }

    fun fail(e: Throwable) {
        error = describe(context, e) ?: throw e
        needsFolder = e is FileProblem
        busy = false
    }

    fun forgetBiometricKey(message: String?) {
        BiometricKeys.delete(context, dbKey)
        hasBioKey = false
        useBio = false
        error = message
    }

    /** After a password unlock with the switch on: one fingerprint check to store the key. */
    fun offerBiometrics(updated: DatabaseRef, unlocked: Unlocked) {
        val cipher = runCatching { BiometricKeys.encryptCipher(context) }.getOrNull()
        if (cipher == null) {
            finish(updated, unlocked)
            return
        }
        Biometrics.prompt(
            context,
            title = context.getString(R.string.biometric_turn_on, bioName),
            subtitle = ref.displayName,
            negativeButton = context.getString(R.string.not_now),
            cipher = cipher,
        ) { result ->
            if (result is Biometrics.Result.Success) {
                runCatching { BiometricKeys.store(context, dbKey, result.cipher, unlocked.key.rawKey) }
            }
            finish(updated, unlocked)
        }
    }

    val keyPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
        if (picked != null) {
            keyFile = picked
            keyFileName = Files.displayName(context, picked)
            error = null
        }
    }

    fun unlock() {
        if (!canUnlock) return
        busy = true
        error = null
        needsFolder = false
        val pw = password
        val keyUri = keyFile
        scope.launch {
            try {
                val unlocked = withContext(Dispatchers.IO) {
                    val data = DatabaseStore.read(ref)
                    val keyData = keyUri?.let { Files.readBytes(context, it) }
                    val (db, key) = open(data, pw, keyData)
                    Unlocked(db, key, DatabaseSaver.sha256(data))
                }
                // Key files are remembered unless "Remember key files" is off (as on iPhone).
                var updated = ref
                if (!AppSettings.rememberKeyFiles) {
                    if (ref.keyFileUri != null) updated = DatabaseStore.setKeyFile(ref, null)
                } else if (keyUri != ref.keyFileUri) {
                    updated = DatabaseStore.setKeyFile(ref, keyUri)
                }
                updated = DatabaseStore.touch(updated)
                when {
                    useBio && !hasBioKey && bioAvailable -> {
                        offerBiometrics(updated, unlocked)
                        return@launch
                    }
                    !useBio && hasBioKey -> forgetBiometricKey(null)
                }
                finish(updated, unlocked)
            } catch (e: Throwable) {
                fail(e)
            }
        }
    }

    fun unlockWithBiometrics() {
        if (busy) return
        error = null
        needsFolder = false
        val cipher = try {
            BiometricKeys.decryptCipher(context, dbKey)
        } catch (_: BiometricKeys.Invalidated) {
            forgetBiometricKey(context.getString(R.string.biometric_changed, bioName))
            return
        } catch (e: Exception) {
            error = e.message ?: e.javaClass.simpleName
            return
        }
        if (cipher == null) {
            forgetBiometricKey(null)
            return
        }
        busy = true
        Biometrics.prompt(
            context,
            title = context.getString(R.string.unlock_with, bioName),
            subtitle = ref.displayName,
            negativeButton = context.getString(R.string.use_password),
            cipher = cipher,
        ) { result ->
            when (result) {
                is Biometrics.Result.Cancelled -> {
                    busy = false
                    focusPassword()
                }
                is Biometrics.Result.Failed -> {
                    busy = false
                    error = result.message
                }
                is Biometrics.Result.Success -> scope.launch {
                    try {
                        val raw = BiometricKeys.load(context, dbKey, result.cipher)
                        val unlocked = withContext(Dispatchers.IO) {
                            try {
                                // fromRawKey copies the bytes, so wiping raw keeps the session's key intact.
                                val key = CompositeKey.fromRawKey(raw)
                                val data = DatabaseStore.read(ref)
                                Unlocked(Kdbx.open(data, key), key, DatabaseSaver.sha256(data))
                            } finally {
                                raw.fill(0)
                            }
                        }
                        finish(DatabaseStore.touch(ref), unlocked)
                    } catch (_: BiometricKeys.Invalidated) {
                        forgetBiometricKey(context.getString(R.string.biometric_changed, bioName))
                        busy = false
                    } catch (_: KdbxException.InvalidCredentials) {
                        // The master password was changed elsewhere since the key was stored.
                        forgetBiometricKey(context.getString(R.string.biometric_master_key_changed, bioName))
                        busy = false
                    } catch (e: Throwable) {
                        fail(e)
                    }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        // As on iPhone: the fingerprint prompt appears by itself when it is set up.
        if (hasBioKey && bioAvailable && !autoPrompted && AppSettings.autoPromptBiometrics) {
            autoPrompted = true
            unlockWithBiometrics()
        } else {
            focusPassword()
        }
    }

    Scaffold(
        containerColor = c.background,
        topBar = { InlineTitleBar(stringResource(R.string.unlock), navigation, actions) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState()),
        ) {
            KeyboardNotice()
            Spacer(Modifier.height(16.dp))
            // Header: lock tile, database name and file name
            GroupedRow(0, 1) {
                SymbolTile(R.drawable.ms_lock, size = 48.dp, tile = c.accent, symbol = Color.White, corner = 12.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                    Text(ref.displayName, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(ref.name, fontSize = 12.sp, color = c.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            SectionHeader(stringResource(R.string.master_key))
            GroupedRow(0, 2) {
                BasicTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        error = null
                    },
                    singleLine = true,
                    enabled = !busy,
                    textStyle = TextStyle(fontSize = 17.sp, color = c.text),
                    cursorBrush = SolidColor(c.accent),
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { unlock() }),
                    modifier = Modifier.weight(1f).focusRequester(focus),
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (password.isEmpty()) Text(stringResource(R.string.password), fontSize = 17.sp, color = c.tertiaryText)
                            inner()
                        }
                    },
                )
                IconButton(onClick = { showPassword = !showPassword }, modifier = Modifier.size(36.dp)) {
                    Icon(
                        painterResource(if (showPassword) R.drawable.ms_visibility_off_outline else R.drawable.ms_visibility_outline),
                        contentDescription = stringResource(if (showPassword) R.string.hide_password else R.string.show_password),
                        tint = c.secondaryText,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            GroupedRow(1, 2) {
                Icon(painterResource(R.drawable.ms_description_outline), contentDescription = null, tint = c.secondaryText, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    keyFileName ?: stringResource(R.string.no_key_file),
                    fontSize = 17.sp,
                    color = if (keyFileName == null) c.secondaryText else c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (keyFile != null) {
                    IconButton(onClick = {
                        keyFile = null
                        keyFileName = null
                    }, enabled = !busy, modifier = Modifier.size(36.dp)) {
                        Icon(painterResource(R.drawable.ms_cancel), contentDescription = stringResource(R.string.remove_key_file), tint = c.tertiaryText, modifier = Modifier.size(20.dp))
                    }
                }
                TextButton(onClick = { keyPicker.launch(arrayOf("*/*")) }, enabled = !busy) {
                    Text(stringResource(R.string.choose), fontSize = 17.sp, color = c.accent)
                }
            }

            if (inApp) {
                Spacer(Modifier.height(24.dp))
                GroupedRow(0, 1) {
                    Text(stringResource(R.string.open_read_only), fontSize = 17.sp, color = c.text, modifier = Modifier.weight(1f))
                    Switch(
                        checked = readOnly,
                        onCheckedChange = { readOnly = it },
                        enabled = !busy,
                        colors = SwitchDefaults.colors(checkedTrackColor = c.green, checkedThumbColor = Color.White, checkedBorderColor = c.green),
                    )
                }
            }

            if (bioAvailable) {
                Spacer(Modifier.height(24.dp))
                GroupedRow(0, 1) {
                    Text(stringResource(R.string.unlock_with, bioName), fontSize = 17.sp, color = c.text, modifier = Modifier.weight(1f))
                    Switch(
                        checked = useBio,
                        onCheckedChange = { useBio = it },
                        enabled = !busy,
                        colors = SwitchDefaults.colors(checkedTrackColor = c.green, checkedThumbColor = Color.White, checkedBorderColor = c.green),
                    )
                }
                SectionFooter(stringResource(R.string.biometric_footer, bioName))
            }

            error?.let { message ->
                Spacer(Modifier.height(24.dp))
                val rows = if (needsFolder) 2 else 1
                GroupedRow(0, rows) {
                    Icon(painterResource(R.drawable.ms_warning), contentDescription = null, tint = c.red, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(message, fontSize = 17.sp, color = c.red, modifier = Modifier.weight(1f))
                }
                if (needsFolder) {
                    if (inApp) {
                        GroupedRow(1, 2, onClick = if (busy) null else ({ chooseFolder(ref) })) {
                            Icon(painterResource(R.drawable.ms_folder_outline), contentDescription = null, tint = c.accent, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(stringResource(R.string.choose_folder), fontSize = 17.sp, color = c.accent)
                        }
                    } else {
                        GroupedRow(1, 2) {
                            Text(stringResource(R.string.open_savekey_to_choose_folder), fontSize = 15.sp, color = c.secondaryText)
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
            val buttons = if (hasBioKey && bioAvailable) 2 else 1
            GroupedRow(0, buttons, onClick = if (canUnlock) ({ unlock() }) else null) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (busy) {
                        androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = c.secondaryText)
                            Spacer(Modifier.width(10.dp))
                            Text(stringResource(R.string.unlocking), fontSize = 17.sp, color = c.secondaryText)
                        }
                    } else {
                        Text(
                            stringResource(R.string.unlock),
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (canUnlock) c.accent else c.tertiaryText,
                        )
                    }
                }
            }
            if (buttons == 2) {
                GroupedRow(1, 2, onClick = if (busy) null else ({ unlockWithBiometrics() })) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(painterResource(R.drawable.ms_fingerprint), contentDescription = null, tint = if (busy) c.tertiaryText else c.accent, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.unlock_with, bioName), fontSize = 17.sp, color = if (busy) c.tertiaryText else c.accent)
                        }
                    }
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

/**
 * Opens the database. With a key file and no password, tries "no password" first and then an
 * empty password, because some apps include an empty password alongside the key file (as on iOS).
 */
private fun open(data: ByteArray, password: String, keyData: ByteArray?): Pair<Database, CompositeKey> {
    fun with(key: CompositeKey) = Kdbx.open(data, key) to key
    if (password.isEmpty() && keyData != null) {
        return try {
            with(CompositeKey.of(null, keyData))
        } catch (_: KdbxException.InvalidCredentials) {
            with(CompositeKey.of("", keyData))
        }
    }
    return with(CompositeKey.of(password, keyData))
}

/** The message for an unlock error; null for errors that are bugs (cancellation, …) and must propagate. */
internal fun describe(context: Context, e: Throwable): String? = when (e) {
    is kotlinx.coroutines.CancellationException -> null
    is KdbxException -> e.message
    is FileProblem -> e.describe(context)
    is OutOfMemoryError -> context.getString(R.string.out_of_memory)
    is SecurityException, is java.io.IOException -> context.getString(R.string.file_unreachable)
    // Anything else (a damaged file the engine doesn't recognise) must not crash the app.
    is Exception -> e.message ?: e.javaClass.simpleName
    else -> null
}

// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.core.CompositeKey
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.Kdbx
import io.github.soloincode.savekey.core.KdbxException
import io.github.soloincode.savekey.data.DatabaseRef
import io.github.soloincode.savekey.data.DatabaseStore
import io.github.soloincode.savekey.data.Files
import io.github.soloincode.savekey.data.Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnlockScreen(uri: String) {
    val context = LocalContext.current
    val ref = DatabaseStore.find(uri)
    if (ref == null) {
        LaunchedEffect(Unit) { Session.back(context) }
        return
    }
    val scope = rememberCoroutineScope()
    var password by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var keyFile by remember { mutableStateOf(ref.keyFileUri) }
    var keyFileName by remember { mutableStateOf(ref.keyFileName) }
    var rememberKey by rememberSaveable { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }

    val keyPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
        if (picked != null) {
            keyFile = picked
            keyFileName = Files.displayName(context, picked)
        }
    }

    fun unlock() {
        if (busy || (password.isEmpty() && keyFile == null)) return
        busy = true
        error = null
        val pw = password
        val keyUri = keyFile
        scope.launch {
            try {
                val db = withContext(Dispatchers.IO) {
                    val data = Files.readBytes(context, ref.uri)
                    val keyData = keyUri?.let { Files.readBytes(context, it) }
                    open(data, pw, keyData)
                }
                var updated: DatabaseRef = ref
                val wanted = if (rememberKey) keyUri else null
                if (wanted != ref.keyFileUri) updated = DatabaseStore.setKeyFile(ref, wanted)
                DatabaseStore.touch(updated)
                password = ""
                Session.unlocked(updated, db)
            } catch (e: KdbxException) {
                error = e.message
            } catch (_: OutOfMemoryError) {
                error = context.getString(R.string.out_of_memory)
            } catch (_: SecurityException) {
                error = context.getString(R.string.file_unreachable)
            } catch (_: java.io.IOException) {
                error = context.getString(R.string.file_unreachable)
            } catch (e: Exception) {
                // Anything else (a damaged file the engine doesn't recognise) must not crash the app.
                error = e.message ?: e.javaClass.simpleName
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(Unit) {
        try {
            focus.requestFocus()
        } catch (_: IllegalStateException) {
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.unlock)) },
                navigationIcon = { BackButton() },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(R.string.unlock_named, ref.name),
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            OutlinedTextField(
                value = password,
                onValueChange = {
                    password = it
                    error = null
                },
                label = { Text(stringResource(R.string.password)) },
                singleLine = true,
                enabled = !busy,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { unlock() }),
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(
                            painterResource(if (showPassword) R.drawable.ic_visibility_off else R.drawable.ic_visibility),
                            contentDescription = stringResource(if (showPassword) R.string.hide_password else R.string.show_password),
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )

            // Key file
            Text(stringResource(R.string.key_file), style = MaterialTheme.typography.labelLarge)
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { keyPicker.launch(arrayOf("*/*")) }, enabled = !busy, modifier = Modifier.weight(1f)) {
                    Icon(painterResource(R.drawable.ic_attach_file), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        keyFileName ?: stringResource(R.string.choose_key_file),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (keyFile != null) {
                    IconButton(onClick = {
                        keyFile = null
                        keyFileName = null
                    }, enabled = !busy) {
                        Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.remove_key_file))
                    }
                }
            }
            if (keyFile != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = rememberKey, onCheckedChange = { rememberKey = it }, enabled = !busy)
                    Text(stringResource(R.string.remember_key_file), style = MaterialTheme.typography.bodyMedium)
                }
            }

            error?.let {
                Text(
                    stringResource(R.string.could_not_open_database) + "\n" + it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            Spacer(Modifier.height(4.dp))
            Button(
                onClick = { unlock() },
                enabled = !busy && (password.isNotEmpty() || keyFile != null),
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.unlocking))
                } else {
                    Text(stringResource(R.string.unlock))
                }
            }
        }
    }
}

/**
 * Opens the database. With a key file and no password, tries "no password" first and then an
 * empty password, because some apps include an empty password alongside the key file (as on iOS).
 */
private fun open(data: ByteArray, password: String, keyData: ByteArray?): Database {
    if (password.isEmpty() && keyData != null) {
        return try {
            Kdbx.open(data, CompositeKey.of(null, keyData))
        } catch (_: KdbxException.InvalidCredentials) {
            Kdbx.open(data, CompositeKey.of("", keyData))
        }
    }
    return Kdbx.open(data, CompositeKey.of(password, keyData))
}

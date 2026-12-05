// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.core.Cipher
import io.github.soloincode.savekey.core.KdfChoice
import io.github.soloincode.savekey.core.KeyFile
import io.github.soloincode.savekey.core.PasswordStrength
import io.github.soloincode.savekey.core.SecurityDraft
import io.github.soloincode.savekey.data.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.NumberFormat

/** A row with a label and − / + buttons, like an iOS stepper. */
@Composable
fun StepperRow(label: String, index: Int, count: Int, canMinus: Boolean, canPlus: Boolean, enabled: Boolean = true, onMinus: () -> Unit, onPlus: () -> Unit) {
    val c = SK.colors
    GroupedRow(index, count) {
        Text(label, fontSize = 17.sp, color = c.text, modifier = Modifier.weight(1f))
        val minus = enabled && canMinus
        val plus = enabled && canPlus
        TextButton(onClick = onMinus, enabled = minus) { Text("−", fontSize = 22.sp, color = if (minus) c.accent else c.tertiaryText) }
        TextButton(onClick = onPlus, enabled = plus) { Text("+", fontSize = 22.sp, color = if (plus) c.accent else c.tertiaryText) }
    }
}

/**
 * Encryption: cipher, key derivation and its cost, "Calibrate for 1 second", compression (the
 * iPhone app's SecuritySettingsSection).
 */
@Composable
fun SecuritySection(draft: SecurityDraft, enabled: Boolean = true, onChange: (SecurityDraft) -> Unit) {
    val c = SK.colors
    val scope = rememberCoroutineScope()
    var calibrating by remember { mutableStateOf(false) }
    val argon = draft.kdf != KdfChoice.AES
    val rows = if (argon) 7 else 5
    var row = 0

    SectionHeader(stringResource(R.string.security))
    PickerRow(stringResource(R.string.encryption), row++, rows, Cipher.entries.map { it to it.displayName }, draft.cipher) {
        if (enabled) onChange(draft.copy(cipher = it))
    }
    PickerRow(stringResource(R.string.key_derivation), row++, rows, KdfChoice.entries.map { it to it.displayName }, draft.kdf) {
        if (enabled) onChange(draft.copy(kdf = it))
    }
    if (argon) {
        StepperRow(
            stringResource(R.string.kdf_iterations, draft.iterations), row++, rows,
            canMinus = draft.iterations > 1, canPlus = draft.iterations < 100, enabled = enabled,
            onMinus = { onChange(draft.copy(iterations = draft.iterations - 1)) },
            onPlus = { onChange(draft.copy(iterations = draft.iterations + 1)) },
        )
        // As on iPhone: steps of 1 MiB up to 16 MiB, then 16 MiB.
        StepperRow(
            stringResource(R.string.kdf_memory, draft.memoryMiB), row++, rows,
            canMinus = draft.memoryMiB > 1, canPlus = draft.memoryMiB < 512, enabled = enabled,
            onMinus = { onChange(draft.copy(memoryMiB = (draft.memoryMiB - if (draft.memoryMiB <= 16) 1 else 16).coerceAtLeast(1))) },
            onPlus = { onChange(draft.copy(memoryMiB = (draft.memoryMiB + if (draft.memoryMiB < 16) 1 else 16).coerceAtMost(512))) },
        )
        StepperRow(
            stringResource(R.string.kdf_parallelism, draft.parallelism), row++, rows,
            canMinus = draft.parallelism > 1, canPlus = draft.parallelism < 8, enabled = enabled,
            onMinus = { onChange(draft.copy(parallelism = draft.parallelism - 1)) },
            onPlus = { onChange(draft.copy(parallelism = draft.parallelism + 1)) },
        )
    } else {
        val rounds = remember(draft.aesRounds) { NumberFormat.getIntegerInstance().format(draft.aesRounds) }
        StepperRow(
            stringResource(R.string.kdf_rounds, rounds), row++, rows,
            canMinus = draft.aesRounds > 1_000, canPlus = draft.aesRounds < 100_000_000, enabled = enabled,
            onMinus = { onChange(draft.copy(aesRounds = (draft.aesRounds - 500_000).coerceAtLeast(1_000))) },
            onPlus = { onChange(draft.copy(aesRounds = (draft.aesRounds + 500_000).coerceAtMost(100_000_000))) },
        )
    }
    GroupedRow(
        row++, rows,
        onClick = if (enabled && !calibrating) ({
            calibrating = true
            scope.launch {
                val result = withContext(Dispatchers.Default) { runCatching { draft.calibrated() }.getOrNull() }
                calibrating = false
                if (result != null) onChange(result)
            }
        }) else null,
    ) {
        Text(
            stringResource(R.string.calibrate),
            fontSize = 17.sp,
            color = if (enabled && !calibrating) c.accent else c.tertiaryText,
            modifier = Modifier.weight(1f),
        )
        if (calibrating) CircularProgressIndicator(strokeWidth = 2.dp, color = c.accent, modifier = Modifier.size(20.dp))
    }
    SwitchRow(stringResource(R.string.compression), draft.compression, row, rows, enabled = enabled) { onChange(draft.copy(compression = it)) }
    SectionFooter(stringResource(R.string.security_footer))
}

/** A key file for a new master key: an existing file, or a new one saved where the user chooses. */
data class KeyFileChoice(val data: ByteArray? = null, val name: String? = null, val uri: Uri? = null) {
    override fun equals(other: Any?) = other is KeyFileChoice && other.uri == uri && other.name == name && other.data.contentEquals(data)
    override fun hashCode() = (uri?.hashCode() ?: 0) * 31 + (name?.hashCode() ?: 0)
}

/** "Key file (optional)", as on iPhone. */
@Composable
fun KeyFileSection(choice: KeyFileChoice, onChange: (KeyFileChoice) -> Unit) {
    val context = LocalContext.current
    val c = SK.colors
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var generated by remember { mutableStateOf<ByteArray?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val data = withContext(Dispatchers.IO) { Files.readBytes(context, uri) }
                KeyFile.key(data) // checks it can be used
                error = null
                onChange(KeyFileChoice(data, Files.displayName(context, uri), uri))
            } catch (e: Throwable) {
                error = describe(context, e) ?: throw e
            }
        }
    }
    val creator = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val data = generated
        generated = null
        if (uri == null || data == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                withContext(Dispatchers.IO) { Files.write(context, uri, data) }
                error = null
                onChange(KeyFileChoice(data, Files.displayName(context, uri), uri))
            } catch (e: Throwable) {
                error = describe(context, e) ?: throw e
            }
        }
    }

    SectionHeader(stringResource(R.string.key_file_optional))
    GroupedRow(0, 3) {
        Icon(painterResource(R.drawable.ms_description_outline), contentDescription = null, tint = c.secondaryText, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            choice.name ?: stringResource(R.string.no_key_file),
            fontSize = 17.sp,
            color = if (choice.name == null) c.secondaryText else c.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (choice.data != null) {
            IconButton(onClick = { onChange(KeyFileChoice()) }, modifier = Modifier.size(36.dp)) {
                Icon(painterResource(R.drawable.ms_cancel), contentDescription = stringResource(R.string.remove_key_file), tint = c.tertiaryText, modifier = Modifier.size(20.dp))
            }
        }
    }
    GroupedRow(1, 3, onClick = { picker.launch(arrayOf("*/*")) }) {
        Text(stringResource(R.string.use_existing_key_file), fontSize = 17.sp, color = c.accent)
    }
    GroupedRow(2, 3, onClick = {
        generated = KeyFile.generate()
        creator.launch("SaveKey.keyx")
    }) {
        Text(stringResource(R.string.generate_key_file), fontSize = 17.sp, color = c.accent)
    }
    val e = error
    if (e != null) {
        SectionError(e)
    } else {
        SectionFooter(stringResource(R.string.key_file_footer))
    }
}

/** New password, confirmation and strength; [footer] is shown unless the two differ. */
@Composable
fun NewPasswordSection(
    header: String,
    password: String,
    confirm: String,
    onPassword: (String) -> Unit,
    onConfirm: (String) -> Unit,
    footer: String?,
    passwordLabel: String,
) {
    val c = SK.colors
    var show by remember { mutableStateOf(false) }
    SectionHeader(header)
    GroupedRow(0, 2) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FormField(password, onPassword, passwordLabel, hidden = !show, monospace = show)
                IconButton(onClick = { show = !show }, modifier = Modifier.size(36.dp)) {
                    Icon(
                        painterResource(if (show) R.drawable.ms_visibility_off_outline else R.drawable.ms_visibility_outline),
                        contentDescription = stringResource(if (show) R.string.hide_password else R.string.show_password),
                        tint = c.secondaryText,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            if (password.isNotEmpty()) {
                StrengthBar(PasswordStrength.estimateBits(password))
                Spacer(Modifier.height(6.dp))
            }
        }
    }
    GroupedRow(1, 2) {
        FormField(confirm, onConfirm, stringResource(R.string.confirm_password), hidden = !show, monospace = show)
    }
    when {
        confirm.isNotEmpty() && confirm != password -> SectionError(stringResource(R.string.passwords_dont_match))
        footer != null -> SectionFooter(footer)
    }
}

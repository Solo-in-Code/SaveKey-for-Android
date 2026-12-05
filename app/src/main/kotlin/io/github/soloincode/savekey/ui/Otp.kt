// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.journeyapps.barcodescanner.CaptureActivity
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.core.Base32
import io.github.soloincode.savekey.core.OTPConfig
import io.github.soloincode.savekey.data.AppLanguage
import java.time.Instant
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The live code, as on iPhone: grouped digits, a countdown ring that turns red in the last five
 * seconds, tap to copy (cleared after a minute like passwords). HOTP codes have "Next" instead.
 */
@Composable
fun OtpCode(config: OTPConfig, onAdvance: (() -> Unit)?) {
    val context = LocalContext.current
    val c = SK.colors
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(config) {
        while (true) {
            now = Instant.now()
            delay(1000 - System.currentTimeMillis() % 1000)
        }
    }
    val code = config.code(now)
    val remaining = config.remaining(now)
    val urgent = config.isTimeBased && remaining <= 5
    val label = stringResource(R.string.one_time_code)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { copySecret(context, label, config.code()) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            grouped(code),
            fontSize = 30.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
            color = if (urgent) c.red else c.text,
            modifier = Modifier.weight(1f),
        )
        if (config.isTimeBased) {
            val ring = if (urgent) c.red else c.accent
            val track = c.separator
            Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(34.dp)) {
                    val stroke = 4.dp.toPx()
                    val inset = stroke / 2
                    val arcSize = Size(size.width - stroke, size.height - stroke)
                    drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
                    drawArc(
                        ring, -90f, 360f * remaining / max(config.period, 1), false, Offset(inset, inset), arcSize,
                        style = Stroke(stroke, cap = StrokeCap.Round),
                    )
                }
                Text("$remaining", fontSize = 12.sp, color = c.text)
            }
        } else if (onAdvance != null) {
            TextButton(onClick = onAdvance) { Text(stringResource(R.string.next), color = c.accent) }
        }
        IconButton(onClick = { copySecret(context, label, config.code()) }) {
            Icon(painterResource(R.drawable.ms_content_copy), contentDescription = stringResource(R.string.copy_one_time_code), tint = c.accent)
        }
    }
}

private fun grouped(code: String): String =
    if (code.length == 6 || code.length == 8) code.substring(0, code.length / 2) + " " + code.substring(code.length / 2) else code

/**
 * Sets up a one-time password, as on iPhone: scan a QR code, choose a picture of one, paste an
 * otpauth:// link, or enter the secret by hand. [onSave] gets the settings.
 */
@Composable
fun OtpSetupDialog(initial: OTPConfig?, issuer: String, account: String, onDismiss: () -> Unit, onSave: (OTPConfig) -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        OtpSetupContent(initial, issuer, account, onDismiss, onSave)
    }
}

private enum class OtpType { TOTP, HOTP, STEAM }

@Composable
private fun OtpSetupContent(initial: OTPConfig?, defaultIssuer: String, defaultAccount: String, onDismiss: () -> Unit, onSave: (OTPConfig) -> Unit) {
    val context = LocalContext.current
    val c = SK.colors
    val scope = rememberCoroutineScope()
    var secret by remember { mutableStateOf(initial?.let { Base32.encode(it.secret) } ?: "") }
    var issuer by remember { mutableStateOf(initial?.issuer ?: defaultIssuer) }
    var account by remember { mutableStateOf(initial?.account ?: defaultAccount) }
    var type by remember {
        mutableStateOf(
            when (initial?.kind) {
                is OTPConfig.Kind.Hotp -> OtpType.HOTP
                OTPConfig.Kind.Steam -> OtpType.STEAM
                else -> OtpType.TOTP
            },
        )
    }
    var digits by remember { mutableStateOf(initial?.digits?.takeIf { it in listOf(6, 7, 8) } ?: 6) }
    var period by remember { mutableStateOf(initial?.period ?: 30) }
    var algorithm by remember { mutableStateOf(initial?.algorithm ?: OTPConfig.Algorithm.SHA1) }
    var counter by remember { mutableStateOf((initial?.kind as? OTPConfig.Kind.Hotp)?.counter ?: 0L) }
    var problem by remember { mutableStateOf<String?>(null) }

    /** Fills the form from a scanned or pasted link (or a bare secret). */
    fun take(text: String?): Boolean {
        val t = text?.trim().orEmpty()
        val config = OTPConfig.fromUri(t)
        if (config != null) {
            secret = Base32.encode(config.secret)
            if (config.issuer.isNotEmpty()) issuer = config.issuer
            if (config.account.isNotEmpty()) account = config.account
            type = when (config.kind) {
                is OTPConfig.Kind.Hotp -> OtpType.HOTP
                OTPConfig.Kind.Steam -> OtpType.STEAM
                else -> OtpType.TOTP
            }
            digits = config.digits.takeIf { it in listOf(6, 7, 8) } ?: 6
            period = config.period
            algorithm = config.algorithm
            counter = (config.kind as? OTPConfig.Kind.Hotp)?.counter ?: 0
            return true
        }
        if (t.isNotEmpty() && Base32.decode(t) != null) {
            secret = t
            return true
        }
        return false
    }

    val config: OTPConfig? = Base32.decode(secret)?.takeIf { it.isNotEmpty() }?.let {
        OTPConfig(
            secret = it,
            kind = when (type) {
                OtpType.TOTP -> OTPConfig.Kind.Totp
                OtpType.HOTP -> OTPConfig.Kind.Hotp(counter)
                OtpType.STEAM -> OTPConfig.Kind.Steam
            },
            digits = if (type == OtpType.STEAM) 5 else digits,
            period = period,
            algorithm = algorithm,
            issuer = issuer.trim(),
            account = account.trim(),
        )
    }

    val scan = rememberLauncherForActivityResult(ScanContract()) { result ->
        val text = result.contents ?: return@rememberLauncherForActivityResult
        if (!take(text)) problem = context.getString(R.string.otp_not_a_qr)
    }
    val picture = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) { readQr(context, uri) }
            if (!take(text)) problem = context.getString(R.string.otp_no_qr_in_image)
        }
    }

    Scaffold(
        containerColor = c.background,
        topBar = {
            InlineTitleBar(
                stringResource(R.string.one_time_password),
                navigation = { GlassButton(R.drawable.ms_close, stringResource(R.string.cancel), onDismiss) },
                actions = {
                    if (config != null) GlassButton(R.drawable.ms_check, stringResource(R.string.save)) { onSave(config) }
                },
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
            ActionRow(R.drawable.ms_qr_code_scanner, stringResource(R.string.otp_scan), 0, 3) {
                scan.launch(
                    ScanOptions()
                        .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                        .setPrompt(context.getString(R.string.otp_scan_prompt))
                        .setBeepEnabled(false)
                        .setOrientationLocked(false)
                        .setCaptureActivity(SecureCaptureActivity::class.java),
                )
            }
            ActionRow(R.drawable.ms_image, stringResource(R.string.otp_choose_picture), 1, 3) {
                picture.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            ActionRow(R.drawable.ms_content_paste, stringResource(R.string.otp_paste), 2, 3) {
                val clip = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
                val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
                if (text.isNullOrBlank()) {
                    problem = context.getString(R.string.otp_clipboard_empty)
                } else if (!take(text)) {
                    problem = context.getString(R.string.otp_clipboard_no_otp)
                }
            }

            SectionHeader(stringResource(R.string.otp_secret))
            GroupedRow(0, 1) {
                FormField(
                    secret,
                    { secret = it },
                    stringResource(R.string.otp_secret_placeholder),
                    hidden = true,
                    monospace = true,
                    capitalization = KeyboardCapitalization.Characters,
                )
            }
            if (secret.isNotBlank() && config == null) SectionFooter(stringResource(R.string.otp_secret_invalid))

            SectionHeader(stringResource(R.string.otp_label))
            GroupedRow(0, 2) { FormField(issuer, { issuer = it }, stringResource(R.string.otp_issuer)) }
            GroupedRow(1, 2) { FormField(account, { account = it }, stringResource(R.string.otp_account)) }

            SectionHeader(stringResource(R.string.otp_type))
            Segmented(
                listOf(OtpType.TOTP to "TOTP", OtpType.HOTP to "HOTP", OtpType.STEAM to "Steam"),
                selected = type,
                onSelect = { type = it },
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            if (type != OtpType.STEAM) {
                SectionHeader(stringResource(R.string.otp_settings))
                Segmented(listOf(6 to "6", 7 to "7", 8 to "8"), selected = digits, onSelect = { digits = it }, modifier = Modifier.padding(horizontal = 20.dp))
                Spacer(Modifier.height(8.dp))
                Segmented(
                    OTPConfig.Algorithm.entries.map { it to it.uriName },
                    selected = algorithm,
                    onSelect = { algorithm = it },
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                Spacer(Modifier.height(8.dp))
            }
            if (type == OtpType.HOTP) {
                Stepper(stringResource(R.string.otp_counter, counter), { counter = maxOf(0L, counter - 1) }, { counter += 1 })
            } else {
                Stepper(stringResource(R.string.otp_period, period), { period = max(15, period - 15) }, { period = minOf(300, period + 15) })
            }

            if (config != null) {
                SectionHeader(stringResource(R.string.otp_preview))
                GroupedRow(0, 1) { OtpCode(config, onAdvance = null) }
            }
            Spacer(Modifier.height(40.dp))
        }
    }
    problem?.let { message ->
        ConfirmDialog(stringResource(R.string.one_time_password), message, stringResource(R.string.ok), onDismiss = { problem = null }) { problem = null }
    }
}

@Composable
private fun ActionRow(icon: Int, label: String, index: Int, count: Int, onClick: () -> Unit) {
    val c = SK.colors
    GroupedRow(index, count, onClick = onClick) {
        Icon(painterResource(icon), contentDescription = null, tint = c.accent, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, fontSize = 17.sp, color = c.accent)
    }
}

@Composable
private fun Stepper(label: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    val c = SK.colors
    GroupedRow(0, 1) {
        Text(label, fontSize = 17.sp, color = c.text, modifier = Modifier.weight(1f))
        TextButton(onClick = onMinus) { Text("−", fontSize = 22.sp, color = c.accent) }
        TextButton(onClick = onPlus) { Text("+", fontSize = 22.sp, color = c.accent) }
    }
}

/** Reads a QR code from a picture; null if there is none. */
private fun readQr(context: Context, uri: Uri): String? = try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1200) sample *= 2
    val bitmap = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    }
    bitmap?.let { b ->
        val pixels = IntArray(b.width * b.height)
        b.getPixels(pixels, 0, b.width, 0, 0, b.width, b.height)
        val hints = mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE), DecodeHintType.TRY_HARDER to true)
        MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(b.width, b.height, pixels))), hints).text
    }
} catch (_: Exception) {
    null
} catch (_: OutOfMemoryError) {
    null
}

/** ZXing's scanner, with screenshots blocked like the rest of SaveKey (the QR code holds the secret). */
class SecureCaptureActivity : CaptureActivity() {
    // Settings → Language on Android 12 and older.
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLanguage.wrap(base))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        window.applyScreenProtection()
        super.onCreate(savedInstanceState)
    }
}

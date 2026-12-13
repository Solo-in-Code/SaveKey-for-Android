// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.autofill.AutofillManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.data.AppSettings
import io.github.soloincode.savekey.data.Toasts

/** The AutoFill section of Settings: "AutoFill · On" (tapping asks Android to make SaveKey the service) and copying codes. */
@Composable
fun AutofillSetting() {
    val context = LocalContext.current
    val c = SK.colors
    var enabled by remember { mutableStateOf(isSaveKeyAutofill(context)) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        enabled = isSaveKeyAutofill(context)
    }
    Column {
        SectionHeader(stringResource(R.string.password_autofill))
        val rows = if (isXiaomi) 3 else 2
        GroupedRow(0, rows, onClick = if (enabled) null else ({
            val intent = Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, Uri.parse("package:" + context.packageName))
            try {
                request.launch(intent)
            } catch (_: ActivityNotFoundException) {
                Toasts.show(context.getString(R.string.autofill_not_available))
            }
        })) {
            SymbolTile(R.drawable.ms_key_vertical, size = 30.dp, tile = c.iconTile, symbol = c.iconSymbol, corner = 7.dp)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.autofill), fontSize = 17.sp, color = c.text, modifier = Modifier.weight(1f))
            if (enabled) {
                Icon(painterResource(R.drawable.ms_check_circle), contentDescription = null, tint = c.green, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.autofill_on), fontSize = 17.sp, color = c.secondaryText)
            } else {
                Text(stringResource(R.string.autofill_turn_on), fontSize = 17.sp, color = c.accent)
            }
        }
        SwitchRow(stringResource(R.string.copy_otp_after_filling), AppSettings.autoFillCopiesOtp, 1, rows, onChange = AppSettings::changeAutoFillCopiesOtp)
        if (isXiaomi) {
            GroupedRow(2, rows, onClick = { openXiaomiPermissions(context) }) {
                Text(stringResource(R.string.xiaomi_popups), fontSize = 17.sp, color = c.text, modifier = Modifier.weight(1f))
                Chevron()
            }
        }
        SectionFooter(stringResource(R.string.autofill_footer))
        if (isXiaomi) SectionFooter(stringResource(R.string.xiaomi_popups_footer))
    }
}

/** Xiaomi, Redmi and POCO phones (MIUI, HyperOS). */
private val isXiaomi: Boolean = Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true)

/**
 * MIUI and HyperOS block the unlock screen that AutoFill opens until SaveKey may display pop-up
 * windows while running in the background: opens SaveKey's page of those permissions (or its app
 * info, if that page isn't there).
 */
private fun openXiaomiPermissions(context: Context) {
    val miui = Intent("miui.intent.action.APP_PERM_EDITOR")
        .setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")
        .putExtra("extra_pkgname", context.packageName)
    val appInfo = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName))
    for (intent in listOf(miui, appInfo)) {
        try {
            context.startActivity(intent)
            return
        } catch (_: Exception) {
        }
    }
}

private fun isSaveKeyAutofill(context: Context): Boolean {
    val manager = context.getSystemService(AutofillManager::class.java) ?: return false
    return manager.isAutofillSupported && manager.hasEnabledAutofillServices()
}

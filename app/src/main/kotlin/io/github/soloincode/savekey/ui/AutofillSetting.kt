// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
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
        GroupedRow(0, 2, onClick = if (enabled) null else ({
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
        SwitchRow(stringResource(R.string.copy_otp_after_filling), AppSettings.autoFillCopiesOtp, 1, 2, onChange = AppSettings::changeAutoFillCopiesOtp)
        SectionFooter(stringResource(R.string.autofill_footer))
    }
}

private fun isSaveKeyAutofill(context: Context): Boolean {
    val manager = context.getSystemService(AutofillManager::class.java) ?: return false
    return manager.isAutofillSupported && manager.hasEnabledAutofillServices()
}

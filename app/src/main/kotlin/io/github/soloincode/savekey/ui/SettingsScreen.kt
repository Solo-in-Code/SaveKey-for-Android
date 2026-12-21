// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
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
import io.github.soloincode.savekey.BuildConfig
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.data.AppLanguage
import io.github.soloincode.savekey.data.AppSettings
import io.github.soloincode.savekey.data.BiometricKeys
import io.github.soloincode.savekey.data.Toasts
import io.github.soloincode.savekey.data.WebsiteIcons

/** Settings, laid out like the iPhone app's. */
@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val c = SK.colors
    val bioAvailable = remember { BiometricKeys.isAvailable(context) }

    Scaffold(containerColor = c.background, topBar = { InlineTitleBar(stringResource(R.string.settings)) }) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            SectionHeader(stringResource(R.string.security))
            val securityRows = if (bioAvailable) 7 else 6
            var row = 0
            PickerRow(
                stringResource(R.string.clear_clipboard_after), row++, securityRows,
                AppSettings.clipboardTimeouts.map { it to if (it == 0) stringResource(R.string.never) else shortDuration(context, it) },
                AppSettings.clipboardTimeout, AppSettings::changeClipboardTimeout,
            )
            SwitchRow(stringResource(R.string.clear_clipboard_when_locking), AppSettings.clearClipboardOnLock, row++, securityRows, onChange = AppSettings::changeClearClipboardOnLock)
            PickerRow(
                stringResource(R.string.lock_in_background_after), row++, securityRows,
                AppSettings.lockTimeouts.map {
                    it to when (it) {
                        0 -> stringResource(R.string.immediately)
                        -1 -> stringResource(R.string.never)
                        else -> shortDuration(context, it)
                    }
                },
                AppSettings.lockTimeout, AppSettings::changeLockTimeout,
            )
            if (bioAvailable) {
                SwitchRow(
                    stringResource(R.string.prompt_biometrics_automatically, BiometricKeys.name(context)),
                    AppSettings.autoPromptBiometrics, row++, securityRows, onChange = AppSettings::changeAutoPromptBiometrics,
                )
            }
            SwitchRow(stringResource(R.string.remember_key_files), AppSettings.rememberKeyFiles, row++, securityRows, onChange = AppSettings::changeRememberKeyFiles)
            SwitchRow(stringResource(R.string.show_passwords_by_default), AppSettings.showPasswordsByDefault, row++, securityRows, onChange = AppSettings::changeShowPasswordsByDefault)
            SwitchRow(stringResource(R.string.allow_other_keyboards), AppSettings.allowOtherKeyboards, row, securityRows, onChange = AppSettings::changeAllowOtherKeyboards)
            SectionFooter(stringResource(R.string.allow_other_keyboards_footer))

            SectionHeader(stringResource(R.string.screen_protection))
            // Android tells apps about screen recording and sharing from Android 15 on.
            val canDetectRecording = Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM
            val screenRows = if (canDetectRecording) 2 else 1
            if (canDetectRecording) {
                SwitchRow(stringResource(R.string.hide_during_screen_sharing), AppSettings.hideDuringScreenSharing, 0, screenRows, onChange = AppSettings::changeHideDuringScreenSharing)
            }
            SwitchRow(stringResource(R.string.block_screenshots), AppSettings.blockScreenshots, screenRows - 1, screenRows, onChange = AppSettings::changeBlockScreenshots)
            if (canDetectRecording) SectionFooter(stringResource(R.string.hide_during_screen_sharing_footer))
            SectionFooter(stringResource(R.string.block_screenshots_footer))

            AutofillSetting()

            SectionHeader(stringResource(R.string.display))
            PickerRow(
                stringResource(R.string.appearance), 0, 3,
                listOf(
                    AppSettings.Appearance.SYSTEM to stringResource(R.string.appearance_automatic),
                    AppSettings.Appearance.LIGHT to stringResource(R.string.appearance_light),
                    AppSettings.Appearance.DARK to stringResource(R.string.appearance_dark),
                ),
                AppSettings.appearance, AppSettings::changeAppearance,
            )
            SwitchRow(stringResource(R.string.show_recycle_bin), AppSettings.showRecycleBin, 1, 3, onChange = AppSettings::changeShowRecycleBin)
            PickerRow(
                stringResource(R.string.sort_entries_by), 2, 3,
                listOf(
                    AppSettings.EntrySort.TITLE to stringResource(R.string.title),
                    AppSettings.EntrySort.MODIFIED to stringResource(R.string.last_modified),
                    AppSettings.EntrySort.CREATED to stringResource(R.string.created),
                    AppSettings.EntrySort.USERNAME to stringResource(R.string.username),
                ),
                AppSettings.entrySort, AppSettings::changeEntrySort,
            )

            SectionHeader(stringResource(R.string.language))
            val activity = context as? Activity
            PickerRow(
                stringResource(R.string.language), 0, 1,
                listOf<Pair<String?, String>>(null to stringResource(R.string.same_as_phone)) +
                    AppLanguage.supported.map { it to AppLanguage.displayName(it) },
                remember { AppLanguage.chosen(context) },
                { tag -> if (activity != null && tag != AppLanguage.chosen(context)) AppLanguage.choose(activity, tag) },
            )
            // Android 13+ also has it in Android Settings.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) SectionFooter(stringResource(R.string.language_footer))

            // As on iPhone: off by default, because each logo comes from that website.
            SectionHeader(stringResource(R.string.website_icons))
            val iconRows = if (AppSettings.showWebsiteIcons) 2 else 1
            SwitchRow(stringResource(R.string.show_website_icons), AppSettings.showWebsiteIcons, 0, iconRows, onChange = AppSettings::changeShowWebsiteIcons)
            if (AppSettings.showWebsiteIcons) {
                GroupedRow(1, 2, onClick = {
                    WebsiteIcons.clear(context)
                    Toasts.show(context.getString(R.string.downloaded_icons_deleted))
                }) {
                    Text(stringResource(R.string.delete_downloaded_icons), fontSize = 17.sp, color = c.red)
                }
            }
            SectionFooter(stringResource(R.string.website_icons_footer))

            SectionHeader(stringResource(R.string.about))
            GroupedRow(0, 1) {
                Text(stringResource(R.string.version), fontSize = 17.sp, color = c.text, modifier = Modifier.weight(1f))
                Text(BuildConfig.VERSION_NAME, fontSize = 17.sp, color = c.secondaryText)
            }
            SectionFooter(stringResource(R.string.about_kdbx))
            SectionFooter(stringResource(R.string.about_eff))

            SectionHeader(stringResource(R.string.license))
            SectionFooter(COPYRIGHT)
            SectionFooter(stringResource(R.string.about_free_software))
            SectionFooter(stringResource(R.string.about_logo))
            LinkRow(R.drawable.ms_description_outline, stringResource(R.string.view_the_license), 0, 2, "https://www.gnu.org/licenses/agpl-3.0.html")
            LinkRow(R.drawable.ms_code, stringResource(R.string.source_code), 1, 2, "https://github.com/Solo-in-Code/SaveKey-for-Android")
            Spacer(Modifier.height(40.dp))
        }
    }
}

private const val COPYRIGHT = "© 2026 the SaveKey contributors"

/** A row with the current choice; tapping it opens the list of choices (like an iOS menu picker). */
@Composable
internal fun <T> PickerRow(label: String, index: Int, count: Int, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    val c = SK.colors
    var open by remember { mutableStateOf(false) }
    Box {
        GroupedRow(index, count, onClick = { open = true }) {
            Text(label, fontSize = 17.sp, color = c.text, modifier = Modifier.weight(1f))
            Text(options.firstOrNull { it.first == selected }?.second.orEmpty(), fontSize = 17.sp, color = c.secondaryText)
            Chevron()
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for ((value, text) in options) {
                DropdownMenuItem(
                    text = { Text(text) },
                    trailingIcon = { if (value == selected) Icon(painterResource(R.drawable.ms_check), contentDescription = null, modifier = Modifier.size(20.dp)) },
                    onClick = {
                        open = false
                        onSelect(value)
                    },
                )
            }
        }
    }
}

@Composable
private fun LinkRow(icon: Int, label: String, index: Int, count: Int, url: String) {
    val context = LocalContext.current
    val c = SK.colors
    GroupedRow(index, count, onClick = { openUrl(context, url) }) {
        Icon(painterResource(icon), contentDescription = null, tint = c.accent, modifier = Modifier.size(22.dp))
        Spacer(Modifier.size(12.dp))
        Text(label, fontSize = 17.sp, color = c.accent, modifier = Modifier.weight(1f))
    }
}

private fun openUrl(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: ActivityNotFoundException) {
        Toasts.show(context.getString(R.string.no_browser))
    }
}

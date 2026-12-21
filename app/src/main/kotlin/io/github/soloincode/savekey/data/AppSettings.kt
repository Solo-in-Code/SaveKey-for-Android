// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.soloincode.savekey.core.KPEntry

/**
 * SaveKey's settings, with the iPhone app's defaults. Screens read them as Compose state, so a
 * change shows at once. Kept in SharedPreferences (no secrets).
 */
object AppSettings {
    enum class Appearance { SYSTEM, LIGHT, DARK }

    enum class EntrySort { TITLE, MODIFIED, CREATED, USERNAME }

    /** Clipboard timeouts offered, in seconds; 0 = never. */
    val clipboardTimeouts = listOf(10, 30, 60, 120, 300, 0)

    /** Lock timeouts offered, in seconds; 0 = immediately, -1 = never. */
    val lockTimeouts = listOf(0, 30, 60, 300, 900, 3600, -1)

    private lateinit var prefs: SharedPreferences

    var clipboardTimeout by mutableIntStateOf(60)
        private set
    var clearClipboardOnLock by mutableStateOf(true)
        private set
    var lockTimeout by mutableIntStateOf(60)
        private set
    var autoPromptBiometrics by mutableStateOf(true)
        private set
    var rememberKeyFiles by mutableStateOf(true)
        private set
    var showPasswordsByDefault by mutableStateOf(false)
        private set
    var blockScreenshots by mutableStateOf(true)
        private set
    var hideDuringScreenSharing by mutableStateOf(true)
        private set
    var allowOtherKeyboards by mutableStateOf(false)
        private set
    var showWebsiteIcons by mutableStateOf(false)
        private set
    var autoFillCopiesOtp by mutableStateOf(true)
        private set
    var appearance by mutableStateOf(Appearance.SYSTEM)
        private set
    var showRecycleBin by mutableStateOf(true)
        private set
    var entrySort by mutableStateOf(EntrySort.TITLE)
        private set

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)
        clipboardTimeout = prefs.getInt("clipboardTimeout", 60)
        clearClipboardOnLock = prefs.getBoolean("clearClipboardOnLock", true)
        lockTimeout = prefs.getInt("lockTimeout", 60)
        autoPromptBiometrics = prefs.getBoolean("autoPromptBiometrics", true)
        rememberKeyFiles = prefs.getBoolean("rememberKeyFiles", true)
        showPasswordsByDefault = prefs.getBoolean("showPasswords", false)
        blockScreenshots = prefs.getBoolean("blockScreenshots", true)
        hideDuringScreenSharing = prefs.getBoolean("hideDuringScreenCapture", true)
        allowOtherKeyboards = prefs.getBoolean("allowOtherKeyboards", false)
        showWebsiteIcons = prefs.getBoolean("showWebsiteIcons", false)
        autoFillCopiesOtp = prefs.getBoolean("autoFillCopiesOTP", true)
        appearance = runCatching { Appearance.valueOf(prefs.getString("appearance", null) ?: "") }.getOrDefault(Appearance.SYSTEM)
        showRecycleBin = prefs.getBoolean("showRecycleBin", true)
        entrySort = runCatching { EntrySort.valueOf(prefs.getString("entrySort", null) ?: "") }.getOrDefault(EntrySort.TITLE)
    }

    fun changeClipboardTimeout(v: Int) { clipboardTimeout = v; prefs.edit().putInt("clipboardTimeout", v).apply() }
    fun changeClearClipboardOnLock(v: Boolean) { clearClipboardOnLock = v; prefs.edit().putBoolean("clearClipboardOnLock", v).apply() }
    fun changeLockTimeout(v: Int) { lockTimeout = v; prefs.edit().putInt("lockTimeout", v).apply() }
    fun changeAutoPromptBiometrics(v: Boolean) { autoPromptBiometrics = v; prefs.edit().putBoolean("autoPromptBiometrics", v).apply() }
    fun changeRememberKeyFiles(v: Boolean) { rememberKeyFiles = v; prefs.edit().putBoolean("rememberKeyFiles", v).apply() }
    fun changeShowPasswordsByDefault(v: Boolean) { showPasswordsByDefault = v; prefs.edit().putBoolean("showPasswords", v).apply() }
    fun changeBlockScreenshots(v: Boolean) { blockScreenshots = v; prefs.edit().putBoolean("blockScreenshots", v).apply() }
    fun changeHideDuringScreenSharing(v: Boolean) { hideDuringScreenSharing = v; prefs.edit().putBoolean("hideDuringScreenCapture", v).apply() }
    fun changeAllowOtherKeyboards(v: Boolean) { allowOtherKeyboards = v; prefs.edit().putBoolean("allowOtherKeyboards", v).apply() }
    fun changeShowWebsiteIcons(v: Boolean) { showWebsiteIcons = v; prefs.edit().putBoolean("showWebsiteIcons", v).apply() }
    fun changeAutoFillCopiesOtp(v: Boolean) { autoFillCopiesOtp = v; prefs.edit().putBoolean("autoFillCopiesOTP", v).apply() }
    fun changeAppearance(v: Appearance) { appearance = v; prefs.edit().putString("appearance", v.name).apply() }
    fun changeShowRecycleBin(v: Boolean) { showRecycleBin = v; prefs.edit().putBoolean("showRecycleBin", v).apply() }
    fun changeEntrySort(v: EntrySort) { entrySort = v; prefs.edit().putString("entrySort", v.name).apply() }

    /** Entries in the chosen order; untitled entries last when sorting by title, as on iPhone. */
    fun sort(entries: List<KPEntry>): List<KPEntry> = when (entrySort) {
        EntrySort.TITLE -> entries.sortedWith(compareBy<KPEntry> { it.title.isEmpty() }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.title })
        EntrySort.MODIFIED -> entries.sortedByDescending { it.times.lastModification }
        EntrySort.CREATED -> entries.sortedByDescending { it.times.creation }
        EntrySort.USERNAME -> entries.sortedWith(compareBy<KPEntry> { it.userName.isEmpty() }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.userName })
    }
}

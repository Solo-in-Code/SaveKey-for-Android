// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.autofill

import android.app.assist.AssistStructure
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.autofill.AutofillManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.IntentCompat
import androidx.fragment.app.FragmentActivity
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.KPEntry
import io.github.soloincode.savekey.core.OTPConfig
import io.github.soloincode.savekey.core.UrlMatcher
import io.github.soloincode.savekey.data.AppLanguage
import io.github.soloincode.savekey.data.AppSettings
import io.github.soloincode.savekey.data.DatabaseStore
import io.github.soloincode.savekey.data.SecureClipboard
import io.github.soloincode.savekey.data.Session
import io.github.soloincode.savekey.ui.ConfirmDialog
import io.github.soloincode.savekey.ui.EntryRow
import io.github.soloincode.savekey.ui.GlassButton
import io.github.soloincode.savekey.ui.InlineTitleBar
import io.github.soloincode.savekey.ui.ProtectedContent
import io.github.soloincode.savekey.ui.SK
import io.github.soloincode.savekey.ui.SaveKeyTheme
import io.github.soloincode.savekey.ui.SearchField
import io.github.soloincode.savekey.ui.SectionFooter
import io.github.soloincode.savekey.ui.SectionHeader
import io.github.soloincode.savekey.ui.UnlockScreen
import io.github.soloincode.savekey.ui.applyScreenProtection
import io.github.soloincode.savekey.ui.sortedEntries

/**
 * Opened from the "SaveKey" suggestion: unlocks a database (if needed) and lets the user pick a
 * login. The chosen username and password go back to Android, which fills them in; they are
 * never put on the clipboard.
 */
class AutofillActivity : FragmentActivity() {
    // Settings → Language on Android 12 and older.
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLanguage.wrap(base))
    }

    private lateinit var form: LoginForm

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.applyScreenProtection()
        enableEdgeToEdge()
        val structure = IntentCompat.getParcelableExtra(intent, AutofillManager.EXTRA_ASSIST_STRUCTURE, AssistStructure::class.java)
        val parsed = structure?.let(LoginForm::parse)
        if (parsed == null) {
            setResult(RESULT_CANCELED)
            finish()
            return
        }
        form = parsed
        val label = Matching.label(this, form)
        setContent {
            SaveKeyTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    ProtectedContent(this) { AutofillRoot(form, label, onPick = ::fill, onCancel = ::cancel) }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        Session.onForeground(this)
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) Session.onBackground()
    }

    private fun fill(entry: KPEntry) {
        // Settings → Copy one-time code after filling (as on iPhone): ready to paste on the next screen.
        val otp = OTPConfig.from(entry)
        if (otp != null && AppSettings.autoFillCopiesOtp) {
            SecureClipboard.copy(this, otp.code(), sensitive = true)
            Toast.makeText(applicationContext, getString(R.string.copied, getString(R.string.one_time_code)), Toast.LENGTH_SHORT).show()
        }
        val dataset = Suggestions.login(this, entry, form, inlineSpec = null)
        setResult(RESULT_OK, Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, dataset))
        finish()
    }

    private fun cancel() {
        setResult(RESULT_CANCELED)
        finish()
    }
}

@Composable
private fun AutofillRoot(form: LoginForm, label: String, onPick: (KPEntry) -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    BackHandler { onCancel() }
    val close: @Composable () -> Unit = { GlassButton(R.drawable.ms_close, stringResource(R.string.cancel), onCancel) }
    var linking by remember { mutableStateOf<KPEntry?>(null) }

    /** For an app, a login it isn't linked to yet: offer to link it first (if the file can be changed). */
    fun pick(entry: KPEntry) {
        if (form.webDomain == null && Session.isWritable && !UrlMatcher.matchesApp(entry, form.packageName)) {
            linking = entry
        } else {
            onPick(entry)
        }
    }

    val db = Session.database
    if (db != null) {
        LoginList(db, form, label, close, ::pick)
    } else {
        AutofillUnlock(close) { unlocked ->
            // Exactly one login for this app or website: fill it straight away.
            Matching.matches(unlocked, form).singleOrNull()?.let(onPick)
        }
    }

    linking?.let { entry ->
        ConfirmDialog(
            stringResource(R.string.autofill_link_title, entry.title.ifEmpty { stringResource(R.string.no_title) }, label),
            stringResource(R.string.autofill_link_text, label),
            stringResource(R.string.autofill_link),
            confirmColor = SK.colors.accent,
            dismissLabel = stringResource(R.string.not_now),
            onDismiss = {
                linking = null
                onPick(entry)
            },
        ) {
            linking = null
            Matching.link(entry, form.packageName)
            Session.commit(context)
            onPick(entry)
        }
    }
}

/**
 * Chooses a database (the one used last, as on iPhone; the top-right button switches) and unlocks
 * it; [onUnlocked] runs after [Session.unlocked]. Shared by filling and saving logins.
 */
@Composable
internal fun AutofillUnlock(close: @Composable () -> Unit, onUnlocked: (Database) -> Unit) {
    val context = LocalContext.current
    val refs = DatabaseStore.databases
    if (refs.isEmpty()) {
        NoDatabases(close)
        return
    }
    var selected by rememberSaveable { mutableStateOf(refs.maxBy { it.lastOpened ?: 0L }.uri.toString()) }
    if (DatabaseStore.find(selected) == null) selected = refs.first().uri.toString()
    // A new form for each database, so a key file from one is not used for another.
    key(selected) {
        UnlockScreen(
            selected,
            onUnlocked = { ref, unlocked ->
                Session.unlocked(context, ref, unlocked)
                onUnlocked(unlocked.database)
            },
            navigation = close,
            actions = {
                if (refs.size > 1) {
                    var menu by remember { mutableStateOf(false) }
                    Box {
                        GlassButton(R.drawable.ms_database, stringResource(R.string.autofill_choose_database)) { menu = true }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            for (ref in refs) {
                                val uri = ref.uri.toString()
                                DropdownMenuItem(
                                    text = { Text(ref.displayName) },
                                    trailingIcon = { if (uri == selected) Icon(painterResource(R.drawable.ms_check_circle), contentDescription = null) },
                                    onClick = {
                                        menu = false
                                        selected = uri
                                    },
                                )
                            }
                        }
                    }
                }
            },
        )
    }
}

/** Logins for this app or website first, then all logins; or the search results. */
@Composable
private fun LoginList(db: Database, form: LoginForm, label: String, close: @Composable () -> Unit, onPick: (KPEntry) -> Unit) {
    val c = SK.colors
    var query by rememberSaveable { mutableStateOf("") }
    val suggested = remember(db) { Matching.suggestions(db, form, label) }
    val all = remember(db) { sortedEntries(db.searchableEntries.filter(Matching::canFill)) }
    val results = if (query.isBlank()) emptyList() else sortedEntries(db.search(query).filter(Matching::canFill))
    val title = db.meta.databaseName.ifEmpty { Session.ref?.displayName ?: db.root.name }

    Scaffold(containerColor = c.background, topBar = { InlineTitleBar(title, navigation = close) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item { SearchField(query) { query = it } }
            if (query.isNotBlank()) {
                if (results.isEmpty()) {
                    item { SectionFooter(stringResource(R.string.no_matching_entries)) }
                } else {
                    item { Spacer(Modifier.height(12.dp)) }
                    itemsIndexed(results, key = { _, e -> "r" + e.uuid }) { i, e -> LoginRow(db, e, i, results.size, onPick) }
                }
            } else {
                if (suggested.isNotEmpty()) {
                    item { SectionHeader(stringResource(R.string.autofill_suggested_for, label)) }
                    itemsIndexed(suggested, key = { _, e -> "s" + e.uuid }) { i, e -> LoginRow(db, e, i, suggested.size, onPick) }
                } else {
                    item { SectionFooter(stringResource(R.string.autofill_no_match, label)) }
                }
                item { SectionHeader(stringResource(R.string.autofill_all_logins)) }
                itemsIndexed(all, key = { _, e -> "a" + e.uuid }) { i, e -> LoginRow(db, e, i, all.size, onPick) }
            }
            item { Spacer(Modifier.height(40.dp)) }
        }
    }
}

@Composable
private fun LoginRow(db: Database, entry: KPEntry, index: Int, count: Int, onPick: (KPEntry) -> Unit) {
    val where = listOf(entry.userName, entry.path).filter { it.isNotEmpty() }.joinToString(" · ")
    EntryRow(entry, db.meta.customIcon(entry.customIconUUID), index, count, subtitle = where, copyMenu = false, chevron = false) {
        onPick(entry)
    }
}

@Composable
internal fun NoDatabases(close: @Composable () -> Unit) {
    val c = SK.colors
    Scaffold(containerColor = c.background, topBar = { InlineTitleBar(stringResource(R.string.app_name), navigation = close) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(32.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.autofill_no_databases_title), fontSize = 20.sp, color = c.text)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.autofill_no_databases_text), fontSize = 15.sp, color = c.secondaryText, textAlign = TextAlign.Center)
        }
    }
}

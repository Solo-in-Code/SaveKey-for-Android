// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.autofill

import android.content.Context
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.EntryDraft
import io.github.soloincode.savekey.core.KPEntry
import io.github.soloincode.savekey.core.UrlMatcher
import io.github.soloincode.savekey.data.AppLanguage
import io.github.soloincode.savekey.data.Session
import io.github.soloincode.savekey.data.Toasts
import io.github.soloincode.savekey.ui.Chevron
import io.github.soloincode.savekey.ui.FormField
import io.github.soloincode.savekey.ui.GlassButton
import io.github.soloincode.savekey.ui.GroupPickerDialog
import io.github.soloincode.savekey.ui.GroupedRow
import io.github.soloincode.savekey.ui.InlineTitleBar
import io.github.soloincode.savekey.ui.ProtectedContent
import io.github.soloincode.savekey.ui.SK
import io.github.soloincode.savekey.ui.SaveKeyTheme
import io.github.soloincode.savekey.ui.SectionFooter
import io.github.soloincode.savekey.ui.SectionHeader
import io.github.soloincode.savekey.ui.Segmented
import io.github.soloincode.savekey.ui.applyScreenProtection

/**
 * Opened after Android asked "Save to SaveKey?": unlocks a database if needed, then saves the
 * typed login as a new entry, or updates the password of the matching one.
 */
class SaveLoginActivity : FragmentActivity() {
    // Settings → Language on Android 12 and older.
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLanguage.wrap(base))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.applyScreenProtection()
        enableEdgeToEdge()
        val login = PendingLogin.get()
        if (login == null) {
            finish()
            return
        }
        val label = Matching.label(this, LoginForm(login.packageName, login.webDomain, emptyList(), emptyList()))
        setContent {
            SaveKeyTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    ProtectedContent(this) { SaveLoginRoot(login, label, onDone = ::finish) }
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

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) PendingLogin.clear()
    }
}

@Composable
private fun SaveLoginRoot(login: PendingLogin.Login, label: String, onDone: () -> Unit) {
    BackHandler { onDone() }
    val close: @Composable () -> Unit = { GlassButton(R.drawable.ms_close, stringResource(R.string.cancel), onDone) }
    val db = Session.database
    if (db == null) {
        AutofillUnlock(close) {}
    } else if (!Session.isWritable) {
        ReadOnly(close)
    } else {
        SaveLoginForm(db, login, label, close, onDone)
    }
}

private enum class Mode { UPDATE, NEW }

@Composable
private fun SaveLoginForm(db: Database, login: PendingLogin.Login, label: String, close: @Composable () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val c = SK.colors
    val form = remember { LoginForm(login.packageName, login.webDomain, emptyList(), emptyList()) }
    // A login for this app or website with the same username: offer to update its password.
    val existing: KPEntry? = remember(db) {
        Matching.matches(db, form).firstOrNull { it.userName.equals(login.username, ignoreCase = true) && login.username.isNotEmpty() }
    }
    var mode by remember { mutableStateOf(if (existing != null) Mode.UPDATE else Mode.NEW) }
    var title by remember { mutableStateOf(label.replaceFirstChar { it.uppercase() }) }
    var username by remember { mutableStateOf(login.username) }
    var password by remember { mutableStateOf(login.password) }
    var showPassword by remember { mutableStateOf(false) }
    var group by remember { mutableStateOf(existing?.parent ?: db.root.groups.firstOrNull { it.name == "Internet" } ?: db.root) }
    var choosingGroup by remember { mutableStateOf(false) }
    val website = login.webDomain?.let { "https://" + (UrlMatcher.host(it) ?: it) }

    fun save() {
        if (mode == Mode.UPDATE && existing != null) {
            EntryDraft.of(existing).copy(userName = username, password = password).saveEdit(existing, db)
            if (website == null && !UrlMatcher.matchesApp(existing, login.packageName)) Matching.link(existing, login.packageName)
        } else {
            EntryDraft.new(db).copy(
                title = title.trim(),
                userName = username,
                password = password,
                // For an app, its link is the URL, as KeePass2Android stores it.
                url = website ?: (UrlMatcher.ANDROID_APP_SCHEME + login.packageName),
            ).saveNew(group, db)
        }
        Session.commit(context)
        Toasts.show(context.getString(R.string.login_saved))
        onDone()
    }

    Scaffold(
        containerColor = c.background,
        topBar = {
            InlineTitleBar(
                stringResource(R.string.save_login),
                navigation = close,
                actions = { GlassButton(R.drawable.ms_check, stringResource(R.string.save)) { save() } },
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
            if (existing != null) {
                Segmented(
                    listOf(
                        Mode.UPDATE to stringResource(R.string.save_login_update),
                        Mode.NEW to stringResource(R.string.save_login_new),
                    ),
                    selected = mode,
                    onSelect = { mode = it },
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                if (mode == Mode.UPDATE) {
                    SectionFooter(stringResource(R.string.save_login_update_footer, existing.title.ifEmpty { stringResource(R.string.no_title) }))
                }
                Spacer(Modifier.height(8.dp))
            }

            if (mode == Mode.NEW) {
                SectionHeader(stringResource(R.string.title))
                GroupedRow(0, 2) {
                    FormField(title, { title = it }, stringResource(R.string.title), capitalization = KeyboardCapitalization.Sentences)
                }
                GroupedRow(1, 2, onClick = { choosingGroup = true }) {
                    Text(stringResource(R.string.group), fontSize = 17.sp, color = c.text, modifier = Modifier.weight(1f))
                    Text(
                        if (group === db.root) db.meta.databaseName.ifEmpty { group.name } else group.name,
                        fontSize = 17.sp,
                        color = c.secondaryText,
                    )
                    Chevron()
                }
            }

            SectionHeader(stringResource(R.string.credentials))
            GroupedRow(0, 3) {
                FormField(username, { username = it }, stringResource(R.string.username), keyboard = KeyboardType.Email)
            }
            GroupedRow(1, 3) {
                FormField(password, { password = it }, stringResource(R.string.password), hidden = !showPassword, monospace = true)
                IconButton(onClick = { showPassword = !showPassword }, modifier = Modifier.size(36.dp)) {
                    Icon(
                        painterResource(if (showPassword) R.drawable.ms_visibility_off_outline else R.drawable.ms_visibility_outline),
                        contentDescription = stringResource(if (showPassword) R.string.hide else R.string.show),
                        tint = c.accent,
                    )
                }
            }
            GroupedRow(2, 3) {
                Text(stringResource(if (website != null) R.string.website else R.string.app), fontSize = 17.sp, color = c.text, modifier = Modifier.weight(1f))
                Text(website ?: label, fontSize = 15.sp, color = c.secondaryText, maxLines = 1)
            }
            SectionFooter(
                stringResource(R.string.save_login_footer, db.meta.databaseName.ifEmpty { Session.ref?.displayName ?: "" }),
            )
            Spacer(Modifier.height(40.dp))
        }
    }

    if (choosingGroup) {
        GroupPickerDialog(db, stringResource(R.string.group), current = group, allowed = { true }, onDismiss = { choosingGroup = false }) {
            group = it
            choosingGroup = false
        }
    }
}

@Composable
private fun ReadOnly(close: @Composable () -> Unit) {
    val c = SK.colors
    Scaffold(containerColor = c.background, topBar = { InlineTitleBar(stringResource(R.string.save_login), navigation = close) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.save_login_read_only), fontSize = 16.sp, color = c.secondaryText, textAlign = TextAlign.Center)
        }
    }
}

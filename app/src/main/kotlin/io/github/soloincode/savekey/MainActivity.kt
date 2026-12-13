// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey

import android.content.Context
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.fragment.app.FragmentActivity
import io.github.soloincode.savekey.data.AppLanguage
import io.github.soloincode.savekey.data.AppSettings
import io.github.soloincode.savekey.data.DatabaseSaver
import io.github.soloincode.savekey.data.Screen
import io.github.soloincode.savekey.data.Session
import io.github.soloincode.savekey.ui.CardEditScreen
import io.github.soloincode.savekey.ui.ChangeMasterKeyScreen
import io.github.soloincode.savekey.ui.DatabaseSettingsScreen
import io.github.soloincode.savekey.ui.DatabasesScreen
import io.github.soloincode.savekey.ui.EditEntryScreen
import io.github.soloincode.savekey.ui.EditGroupScreen
import io.github.soloincode.savekey.ui.EntryScreen
import io.github.soloincode.savekey.ui.NewDatabaseScreen
import io.github.soloincode.savekey.ui.GroupScreen
import io.github.soloincode.savekey.ui.HistoryScreen
import io.github.soloincode.savekey.ui.ProtectedContent
import io.github.soloincode.savekey.ui.SamsungNoticeHost
import io.github.soloincode.savekey.ui.SaveKeyTheme
import io.github.soloincode.savekey.ui.SettingsScreen
import io.github.soloincode.savekey.ui.ToastHost
import io.github.soloincode.savekey.ui.UnlockScreen
import io.github.soloincode.savekey.ui.applyScreenProtection
import kotlinx.coroutines.delay

class MainActivity : FragmentActivity() {
    // Settings → Language on Android 12 and older.
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLanguage.wrap(base))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Blank in screenshots, screen recordings, casting, screen-reading assistants and the
        // recent-apps preview. Dialogs and menus inherit it from this window.
        window.applyScreenProtection()
        enableEdgeToEdge()
        setContent {
            SaveKeyTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    ProtectedContent(this) { AppRoot() }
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
        // Changing configuration (e.g. rotating) is not leaving the app.
        if (!isChangingConfigurations) Session.onBackground()
    }
}

@Composable
private fun AppRoot() {
    val context = LocalContext.current
    BackHandler(enabled = Session.backStack.size > 1) { Session.back(context) }
    // Settings → Block screenshots takes effect at once.
    val block = AppSettings.blockScreenshots
    LaunchedEffect(block) { (context as? android.app.Activity)?.window?.applyScreenProtection() }
    // While a database is open and SaveKey is on screen, follow changes saved elsewhere (as on iPhone).
    val db = Session.database
    if (db != null) {
        LaunchedEffect(db) {
            while (true) {
                delay(CHECK_INTERVAL_MS)
                if (Session.visible) DatabaseSaver.check(context)
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        when (val screen = Session.current) {
            Screen.Databases -> DatabasesScreen()
            is Screen.Unlock -> UnlockScreen(screen.uri)
            is Screen.Group -> GroupScreen(screen.uuid)
            is Screen.Entry -> EntryScreen(screen.uuid)
            is Screen.EditEntry -> EditEntryScreen(screen.uuid, screen.group, screen.note)
            is Screen.EditCard -> CardEditScreen(screen.uuid, screen.group)
            is Screen.History -> HistoryScreen(screen.uuid)
            is Screen.HistoryVersion -> EntryScreen(screen.uuid, version = screen.modified)
            is Screen.EditGroup -> EditGroupScreen(screen.uuid, screen.parent)
            Screen.Settings -> SettingsScreen()
            Screen.NewDatabase -> NewDatabaseScreen()
            Screen.DatabaseSettings -> DatabaseSettingsScreen()
            Screen.ChangeMasterKey -> ChangeMasterKeyScreen()
        }
        ToastHost()
        SamsungNoticeHost()
    }
}

/** How often the open database's file is checked for changes saved elsewhere. */
private const val CHECK_INTERVAL_MS = 10_000L

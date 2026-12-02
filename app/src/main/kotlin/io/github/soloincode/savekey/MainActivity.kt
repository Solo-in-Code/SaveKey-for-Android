// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import io.github.soloincode.savekey.data.ClipboardLog
import io.github.soloincode.savekey.data.DatabaseStore
import io.github.soloincode.savekey.data.Screen
import io.github.soloincode.savekey.data.Session
import io.github.soloincode.savekey.ui.DatabasesScreen
import io.github.soloincode.savekey.ui.EntryScreen
import io.github.soloincode.savekey.ui.GroupScreen
import io.github.soloincode.savekey.ui.SamsungNoticeHost
import io.github.soloincode.savekey.ui.SaveKeyTheme
import io.github.soloincode.savekey.ui.ToastHost
import io.github.soloincode.savekey.ui.UnlockScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Blank in screenshots, screen recordings, casting, screen-reading assistants and the
        // recent-apps preview. Dialogs and menus inherit it from this window.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        DatabaseStore.init(this)
        ClipboardLog.load(this)
        NativeArgon2.install()
        setContent {
            SaveKeyTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AppRoot()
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
    Box(Modifier.fillMaxSize()) {
        when (val screen = Session.current) {
            Screen.Databases -> DatabasesScreen()
            is Screen.Unlock -> UnlockScreen(screen.uri)
            is Screen.Group -> GroupScreen(screen.uuid)
            is Screen.Entry -> EntryScreen(screen.uuid)
        }
        ToastHost()
        SamsungNoticeHost()
    }
}

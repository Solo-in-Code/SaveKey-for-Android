// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey

import android.app.Application
import android.content.Context
import io.github.soloincode.savekey.data.AppLanguage
import io.github.soloincode.savekey.data.AppSettings
import io.github.soloincode.savekey.data.ClipboardLog
import io.github.soloincode.savekey.data.DatabaseStore
import io.github.soloincode.savekey.data.TemporaryFiles

/**
 * Start-up shared by everything that can start SaveKey: the app itself, AutoFill and the
 * clipboard timer. Nothing here reads a database.
 */
class SaveKeyApp : Application() {
    // Settings → Language on Android 12 and older.
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLanguage.wrap(base))
    }

    override fun onCreate() {
        super.onCreate()
        AppSettings.init(this)
        DatabaseStore.init(this)
        ClipboardLog.load(this)
        NativeArgon2.install()
        // Attachment copies left from a previous run (the app may have been stopped while unlocked).
        TemporaryFiles.clear(this)
    }
}

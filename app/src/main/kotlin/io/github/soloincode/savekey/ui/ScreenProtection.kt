// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import android.view.Window
import android.view.WindowManager
import io.github.soloincode.savekey.data.AppSettings

/**
 * Settings → Block screenshots (on by default): screenshots and screen recordings of SaveKey come
 * out blank, the app switcher shows no content, and screen sharing hides it. Call on every SaveKey
 * window, and again when the setting changes.
 */
fun Window.applyScreenProtection() {
    if (AppSettings.blockScreenshots) {
        addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    } else {
        clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
}

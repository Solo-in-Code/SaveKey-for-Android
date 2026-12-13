// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowManager
import io.github.soloincode.savekey.data.AppSettings

/**
 * Settings → Block screenshots (on by default): screenshots and screen recordings of SaveKey come
 * out blank, the app switcher shows no content, and screen sharing hides it. From Android 14 on,
 * SaveKey's content is also marked sensitive for accessibility, so only real accessibility tools
 * (such as TalkBack) can read it, not assistants that read the screen through accessibility.
 * Call on every SaveKey window, and again when the setting changes.
 */
fun Window.applyScreenProtection() {
    if (AppSettings.blockScreenshots) {
        addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    } else {
        clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        decorView.setAccessibilityDataSensitive(
            if (AppSettings.blockScreenshots) View.ACCESSIBILITY_DATA_SENSITIVE_YES else View.ACCESSIBILITY_DATA_SENSITIVE_AUTO,
        )
    }
}

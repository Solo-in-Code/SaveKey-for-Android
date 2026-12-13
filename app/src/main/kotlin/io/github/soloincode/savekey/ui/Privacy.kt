// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import android.content.Context
import android.content.pm.ApplicationInfo
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.data.AppSettings
import java.util.function.Consumer

/**
 * Wraps the content of each SaveKey window:
 * - every keyboard is asked not to learn or remember what is typed in SaveKey (incognito);
 * - with Settings › Hide during screen sharing, SaveKey shows only its logo while its window is
 *   recorded, shared or cast (Android 15 and later), as on iPhone.
 */
@Composable
fun ProtectedContent(activity: ComponentActivity, content: @Composable () -> Unit) {
    val recording = remember(activity) { ScreenRecording(activity) }
    DisposableEffect(activity) {
        activity.lifecycle.addObserver(recording)
        onDispose { activity.lifecycle.removeObserver(recording) }
    }
    IncognitoKeyboard {
        Box(Modifier.fillMaxSize()) {
            content()
            if (recording.recorded && AppSettings.hideDuringScreenSharing) ScreenShield()
        }
    }
}

/** Asks the keyboard not to learn from or remember what is typed (EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING). */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun IncognitoKeyboard(content: @Composable () -> Unit) {
    InterceptPlatformTextInput(
        interceptor = { request, nextHandler ->
            val incognito = object : PlatformTextInputMethodRequest {
                override fun createInputConnection(outAttributes: EditorInfo): InputConnection =
                    request.createInputConnection(outAttributes).also {
                        outAttributes.imeOptions = outAttributes.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                    }
            }
            nextHandler.startInputMethod(incognito)
        },
        content = content,
    )
}

/** Whether an activity's window is being recorded or shared, while it is started (Android 15 and later). */
private class ScreenRecording(private val activity: ComponentActivity) : DefaultLifecycleObserver {
    var recorded by mutableStateOf(false)
        private set

    private val callback = Consumer<Int> { recorded = it == WindowManager.SCREEN_RECORDING_STATE_VISIBLE }

    override fun onStart(owner: LifecycleOwner) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) start()
    }

    override fun onStop(owner: LifecycleOwner) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) stop()
    }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private fun start() {
        recorded = try {
            activity.windowManager.addScreenRecordingCallback(activity.mainExecutor, callback) ==
                WindowManager.SCREEN_RECORDING_STATE_VISIBLE
        } catch (_: SecurityException) {
            false
        }
    }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private fun stop() {
        try {
            activity.windowManager.removeScreenRecordingCallback(callback)
        } catch (_: Exception) {
        }
        recorded = false
    }
}

/** Covers SaveKey with its logo, and takes the touches, while the screen is recorded or shared. */
@Composable
private fun ScreenShield() {
    val c = SK.colors
    Box(
        Modifier
            .fillMaxSize()
            .background(c.background)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Image(painterResource(R.drawable.logo), contentDescription = null, modifier = Modifier.size(130.dp))
    }
}

/** The keyboard in use, when it didn't come with the phone (not a system app). */
object Keyboards {
    fun isOtherKeyboard(context: Context): Boolean = try {
        val id = Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        val imm = context.getSystemService(InputMethodManager::class.java)
        val info = imm?.enabledInputMethodList?.firstOrNull { it.id == id }
        val flags = info?.serviceInfo?.applicationInfo?.flags
        flags != null && flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
    } catch (_: Exception) {
        false
    }

    /** Opens Android's keyboard chooser. */
    fun showPicker(context: Context) {
        context.getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
    }
}

/**
 * Where a password is typed: a notice while a keyboard that didn't come with the phone is in use,
 * unless Settings › Allow other keyboards is on. Android can't refuse other keyboards as iOS does,
 * so SaveKey says so and offers the keyboard chooser.
 */
@Composable
fun KeyboardNotice() {
    val context = LocalContext.current
    val c = SK.colors
    var other by remember { mutableStateOf(Keyboards.isOtherKeyboard(context)) }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                other = Keyboards.isOtherKeyboard(context)
            }
        }
        val registered = try {
            context.contentResolver.registerContentObserver(Settings.Secure.getUriFor(Settings.Secure.DEFAULT_INPUT_METHOD), false, observer)
            true
        } catch (_: Exception) {
            false
        }
        onDispose { if (registered) context.contentResolver.unregisterContentObserver(observer) }
    }
    if (!other || AppSettings.allowOtherKeyboards) return
    Column {
        Spacer(Modifier.height(12.dp))
        GroupedRow(0, 1) {
            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ms_warning), contentDescription = null, tint = c.orange, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.other_keyboard_title), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.text)
                }
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.other_keyboard_text), fontSize = 14.sp, color = c.secondaryText)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { Keyboards.showPicker(context) }) { Text(stringResource(R.string.switch_keyboard), color = c.accent) }
                }
            }
        }
    }
}

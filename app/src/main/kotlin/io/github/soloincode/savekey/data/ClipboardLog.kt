// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.data

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Test builds only: what happened to the last copied secret (copied, countdown started, timer
 * fired, cleared or not), shown at the bottom of the Databases screen. It never records what was
 * copied. Kept on the phone so steps done while SaveKey was in the background are not lost.
 */
object ClipboardLog {
    private const val PREFS = "clipboard_log"
    private const val KEY = "lines"
    private const val MAX = 12

    val lines = mutableStateListOf<String>()
    private var loaded = false

    @Synchronized
    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val saved = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "") ?: ""
        lines.clear()
        lines.addAll(saved.split('\n').filter { it.isNotEmpty() })
    }

    @Synchronized
    fun add(context: Context, event: String) {
        load(context)
        val time = SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date())
        lines.add("$time  $event")
        while (lines.size > MAX) lines.removeAt(0)
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, lines.joinToString("\n")).apply()
    }

    @Synchronized
    fun clear(context: Context) {
        lines.clear()
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }
}

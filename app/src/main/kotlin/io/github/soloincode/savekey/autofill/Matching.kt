// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.autofill

import android.content.Context
import android.content.pm.PackageManager
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.KPEntry
import io.github.soloincode.savekey.core.UrlMatcher
import java.text.Normalizer
import java.util.Locale

/** Which logins belong to the app or website asking. */
object Matching {
    /**
     * Logins that fill without asking: for a website, entries whose URL matches its domain (as on
     * iPhone); for an app, entries linked to its exact package name.
     */
    fun matches(db: Database, form: LoginForm): List<KPEntry> {
        val found = form.webDomain?.let { UrlMatcher.matchingEntries(db, listOf(it)) }
            ?: UrlMatcher.matchingEntries(db, form.packageName)
        return found.filter(::canFill)
    }

    /**
     * Shown first in the list after unlocking: the [matches], then, for apps, entries whose title
     * contains the app's name. The user still chooses, so a look-alike app is never filled by itself.
     */
    fun suggestions(db: Database, form: LoginForm, label: String): List<KPEntry> {
        val exact = matches(db, form)
        if (form.webDomain != null || label.length < 3 || label == form.packageName) return exact
        val name = fold(label)
        val byTitle = db.searchableEntries.filter { canFill(it) && fold(it.title).contains(name) && it !in exact }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
        return exact + byTitle
    }

    /**
     * Links the entry to the app, so its login is offered there right away: an extra URL
     * `androidapp://package`, the way KeePass2Android (and KeePassXC's additional URLs) store it.
     */
    fun link(entry: KPEntry, packageName: String) {
        var n = 1
        while (entry.field("KP2A_URL_$n") != null) n++
        entry.setValue(UrlMatcher.ANDROID_APP_SCHEME + packageName, "KP2A_URL_$n")
        entry.times.touch(modified = true)
    }

    /** Entries with something to fill. */
    fun canFill(entry: KPEntry): Boolean = entry.userName.isNotEmpty() || entry.password.isNotEmpty()

    /** The website's domain, or the app's name (its package name if Android doesn't tell). */
    fun label(context: Context, form: LoginForm): String {
        form.webDomain?.let { return UrlMatcher.host(it) ?: it }
        return try {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(form.packageName, 0)).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            form.packageName
        }
    }

    private fun fold(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)
}

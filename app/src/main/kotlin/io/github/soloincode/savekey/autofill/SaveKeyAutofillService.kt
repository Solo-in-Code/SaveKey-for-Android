// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.autofill

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveInfo
import android.service.autofill.SaveRequest
import android.widget.inline.InlinePresentationSpec
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.data.AppLanguage
import io.github.soloincode.savekey.data.DatabaseStore
import io.github.soloincode.savekey.data.Session

/**
 * Offers SaveKey logins when another app or a website shows a sign-in form.
 *
 * - Locked: one suggestion, "SaveKey · Unlock to fill", which opens [AutofillActivity].
 * - Unlocked (within a minute of using SaveKey): the matching logins, which fill at once,
 *   followed by "SaveKey · Choose a login" for any other.
 *
 * - Password forms also get save information: after the user signs in or up by typing, Android
 *   asks "Save to SaveKey?", and [onSaveRequest] opens [SaveLoginActivity].
 */
class SaveKeyAutofillService : AutofillService() {
    // Settings → Language on Android 12 and older.
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLanguage.wrap(base))
    }


    override fun onFillRequest(request: FillRequest, cancellationSignal: CancellationSignal, callback: FillCallback) {
        val structure = request.fillContexts.lastOrNull()?.structure
        val form = structure?.let(LoginForm::parse)
        if (form == null || form.packageName == packageName || DatabaseStore.databases.isEmpty()) {
            callback.onSuccess(null)
            return
        }
        val specs: List<InlinePresentationSpec> =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) request.inlineSuggestionsRequest?.inlinePresentationSpecs.orEmpty() else emptyList()
        val maxChips = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) request.inlineSuggestionsRequest?.maxSuggestionCount ?: 0 else 0
        // Chip styles are given per position; the last one applies to the rest.
        fun spec(index: Int): InlinePresentationSpec? =
            if (index < maxChips && specs.isNotEmpty()) specs[minOf(index, specs.lastIndex)] else null

        Session.lockIfOverdue(this)
        val db = Session.database
        val response = FillResponse.Builder()
        var index = 0
        if (db != null) {
            // Keep the last chip for "Choose a login".
            val room = if (maxChips > 0) maxOf(maxChips - 1, 0) else MAX_LOGINS
            for (entry in Matching.matches(db, form).take(minOf(room, MAX_LOGINS))) {
                response.addDataset(Suggestions.login(this, entry, form, spec(index++)))
            }
        }
        val subtitle = getString(if (db == null) R.string.autofill_unlock_to_fill else R.string.autofill_choose_login)
        response.addDataset(Suggestions.open(this, form, subtitle, spec(index)))
        if (form.passwordIds.isNotEmpty()) {
            val type = SaveInfo.SAVE_DATA_TYPE_PASSWORD or (if (form.usernameIds.isNotEmpty()) SaveInfo.SAVE_DATA_TYPE_USERNAME else 0)
            val save = SaveInfo.Builder(type, form.passwordIds.toTypedArray())
                // Some apps move on without closing the screen: ask when the fields disappear too.
                .setFlags(SaveInfo.FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE)
            if (form.usernameIds.isNotEmpty()) save.setOptionalIds(form.usernameIds.toTypedArray())
            response.setSaveInfo(save.build())
        }
        callback.onSuccess(response.build())
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        // The username may have been on an earlier screen of the same sign-in: look at every one.
        val forms = request.fillContexts.mapNotNull { LoginForm.parse(it.structure) }
        val last = forms.lastOrNull()
        val password = forms.lastOrNull { it.password.isNotEmpty() }?.password.orEmpty()
        if (last == null || password.isEmpty() || last.packageName == packageName) {
            callback.onSuccess()
            return
        }
        PendingLogin.set(
            PendingLogin.Login(
                packageName = last.packageName,
                webDomain = last.webDomain,
                username = forms.lastOrNull { it.username.isNotEmpty() }?.username.orEmpty(),
                password = password,
            ),
        )
        val intent = Intent(this, SaveLoginActivity::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_CANCEL_CURRENT
            callback.onSuccess(PendingIntent.getActivity(this, ++requestCode, intent, flags).intentSender)
        } else {
            // Android 8: the service starts the screen itself.
            callback.onSuccess()
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private companion object {
        const val MAX_LOGINS = 5
        var requestCode = 0
    }
}

// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.autofill

import android.os.Build
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import android.widget.inline.InlinePresentationSpec
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.data.DatabaseStore
import io.github.soloincode.savekey.data.Session

/**
 * Offers SaveKey logins when another app or a website shows a sign-in form.
 *
 * - Locked: one suggestion, "SaveKey · Unlock to fill", which opens [AutofillActivity].
 * - Unlocked (within a minute of using SaveKey): the matching logins, which fill at once,
 *   followed by "SaveKey · Choose a login" for any other.
 *
 * Nothing is saved yet: SaveKey is read-only, so it never offers to save new logins.
 */
class SaveKeyAutofillService : AutofillService() {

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
        callback.onSuccess(response.build())
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        // Never asked for: SaveKey doesn't add save information to its responses.
        callback.onSuccess()
    }

    private companion object {
        const val MAX_LOGINS = 5
    }
}

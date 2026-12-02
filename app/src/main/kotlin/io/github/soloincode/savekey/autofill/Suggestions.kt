// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.autofill

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.graphics.drawable.Icon
import android.os.Build
import android.service.autofill.Dataset
import android.service.autofill.Field
import android.service.autofill.InlinePresentation
import android.service.autofill.Presentations
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import android.widget.inline.InlinePresentationSpec
import androidx.annotation.RequiresApi
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.v1.InlineSuggestionUi
import io.github.soloincode.savekey.MainActivity
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.core.KPEntry

/** Builds the suggestions SaveKey offers: one per login, and "SaveKey" to unlock or choose. */
object Suggestions {
    private var requestCode = 0

    /** A login that fills the form at once. */
    fun login(context: Context, entry: KPEntry, form: LoginForm, inlineSpec: InlinePresentationSpec?): Dataset {
        val title = entry.title.ifEmpty { context.getString(R.string.no_title) }
        val subtitle = entry.userName.ifEmpty { context.getString(R.string.autofill_no_username) }
        val builder = builder(context, title, subtitle, inlineSpec)
        for (id in form.usernameIds) setValue(builder, id, AutofillValue.forText(entry.userName))
        for (id in form.passwordIds) setValue(builder, id, AutofillValue.forText(entry.password))
        return builder.build()
    }

    /**
     * "SaveKey": opens [AutofillActivity] to unlock or to choose another login. The values are
     * filled only after that, from the activity's result.
     */
    fun open(context: Context, form: LoginForm, subtitle: String, inlineSpec: InlinePresentationSpec?): Dataset {
        val builder = builder(context, context.getString(R.string.app_name), subtitle, inlineSpec)
        for (id in form.allIds) setValue(builder, id, null)
        builder.setAuthentication(activitySender(context))
        return builder.build()
    }

    private fun activitySender(context: Context): IntentSender {
        val intent = Intent(context, AutofillActivity::class.java)
        // Mutable: Android adds the screen's structure to the intent when it starts the activity.
        val flags = PendingIntent.FLAG_CANCEL_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
        return PendingIntent.getActivity(context, ++requestCode, intent, flags).intentSender
    }

    @Suppress("DEPRECATION")
    private fun builder(context: Context, title: String, subtitle: String, inlineSpec: InlinePresentationSpec?): Dataset.Builder {
        val menu = menuItem(context, title, subtitle)
        val inline = if (inlineSpec != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) chip(context, title, subtitle, inlineSpec) else null
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                val p = Presentations.Builder().setMenuPresentation(menu)
                if (inline != null) p.setInlinePresentation(inline)
                Dataset.Builder(p.build())
            }
            else -> Dataset.Builder(menu).also {
                if (inline != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) it.setInlinePresentation(inline)
            }
        }
    }

    /** A null value leaves the field to be filled after authentication. */
    @Suppress("DEPRECATION")
    private fun setValue(builder: Dataset.Builder, id: AutofillId, value: AutofillValue?) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val field = Field.Builder()
            if (value != null) field.setValue(value)
            builder.setField(id, field.build())
        } else {
            builder.setValue(id, value)
        }
    }

    /** The drop-down item under the field. */
    private fun menuItem(context: Context, title: String, subtitle: String): RemoteViews =
        RemoteViews(context.packageName, R.layout.autofill_item).apply {
            setTextViewText(R.id.autofill_title, title)
            setTextViewText(R.id.autofill_subtitle, subtitle)
        }

    /** The chip above the keyboard (Android 11+, keyboards that support it). */
    @RequiresApi(Build.VERSION_CODES.R)
    private fun chip(context: Context, title: String, subtitle: String, spec: InlinePresentationSpec): InlinePresentation? {
        if (!UiVersions.getVersions(spec.style).contains(UiVersions.INLINE_UI_VERSION_1)) return null
        // Shown when the chip is long-pressed: opens SaveKey.
        val attribution = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val content = InlineSuggestionUi.newContentBuilder(attribution)
            .setTitle(title)
            .setSubtitle(subtitle)
            .setStartIcon(Icon.createWithResource(context, R.drawable.ic_autofill_key))
            .setContentDescription("$title, $subtitle")
            .build()
        return InlinePresentation(content.slice, spec, false)
    }
}

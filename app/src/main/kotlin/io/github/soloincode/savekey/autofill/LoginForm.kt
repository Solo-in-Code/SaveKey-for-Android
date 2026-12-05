// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.autofill

import android.app.assist.AssistStructure
import android.app.assist.AssistStructure.ViewNode
import android.text.InputType
import android.view.View
import android.view.autofill.AutofillId

/**
 * The sign-in fields found on another app's screen or a web page, and who is asking:
 * the app's package name and, in a browser, the website's domain.
 */
class LoginForm(
    val packageName: String,
    val webDomain: String?,
    val usernameIds: List<AutofillId>,
    val passwordIds: List<AutofillId>,
    /** What was typed in the fields (when saving a login); empty when asked to fill. */
    val username: String = "",
    val password: String = "",
) {
    val allIds: List<AutofillId> get() = usernameIds + passwordIds

    companion object {
        /** Finds the sign-in fields, or null if the screen has none to fill. */
        fun parse(structure: AssistStructure): LoginForm? {
            val packageName = structure.activityComponent?.packageName ?: return null
            val scan = Scan()
            for (i in 0 until structure.windowNodeCount) scan.visit(structure.getWindowNodeAt(i).rootViewNode)

            val passwords = scan.fields.filter { it.kind == Kind.PASSWORD }
            var usernames = scan.fields.filter { it.kind == Kind.USERNAME }
            // No field marked as a username: take the text field just before the first password field.
            if (usernames.isEmpty() && passwords.isNotEmpty()) {
                val firstPassword = scan.fields.indexOf(passwords.first())
                scan.fields.subList(0, firstPassword).lastOrNull { it.kind == Kind.TEXT }?.let { usernames = listOf(it) }
            }
            if (passwords.isEmpty() && usernames.isEmpty()) return null
            return LoginForm(
                packageName = packageName,
                webDomain = scan.webDomain,
                usernameIds = usernames.map { it.id }.distinct(),
                passwordIds = passwords.map { it.id }.distinct(),
                username = usernames.firstNotNullOfOrNull { it.value?.takeIf(String::isNotEmpty) }.orEmpty(),
                password = passwords.firstNotNullOfOrNull { it.value?.takeIf(String::isNotEmpty) }.orEmpty(),
            )
        }

        private enum class Kind { USERNAME, PASSWORD, TEXT }

        private class Field(val id: AutofillId, val kind: Kind, val value: String?)

        private class Scan {
            val fields = mutableListOf<Field>()
            var webDomain: String? = null

            fun visit(node: ViewNode) {
                node.webDomain?.takeIf { it.isNotBlank() && webDomain == null }?.let { webDomain = it.lowercase() }
                val id = node.autofillId
                if (id != null && node.autofillType == View.AUTOFILL_TYPE_TEXT && node.visibility == View.VISIBLE) {
                    val value = node.autofillValue?.takeIf { it.isText }?.textValue?.toString()
                    classify(node)?.let { fields.add(Field(id, it, value)) }
                }
                for (i in 0 until node.childCount) visit(node.getChildAt(i))
            }
        }

        private val passwordWords = listOf("password", "passwort", "contraseña", "contrasena", "senha", "mot de passe", "motdepasse", "passcode", "pwd")
        private val usernameWords = listOf("username", "user name", "userid", "user_id", "login", "email", "e-mail", "usuario", "utilisateur", "benutzer", "account")

        /** What kind of field the node is, or null if it is not a text field to fill. */
        private fun classify(node: ViewNode): Kind? {
            // 1. Hints set by the app or by the page's autocomplete attribute.
            val hints = node.autofillHints.orEmpty().map { it.lowercase() }
            if (hints.any { "new" in it && "password" in it }) return null // a sign-up or change-password field
            if (hints.any { "password" in it }) return Kind.PASSWORD
            if (hints.any { it == View.AUTOFILL_HINT_USERNAME.lowercase() || it == View.AUTOFILL_HINT_EMAIL_ADDRESS.lowercase() || it == "email" || it == "username" }) {
                return Kind.USERNAME
            }

            // 2. Web pages: the input element's attributes.
            node.htmlInfo?.let { html ->
                if (!html.tag.equals("input", ignoreCase = true)) return null
                val attrs = html.attributes.orEmpty().associate { it.first.lowercase() to (it.second ?: "").lowercase() }
                val type = attrs["type"] ?: "text"
                val autocomplete = attrs["autocomplete"] ?: ""
                if ("new-password" in autocomplete) return null
                if (type == "password") return Kind.PASSWORD
                if (type !in setOf("text", "email", "tel", "")) return null
                if (type == "email" || autocomplete.contains("username") || autocomplete.contains("email")) return Kind.USERNAME
                val names = listOf(attrs["name"], attrs["id"], attrs["placeholder"], attrs["aria-label"]).joinToString(" ") { it ?: "" }
                if (usernameWords.any { it in names }) return Kind.USERNAME
                return Kind.TEXT
            }

            // 3. App fields: the input type.
            val type = node.inputType
            val cls = type and InputType.TYPE_MASK_CLASS
            val variation = type and InputType.TYPE_MASK_VARIATION
            if (cls == InputType.TYPE_CLASS_TEXT) {
                when (variation) {
                    InputType.TYPE_TEXT_VARIATION_PASSWORD,
                    InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
                    InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD -> return Kind.PASSWORD
                    InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                    InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> return Kind.USERNAME
                }
            }
            if (cls == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD) return Kind.PASSWORD
            if (cls != InputType.TYPE_CLASS_TEXT || !isEditText(node)) return null

            // 4. The field's resource name and hint text.
            val words = listOf(node.idEntry, node.hint, node.contentDescription?.toString()).joinToString(" ") { (it ?: "").lowercase() }
            if (passwordWords.any { it in words }) return Kind.PASSWORD
            if (usernameWords.any { it in words }) return Kind.USERNAME
            return Kind.TEXT
        }

        private fun isEditText(node: ViewNode): Boolean {
            val cls = node.className ?: return true
            return "EditText" in cls || "TextInput" in cls || "TextField" in cls
        }
    }
}

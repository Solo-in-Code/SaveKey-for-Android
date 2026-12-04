// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.autofill

/**
 * A login typed in another app, waiting for [SaveLoginActivity]. Kept in memory only (not in the
 * intent, which Android may keep); cleared when the save screen closes.
 */
object PendingLogin {
    class Login(val packageName: String, val webDomain: String?, val username: String, val password: String)

    private var login: Login? = null

    fun set(value: Login) {
        login = value
    }

    fun get(): Login? = login

    fun clear() {
        login = null
    }
}

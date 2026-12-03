// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EntryDraftTest {
    private fun db() = Database.create("Draft", DatabaseSettings(kdf = KdfParameters.Aes(1000, SecureRandom.bytes(32))))

    @Test
    fun editKeepsHistoryOtpAndProtection() {
        val db = db()
        val e = db.createEntry(db.root)
        e.title = "Bank"
        e.password = "old"
        e.setValue("1234", "PIN", protected = true)
        e.setValue("otpauth://totp/x?secret=ABC", "otp", protected = true)
        e.setValue("legacy", "TimeOtp-Secret-Base32")
        e.attachments.add(Attachment("a.txt", "x".toByteArray()))

        val draft = EntryDraft.of(e)
        assertEquals(listOf("PIN"), draft.fields.map { it.key })
        val edited = draft.copy(
            password = "new",
            tags = "work; money,  ,bank",
            fields = draft.fields + EntryDraft.Field(99, " Account ", "42", false),
        )
        assertNull(edited.problem())
        edited.saveEdit(e, db)

        assertEquals("new", e.password)
        assertTrue(e.field(KPEntry.PASSWORD)!!.isProtected)
        assertEquals(listOf("work", "money", "bank"), e.tags)
        assertEquals(listOf("PIN", "Account", "otp", "TimeOtp-Secret-Base32"), e.customFields.map { it.key })
        assertTrue(e.field("PIN")!!.isProtected)
        assertEquals(1, e.history.size)
        assertEquals("old", e.history[0].password)
        assertEquals(1, e.attachments.size)
        // Survives a save.
        val key = CompositeKey.of("pw", null)
        val again = Kdbx.open(Kdbx.save(db, key), key).entry(e.uuid)!!
        assertEquals("new", again.password)
        assertEquals("42", again.field("Account")!!.value)
    }

    @Test
    fun problems() {
        val base = EntryDraft()
        assertEquals(EntryDraft.Problem.FieldWithoutName, base.withField().problem())
        assertEquals(EntryDraft.Problem.ReservedName("Password"), base.copy(fields = listOf(EntryDraft.Field(1, "Password", "", false))).problem())
        assertEquals(EntryDraft.Problem.ReservedName("otp"), base.copy(fields = listOf(EntryDraft.Field(1, "otp", "", false))).problem())
        assertEquals(
            EntryDraft.Problem.DuplicateName("A"),
            base.copy(fields = listOf(EntryDraft.Field(1, "A", "", false), EntryDraft.Field(2, " A", "", false))).problem(),
        )
    }

    @Test
    fun newEntryAndSameAs() {
        val db = db()
        db.meta.defaultUserName = "me@example.com"
        val draft = EntryDraft.new(db)
        assertEquals("me@example.com", draft.userName)
        val e = draft.copy(title = "New").saveNew(db.root, db)
        assertEquals("New", e.title)
        assertEquals(0, e.history.size)
        val a = EntryDraft.of(e)
        val b = EntryDraft.of(e)
        assertTrue(a.sameAs(b))
        assertFalse(a.sameAs(a.copy(notes = "x")))
    }
}

package io.github.yan233th.shiepknot.ui

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import io.github.yan233th.shiepknot.model.ConnectionConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsFormTest {
    private val profile = ConnectionConfig("vpn.example", "student", true)

    @Test
    fun savingAReplacementResetsTheFormEvenIfTheProfileLooksUnchanged() {
        val form = SettingsForm(profile)
        assertFalse(form.dirty)
        form.editUsername(" student ")
        form.server.setTextAndPlaceCursorAtEnd("vpn.example ")
        val field = PasswordEditor(form.password)
        field.clear()
        field.edit("replacement")
        assertTrue(form.dirty)
        form.reset()
        assertEquals(profile.server, form.server.text.toString())
        assertEquals(profile.username, form.username)
        assertTrue(form.password.usingSaved)
        assertNull(form.password.change)
        assertFalse(form.dirty)
    }

    @Test
    fun switchingAccountsNeverTransfersPasswordEdits() {
        val form = SettingsForm(profile)
        PasswordEditor(form.password).edit("first")
        form.editUsername("another")
        assertFalse(form.sameAccount)
        assertFalse(form.password.usingSaved)
        assertNull(form.password.change)
        PasswordEditor(form.password).edit("second")
        form.editUsername(profile.username)
        assertTrue(form.password.usingSaved)
        assertFalse(form.dirty)
    }

    @Test
    fun enteringAPasswordFirstWorksUntilTheUsernameIsCleared() {
        val form = SettingsForm(ConnectionConfig("", "", false))
        PasswordEditor(form.password).edit("draft")
        form.editUsername("student")
        assertEquals("draft", form.password.change)
        form.editUsername("")
        assertNull(form.password.change)
        assertFalse(form.dirty)
    }
}

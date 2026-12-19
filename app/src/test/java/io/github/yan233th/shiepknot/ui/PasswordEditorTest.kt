package io.github.yan233th.shiepknot.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PasswordEditorTest {
    @Test
    fun backspacingThroughADraftStopsAtTheSavedPassword() {
        val password = PasswordEditor(hasSaved = true)
        password.edit("ab")
        assertFalse(password.usingSaved)
        assertEquals("ab", password.change)
        password.edit("a")
        password.edit("")
        password.edit("")
        assertTrue(password.usingSaved)
        assertEquals("", password.text)
        assertNull(password.change)
    }

    @Test
    fun clearTargetsOnlyTheTopLayer() {
        val password = PasswordEditor(hasSaved = true)
        password.edit("draft")
        password.clear()
        assertTrue(password.usingSaved)
        assertNull(password.change)
        password.clear()
        assertFalse(password.usingSaved)
        assertEquals("", password.change)

        password.edit("another draft")
        password.edit("")
        assertFalse(password.usingSaved)
        assertEquals("", password.change)
    }

    @Test
    fun discardingADraftWithoutASavedPasswordLeavesNothingToSave() {
        val password = PasswordEditor(hasSaved = false)
        password.edit("draft")
        password.clear()
        assertFalse(password.usingSaved)
        assertNull(password.change)
    }

    @Test
    fun showingADraftNeverReadsOrRevealsThePasswordUnderneath() {
        val password = PasswordEditor(hasSaved = true)
        password.edit("draft")
        assertTrue(password.show { error("Unexpected read") })
        assertEquals("draft", password.text)
        password.clear()
        assertTrue(password.usingSaved)
        assertFalse(password.visible)
        assertEquals("", password.text)
        assertNull(password.change)
    }

    @Test
    fun revealingASavedPasswordDoesNotTurnItIntoADraft() {
        val password = PasswordEditor(hasSaved = true)
        assertFalse(password.show { "" })
        assertFalse(password.visible)
        assertTrue(password.show { "original" })
        assertEquals("original", password.text)
        assertTrue(password.usingSaved)
        assertNull(password.change)
        password.edit("")
        assertFalse(password.visible)
        assertEquals("", password.change)
    }

    @Test
    fun savingAReplacementResetsTheEditorEvenIfTheProfileLooksUnchanged() {
        val password = PasswordEditor(hasSaved = true)
        password.clear()
        password.edit("replacement")
        password.reset()
        assertTrue(password.usingSaved)
        assertEquals("", password.text)
        assertNull(password.change)
    }
}

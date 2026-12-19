package io.github.yan233th.shiepknot.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PasswordEditorTest {
    @Test
    fun backspacingThroughADraftStopsAtTheSavedPassword() {
        val draft = PasswordDraft(hasSaved = true)
        val password = PasswordEditor(draft)
        password.edit("ab")
        assertFalse(password.usingSaved)
        assertEquals("ab", draft.change)
        password.edit("a")
        password.edit("")
        password.edit("")
        assertTrue(password.usingSaved)
        assertEquals("", password.text)
        assertNull(draft.change)
    }

    @Test
    fun clearTargetsOnlyTheTopLayer() {
        val draft = PasswordDraft(hasSaved = true)
        val password = PasswordEditor(draft)
        password.edit("draft")
        password.clear()
        assertTrue(password.usingSaved)
        assertNull(draft.change)
        password.clear()
        assertFalse(password.usingSaved)
        assertEquals("", draft.change)

        password.edit("another draft")
        password.edit("")
        assertFalse(password.usingSaved)
        assertEquals("", draft.change)
    }

    @Test
    fun discardingADraftWithoutASavedPasswordLeavesNothingToSave() {
        val draft = PasswordDraft(hasSaved = false)
        val password = PasswordEditor(draft)
        password.edit("draft")
        password.clear()
        assertFalse(password.usingSaved)
        assertNull(draft.change)
    }

    @Test
    fun showingADraftNeverReadsOrRevealsThePasswordUnderneath() {
        val draft = PasswordDraft(hasSaved = true)
        val password = PasswordEditor(draft)
        password.edit("draft")
        assertTrue(password.show { error("Unexpected read") })
        assertEquals("draft", password.text)
        password.clear()
        assertTrue(password.usingSaved)
        assertFalse(password.visible)
        assertEquals("", password.text)
        assertNull(draft.change)
    }

    @Test
    fun revealingASavedPasswordDoesNotTurnItIntoADraft() {
        val draft = PasswordDraft(hasSaved = true)
        val password = PasswordEditor(draft)
        assertFalse(password.show { "" })
        assertFalse(password.visible)
        assertTrue(password.show { "original" })
        assertEquals("original", password.text)
        assertTrue(password.usingSaved)
        assertNull(draft.change)
        password.edit("")
        assertFalse(password.visible)
        assertEquals("", draft.change)
    }

    @Test
    fun recreatingTheFieldRetainsEditsButNotVisibilityOrTheRevealedValue() {
        val draft = PasswordDraft(hasSaved = true)
        val original = PasswordEditor(draft)
        assertTrue(original.show { "original" })

        val recreated = PasswordEditor(draft)
        assertFalse(recreated.visible)
        assertEquals("", recreated.text)
        assertTrue(recreated.usingSaved)
        assertNull(draft.change)

        recreated.edit("draft")
        assertTrue(recreated.show { error("Unexpected read") })
        val masked = PasswordEditor(draft)
        assertFalse(masked.visible)
        assertEquals("draft", masked.text)
        masked.clear()
        assertTrue(masked.usingSaved)
        masked.clear()
        assertFalse(PasswordEditor(draft).usingSaved)
        assertEquals("", draft.change)
    }
}

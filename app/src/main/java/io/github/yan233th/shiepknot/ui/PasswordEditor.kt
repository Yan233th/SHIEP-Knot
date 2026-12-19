package io.github.yan233th.shiepknot.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** A replacement covers the saved password without reading or replacing it. */
internal class PasswordDraft(private val hasSaved: Boolean) {
    private var saved by mutableStateOf(hasSaved)
    var replacement by mutableStateOf<String?>(null)

    val usingSaved get() = saved && replacement == null

    // AppSettings.save: null keeps the stored password, "" clears it.
    val change get() = replacement ?: if (hasSaved && !saved) "" else null

    fun clear() {
        if (usingSaved) saved = false else replacement = null
    }
}

/** Only the current field may hold a revealed password, never the retained form. */
internal class PasswordEditor(private val draft: PasswordDraft) {
    private var revealed by mutableStateOf<String?>(null)
    var visible by mutableStateOf(false)
        private set

    val usingSaved get() = draft.usingSaved
    val text get() = draft.replacement ?: revealed.orEmpty()

    fun edit(value: String) {
        if (value == text) return
        if (value.isEmpty()) {
            clear()
        } else {
            draft.replacement = value
            revealed = null
        }
    }

    fun clear() {
        draft.clear()
        hide()
    }

    fun show(readSaved: () -> String): Boolean {
        if (usingSaved) {
            val password = readSaved()
            if (password.isBlank()) return false
            revealed = password
        }
        visible = true
        return true
    }

    fun hide() {
        visible = false
        revealed = null
    }
}

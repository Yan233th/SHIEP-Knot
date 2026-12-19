package io.github.yan233th.shiepknot.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** A draft covers the saved password without reading or replacing it. Keep this editor in memory only. */
internal class PasswordEditor(private val hasSaved: Boolean) {
    private var saved by mutableStateOf(hasSaved)
    private var draft by mutableStateOf<String?>(null)
    private var revealed by mutableStateOf<String?>(null)
    var visible by mutableStateOf(false)
        private set

    val usingSaved get() = saved && draft == null
    val text get() = draft ?: revealed.orEmpty()

    // AppSettings.save: null keeps the stored password, "" clears it.
    val change get() = draft ?: if (hasSaved && !saved) "" else null

    fun edit(value: String) {
        if (value == text) return
        if (value.isEmpty()) {
            clear()
        } else {
            draft = value
            revealed = null
        }
    }

    fun clear() {
        if (usingSaved) saved = false else draft = null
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

    fun reset() {
        saved = hasSaved
        draft = null
        hide()
    }
}

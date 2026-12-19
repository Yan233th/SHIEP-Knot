package io.github.yan233th.shiepknot.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.yan233th.shiepknot.model.ConnectionConfig

internal class SettingsForm(private val stored: ConnectionConfig) {
    val server = TextFieldState(stored.server)
    var username by mutableStateOf(stored.username)
        private set
    var password by mutableStateOf(newPasswordDraft())
        private set

    val sameAccount get() = username.trim() == stored.username
    val dirty get() = server.text.toString() != stored.server || username != stored.username || password.change != null
    private val editingStoredAccount get() = stored.username.isNotEmpty() && sameAccount

    private fun newPasswordDraft() = PasswordDraft(editingStoredAccount && stored.hasPassword)

    fun editUsername(value: String) {
        val wasStored = editingStoredAccount
        username = value
        if (value.isBlank() || wasStored != editingStoredAccount) password = newPasswordDraft()
    }

    fun reset() {
        server.setTextAndPlaceCursorAtEnd(stored.server)
        username = stored.username
        password = newPasswordDraft()
    }
}

package io.github.yan233th.shiepknot.ui

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldLabelPosition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.yan233th.shiepknot.R
import io.github.yan233th.shiepknot.model.DEFAULT_VPN_SERVER

@Composable
internal fun SettingsPage(
    model: SettingsViewModel,
    schedule: () -> ScheduleViewModel,
    contentPadding: PaddingValues,
) {
    val context = LocalContext.current
    val stored = model.profile
    val server = rememberTextFieldState(initialText = stored.server)
    var username by rememberSaveable(stored.username) { mutableStateOf(stored.username) }
    var replacement by remember(stored) { mutableStateOf<String?>(null) }
    var revealed by remember(stored) { mutableStateOf<String?>(null) }
    var passwordVisible by remember(stored) { mutableStateOf(false) }
    val sameAccount = username.trim() == stored.username
    val hasSavedPassword = sameAccount && stored.hasPassword
    val useStored = hasSavedPassword && replacement == null
    val password = replacement ?: revealed.orEmpty()
    val dirty = server.text.toString() != stored.server || username != stored.username || replacement != null
    val scroll = rememberScrollState()
    var localData by rememberSaveable { mutableStateOf(false) }

    if (localData) {
        LocalDataPage(contentPadding, model, schedule()) { localData = false }
        return
    }

    var usernameFocused by remember { mutableStateOf(false) }
    var passwordFocused by remember { mutableStateOf(false) }
    var serverFocused by remember { mutableStateOf(false) }

    fun editUsername(value: String) {
        if (value.trim() != username.trim()) {
            revealed = null
            passwordVisible = false
            if (value.isBlank() || hasSavedPassword) replacement = null
        }
        username = value
    }

    fun editPassword(value: String) {
        replacement = value.takeIf { it.isNotEmpty() || hasSavedPassword }
        revealed = null
        if (value.isEmpty()) passwordVisible = false
    }

    fun togglePassword() {
        if (useStored && !passwordVisible) {
            val saved = model.readPassword()
            if (saved.isBlank()) {
                Toast.makeText(context, R.string.credential_read_failed, Toast.LENGTH_SHORT).show()
                return
            }
            revealed = saved
        } else {
            revealed = null
        }
        passwordVisible = !passwordVisible
    }

    val hintColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding),
    ) {
        DestinationHeader(title = stringResource(R.string.settings_title))
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            FramedPanel(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.settings_credentials_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = stringResource(R.string.settings_credentials_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedTextField(
                        value = username,
                        onValueChange = ::editUsername,
                        label = { Text(stringResource(R.string.username)) },
                        trailingIcon = if (usernameFocused && username.isNotEmpty()) {
                            { ClearButton(R.string.username) { editUsername("") } }
                        } else null,
                        singleLine = true,
                        shape = ShiepControlShape,
                        modifier = Modifier.fillMaxWidth().onFocusChanged { usernameFocused = it.hasFocus }.focusGroup(),
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = ::editPassword,
                        label = {
                            Text(stringResource(if (useStored && !passwordVisible) R.string.password_saved else R.string.password))
                        },
                        colors = OutlinedTextFieldDefaults.colors(unfocusedLabelColor = hintColor),
                        singleLine = true,
                        shape = ShiepControlShape,
                        visualTransformation = if (passwordVisible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = {
                            Row {
                                if (passwordFocused && (useStored || password.isNotEmpty())) {
                                    ClearButton(R.string.password) { editPassword("") }
                                }
                                IconButton(onClick = ::togglePassword) {
                                    Icon(
                                        if (passwordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                        stringResource(if (passwordVisible) R.string.hide_password else R.string.show_password),
                                    )
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().onFocusChanged { passwordFocused = it.hasFocus }.focusGroup(),
                    )
                }
            }
            FramedPanel(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    state = server,
                    label = { Text(stringResource(R.string.server)) },
                    labelPosition = TextFieldLabelPosition.Attached(alwaysMinimize = true),
                    placeholder = { Text(DEFAULT_VPN_SERVER, color = hintColor) },
                    trailingIcon = if (serverFocused && server.text.isNotEmpty()) {
                        { ClearButton(R.string.server) { server.setTextAndPlaceCursorAtEnd("") } }
                    } else null,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    shape = ShiepControlShape,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth().padding(16.dp).onFocusChanged { serverFocused = it.hasFocus }.focusGroup(),
                )
            }

            Button(
                onClick = {
                    model.save(server.text.toString(), username, replacement, schedule)?.let { saved ->
                        server.setTextAndPlaceCursorAtEnd(saved.server)
                        username = saved.username
                        replacement = null
                        revealed = null
                        passwordVisible = false
                    }
                },
                enabled = dirty,
                shape = ShiepControlShape,
                elevation = ButtonDefaults.buttonElevation(
                    defaultElevation = 0.dp,
                    pressedElevation = 0.dp,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(ShiepDimens.actionHeight),
            ) {
                Text(
                    text = stringResource(R.string.save),
                    style = MaterialTheme.typography.labelLarge,
                )
            }

            FramedPanel(modifier = Modifier.fillMaxWidth()) {
                Row(
                    Modifier.clickable(enabled = sameAccount) {
                        revealed = null
                        passwordVisible = false
                        localData = true
                    }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.local_data), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null)
                }
            }
            AboutPanel(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun ClearButton(label: Int, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(Icons.Outlined.Clear, stringResource(R.string.clear_item, stringResource(label)))
    }
}

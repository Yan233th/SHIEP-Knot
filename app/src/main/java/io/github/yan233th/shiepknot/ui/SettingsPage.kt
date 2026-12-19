package io.github.yan233th.shiepknot.ui

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
    var usernameDraft by rememberSaveable { mutableStateOf<String?>(null) }
    val username = usernameDraft ?: stored.username
    var replacement by remember(stored) { mutableStateOf<String?>(null) }
    var revealed by remember(stored) { mutableStateOf<String?>(null) }
    var passwordVisible by remember(stored) { mutableStateOf(false) }
    val useStored = replacement == null && stored.hasPassword && username.trim() == stored.username
    val dirty = server.text.toString() != stored.server || username != stored.username || replacement != null
    val scroll = rememberScrollState()
    var localData by rememberSaveable { mutableStateOf(false) }

    model.target?.let { target ->
        ClearDialog(target, model.clearing, onCancel = { model.target = null }, onConfirm = { model.confirm(schedule()) })
    }
    if (localData) {
        LocalDataPage(contentPadding, model, schedule()) { localData = false }
        return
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                        if (stored.username.isNotBlank()) {
                            AccountMenu(stored.hasPassword, enabled = usernameDraft == null && replacement == null) {
                                revealed = null
                                passwordVisible = false
                                model.target = it
                            }
                        }
                    }
                    OutlinedTextField(
                        value = username,
                        onValueChange = {
                            if (username.trim() == stored.username && it.trim() != stored.username) {
                                revealed = null
                                if (stored.hasPassword) replacement = null
                                passwordVisible = false
                            }
                            usernameDraft = it.takeUnless { value -> value == stored.username }
                        },
                        label = { Text(stringResource(R.string.username)) },
                        singleLine = true,
                        shape = ShiepControlShape,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = replacement ?: revealed.orEmpty(),
                        onValueChange = {
                            replacement = it.ifEmpty { null }
                            revealed = null
                            if (it.isEmpty()) passwordVisible = false
                        },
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
                            IconButton(onClick = {
                                if (useStored && !passwordVisible) {
                                    val password = model.readPassword()
                                    if (password.isBlank()) {
                                        Toast.makeText(context, R.string.credential_read_failed, Toast.LENGTH_SHORT).show()
                                        return@IconButton
                                    }
                                    revealed = password
                                } else {
                                    revealed = null
                                }
                                passwordVisible = !passwordVisible
                            }) {
                                Icon(
                                    imageVector = if (passwordVisible) {
                                        Icons.Outlined.VisibilityOff
                                    } else {
                                        Icons.Outlined.Visibility
                                    },
                                    contentDescription = stringResource(
                                        if (passwordVisible) {
                                            R.string.hide_password
                                        } else {
                                            R.string.show_password
                                        },
                                    ),
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            FramedPanel(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    state = server,
                    label = { Text(stringResource(R.string.server)) },
                    labelPosition = TextFieldLabelPosition.Attached(alwaysMinimize = true),
                    placeholder = { Text(DEFAULT_VPN_SERVER, color = hintColor) },
                    lineLimits = TextFieldLineLimits.SingleLine,
                    shape = ShiepControlShape,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                )
            }

            Button(
                onClick = {
                    model.save(server.text.toString(), username, replacement, schedule)?.let { saved ->
                        server.setTextAndPlaceCursorAtEnd(saved.server)
                        usernameDraft = null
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
                    Modifier.clickable(enabled = username.trim() == stored.username) {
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
private fun AccountMenu(hasPassword: Boolean, enabled: Boolean, onSelect: (ClearTarget) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(enabled = enabled, onClick = { expanded = true }) {
            Icon(Icons.Outlined.MoreVert, stringResource(R.string.account_actions))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (hasPassword) {
                DropdownMenuItem(text = { Text(stringResource(R.string.forget_password)) }, onClick = {
                    expanded = false
                    onSelect(ClearTarget.Password)
                })
            }
            DropdownMenuItem(text = { Text(stringResource(R.string.remove_account)) }, onClick = {
                expanded = false
                onSelect(ClearTarget.Account)
            })
        }
    }
}

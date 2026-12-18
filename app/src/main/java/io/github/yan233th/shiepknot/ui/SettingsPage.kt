package io.github.yan233th.shiepknot.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.yan233th.shiepknot.R
import io.github.yan233th.shiepknot.campus.CampusWebProfiles
import io.github.yan233th.shiepknot.model.ConnectionConfig
import kotlinx.coroutines.launch

@Composable
fun SettingsPage(
    initialConfig: ConnectionConfig,
    contentPadding: PaddingValues,
    readPassword: (String) -> String,
    onSave: (String, String, String?) -> ConnectionConfig?,
) {
    val context = LocalContext.current
    var server by rememberSaveable { mutableStateOf(initialConfig.server) }
    var username by rememberSaveable { mutableStateOf(initialConfig.username) }
    var replacement by remember { mutableStateOf<String?>(null) }
    var revealed by remember { mutableStateOf<String?>(null) }
    var passwordVisible by remember { mutableStateOf(false) }
    var stored by remember { mutableStateOf(initialConfig) }
    val useStored = replacement == null && stored.hasPassword && username.trim() == stored.username
    val dirty = server != stored.server || username != stored.username || replacement != null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding),
    ) {
        DestinationHeader(title = stringResource(R.string.settings_title))
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            FramedPanel(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_credentials_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = stringResource(R.string.settings_credentials_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = username,
                        onValueChange = {
                            if (username.trim() == stored.username && it.trim() != stored.username) {
                                revealed = null
                                if (stored.hasPassword) replacement = null
                                passwordVisible = false
                            }
                            username = it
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
                                    val password = readPassword(stored.username)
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
                    value = server,
                    onValueChange = { server = it },
                    label = { Text(stringResource(R.string.server)) },
                    singleLine = true,
                    shape = ShiepControlShape,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                )
            }

            Button(
                onClick = {
                    onSave(server, username, replacement)?.let { saved ->
                        server = saved.server
                        username = saved.username
                        replacement = null
                        revealed = null
                        passwordVisible = false
                        stored = saved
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

            ClearWebDataButton()
            AboutPanel(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun ClearWebDataButton() {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var confirm by rememberSaveable { mutableStateOf(false) }
    val clearing by CampusWebProfiles.clearing.collectAsState()

    fun clear() {
        scope.launch {
            confirm = false
            val message = if (CampusWebProfiles.clear(context)) {
                R.string.web_data_cleared
            } else {
                R.string.web_data_clear_failed
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    OutlinedButton(
        onClick = { confirm = true },
        shape = ShiepControlShape,
        modifier = Modifier.fillMaxWidth().height(ShiepDimens.actionHeight),
    ) {
        Text(stringResource(R.string.clear_web_data))
    }

    if (!confirm && !clearing) return
    AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(stringResource(R.string.clear_web_data_title)) },
        text = { Text(stringResource(R.string.clear_web_data_message)) },
        dismissButton = {
            TextButton(enabled = !clearing, onClick = { confirm = false }) {
                Text(stringResource(R.string.cancel))
            }
        },
        confirmButton = {
            TextButton(enabled = !clearing, onClick = ::clear) {
                Text(stringResource(if (clearing) R.string.clearing else R.string.clear))
            }
        },
    )
}

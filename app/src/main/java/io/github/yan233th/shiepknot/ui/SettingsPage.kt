package io.github.yan233th.shiepknot.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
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
import androidx.compose.runtime.retain.retain
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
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
    val stored = model.profile
    val form = retain(stored) { SettingsForm(stored) }
    val scroll = rememberScrollState()
    var localData by rememberSaveable { mutableStateOf(false) }
    val back = { localData = false }

    BackHandler(enabled = localData, onBack = back)
    AnimatedContent(
        targetState = localData,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = {
            val opening = targetState
            val direction = if (opening) SlideDirection.Start else SlideDirection.End
            val enter = slideIntoContainer(direction, PageSlideSpec) { if (opening) it else it / 4 }
            val exit = slideOutOfContainer(direction, PageSlideSpec) { if (opening) it / 4 else it }
            (enter togetherWith exit).apply { targetContentZIndex = if (opening) 1f else 0f }
        },
        label = "settings-page",
    ) { showLocalData ->
        if (showLocalData) {
            LocalDataPage(contentPadding, model, schedule(), back)
        } else {
            SettingsContent(model, schedule, contentPadding, form, scroll) { localData = true }
        }
    }
}

@Composable
private fun SettingsContent(
    model: SettingsViewModel,
    schedule: () -> ScheduleViewModel,
    contentPadding: PaddingValues,
    form: SettingsForm,
    scroll: ScrollState,
    onLocalData: () -> Unit,
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val stored = model.profile
    var usernameFocused by remember { mutableStateOf(false) }
    var passwordFocused by remember { mutableStateOf(false) }
    var serverFocused by remember { mutableStateOf(false) }

    val password = remember(form.password, form.username.trim()) { PasswordEditor(form.password) }

    fun togglePassword() {
        if (password.visible) {
            password.hide()
        } else if (!password.show(model::readPassword)) {
            Toast.makeText(context, R.string.credential_read_failed, Toast.LENGTH_SHORT).show()
        }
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
                        value = form.username,
                        onValueChange = form::editUsername,
                        label = { Text(stringResource(R.string.username)) },
                        trailingIcon = if (usernameFocused && form.username.isNotEmpty()) {
                            { ClearButton(R.string.username) { form.editUsername("") } }
                        } else null,
                        singleLine = true,
                        shape = ShiepControlShape,
                        modifier = Modifier.fillMaxWidth().onFocusChanged { usernameFocused = it.hasFocus }.focusGroup(),
                    )
                    OutlinedTextField(
                        value = password.text,
                        onValueChange = password::edit,
                        label = {
                            val saved = password.usingSaved && !password.visible
                            Text(stringResource(if (saved) R.string.password_saved else R.string.password))
                        },
                        colors = OutlinedTextFieldDefaults.colors(unfocusedLabelColor = hintColor),
                        singleLine = true,
                        shape = ShiepControlShape,
                        visualTransformation = if (password.visible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = {
                            Row {
                                if (password.usingSaved || (passwordFocused && password.text.isNotEmpty())) {
                                    ClearButton(R.string.password, password::clear)
                                }
                                IconButton(onClick = ::togglePassword) {
                                    Icon(
                                        if (password.visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                        stringResource(if (password.visible) R.string.hide_password else R.string.show_password),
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
                    state = form.server,
                    label = { Text(stringResource(R.string.server)) },
                    labelPosition = TextFieldLabelPosition.Attached(alwaysMinimize = true),
                    placeholder = { Text(DEFAULT_VPN_SERVER, color = hintColor) },
                    trailingIcon = if (serverFocused && form.server.text.isNotEmpty()) {
                        { ClearButton(R.string.server) { form.server.setTextAndPlaceCursorAtEnd("") } }
                    } else null,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    shape = ShiepControlShape,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth().padding(16.dp).onFocusChanged { serverFocused = it.hasFocus }.focusGroup(),
                )
            }

            Button(
                onClick = {
                    val saved = model.save(form.server.text.toString(), form.username, form.password.change, schedule)
                    // A password-only save can leave the retained form's key unchanged.
                    if (saved == stored) form.reset()
                },
                enabled = form.dirty,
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
                    Modifier.clickable(enabled = form.sameAccount) {
                        password.hide()
                        focus.clearFocus()
                        onLocalData()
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

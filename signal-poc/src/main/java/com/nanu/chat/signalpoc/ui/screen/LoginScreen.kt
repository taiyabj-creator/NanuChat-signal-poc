package com.nanu.chat.signalpoc.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nanu.chat.signalpoc.BuildConfig
import com.nanu.chat.signalpoc.ui.theme.Coral
import com.nanu.chat.signalpoc.ui.theme.Mint
import com.nanu.chat.signalpoc.ui.theme.MintInk
import com.nanu.chat.signalpoc.ui.theme.MistMuted
import com.nanu.chat.signalpoc.ui.vm.LoginUiState
import com.nanu.chat.signalpoc.ui.vm.LoginViewModel

/**
 * Sign-in. Same flow as the previous activity: authenticate, persist the
 * session, publish Signal keys, then hand control to the conversation list.
 */
@Composable
fun LoginScreen(
    viewModel: LoginViewModel,
    onSignedIn: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    var username by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    // For prod flavor, server URL is hardcoded - hide the field
    val isProdFlavor = BuildConfig.FLAVOR == "prod"
    var server by rememberSaveable { mutableStateOf(viewModel.defaultServerUrl) }
    var serverExpanded by rememberSaveable { mutableStateOf(!isProdFlavor) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(state) {
        if (state is LoginUiState.Success) onSignedIn()
    }

    val working = state as? LoginUiState.Working
    val error = (state as? LoginUiState.Error)?.message ?: validationError

    val submit: () -> Unit = {
        validationError = null
        keyboard?.hide()
        when {
            username.isBlank() -> validationError = "Enter a username."
            password.isBlank() -> validationError = "Enter a password."
            !isProdFlavor && server.isBlank() -> validationError = "Enter a server URL."
            else -> viewModel.signIn(server.trim(), username.trim(), password)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { _ ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(64.dp))

            Box(
                modifier = Modifier
                    .size(78.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF37D6A8), Color(0xFF0E7C63))
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = null,
                    tint = Color(0xFF04231B),
                    modifier = Modifier.size(34.dp)
                )
            }

            Spacer(Modifier.height(22.dp))
            Text(
                text = "NanuChat",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "End-to-end encrypted messaging",
                style = MaterialTheme.typography.bodyMedium,
                color = MistMuted,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(38.dp))

            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Username") },
                leadingIcon = {
                    Icon(Icons.Filled.Person, contentDescription = null, tint = MistMuted)
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = nanuFieldColors(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Next
                )
            )

            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Password") },
                leadingIcon = {
                    Icon(Icons.Filled.Lock, contentDescription = null, tint = MistMuted)
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = nanuFieldColors(),
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { submit() })
            )

            if (!isProdFlavor && serverExpanded) {
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = server,
                    onValueChange = { server = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Server URL") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = nanuFieldColors(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() })
                )
            }

            Spacer(Modifier.height(20.dp))

            Button(
                onClick = submit,
                enabled = working == null,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Mint,
                    contentColor = MintInk,
                    disabledContainerColor = Mint.copy(alpha = 0.35f),
                    disabledContentColor = MintInk.copy(alpha = 0.55f)
                )
            ) {
                if (working != null) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MintInk
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(working.message, style = MaterialTheme.typography.labelLarge)
                } else {
                    Text("Sign in", style = MaterialTheme.typography.labelLarge)
                }
            }

            if (error != null) {
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = null,
                        tint = Coral,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Coral
                    )
                }
            }

            if (!isProdFlavor) {
                Spacer(Modifier.height(14.dp))
                TextButton(onClick = { serverExpanded = !serverExpanded }) {
                    Text(
                        text = if (serverExpanded) "Hide server settings" else "Server settings",
                        style = MaterialTheme.typography.labelMedium,
                        color = MistMuted
                    )
                }
            }

            Spacer(Modifier.height(28.dp))
            Text(
                text = "Messages are encrypted on this device with the Signal Protocol.",
                style = MaterialTheme.typography.labelSmall,
                color = MistMuted,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
internal fun nanuFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Mint.copy(alpha = 0.7f),
    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
    focusedContainerColor = MaterialTheme.colorScheme.surface,
    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
    cursorColor = Mint,
    focusedLabelColor = Mint,
    unfocusedLabelColor = MistMuted,
    focusedTextColor = MaterialTheme.colorScheme.onSurface,
    unfocusedTextColor = MaterialTheme.colorScheme.onSurface
)

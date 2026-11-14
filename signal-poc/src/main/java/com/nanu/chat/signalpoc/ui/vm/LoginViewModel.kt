package com.nanu.chat.signalpoc.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.tasks.Tasks
import com.google.firebase.messaging.FirebaseMessaging
import com.nanu.chat.signalpoc.AppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

sealed interface LoginUiState {
    data object Idle : LoginUiState
    data class Working(val message: String) : LoginUiState
    data class Error(val message: String) : LoginUiState
    data object Success : LoginUiState
}

/**
 * Sign-in plus first-run key publication. The flow is unchanged from the
 * previous activity-based implementation: login, persist the session, then
 * create/upload Signal keys before the conversation list is shown.
 */
class LoginViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow<LoginUiState>(
        if (container.hasSession()) LoginUiState.Success else LoginUiState.Idle
    )
    val state: StateFlow<LoginUiState> = _state.asStateFlow()

    val defaultServerUrl: String
        get() = container.api.baseUrl

    fun signIn(serverUrl: String, username: String, password: String) {
        if (_state.value is LoginUiState.Working) return

        viewModelScope.launch {
            _state.value = LoginUiState.Working("Signing in…")
            try {
                container.api.baseUrl = serverUrl

                val me = withContext(Dispatchers.IO) {
                    // Get FCM token before login (blocking wait, off main thread)
                    val fcmToken = try {
                        Tasks.await(FirebaseMessaging.getInstance().token, 10, TimeUnit.SECONDS)
                    } catch (e: Exception) {
                        ""
                    }
                    container.api.login(username, password, container.deviceId(), fcmToken ?: "")
                }
                container.saveSession(me.id, me.username)

                _state.value = LoginUiState.Working("Preparing end-to-end encryption…")
                withContext(Dispatchers.IO) {
                    container.signal.ensureRegistered(container.api)
                }

                _state.value = LoginUiState.Success
            } catch (e: Exception) {
                _state.value = LoginUiState.Error(e.message ?: e.javaClass.simpleName)
            }
        }
    }
}

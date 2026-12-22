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

                if (container.api.consumeSignalDeviceIdChange()) {
                    withContext(Dispatchers.IO) { container.signal.resetAllSessions() }
                }

                // Cache the backup key derived from the account password so the
                // daily worker can encrypt without prompting. PBKDF2 is
                // deliberately slow, so keep it on the IO dispatcher.
                withContext(Dispatchers.IO) {
                    container.backup.cacheKeyFromPassword(password)
                }

                _state.value = LoginUiState.Working("Preparing end-to-end encryption…")
                withContext(Dispatchers.IO) {
                    container.signal.ensureRegistered(container.api)
                }
                // onActivityStarted() fires when the single-activity host first
                // shows the login screen, before any token exists; reset the
                // repository so the Conversations screen reconnects the socket
                // with the freshly issued credentials.
                container.chatRepository.stop()

                // FCM's onNewToken ran before sign-in and was deferred because
                // no session existed yet; register the push token now so the
                // account is reachable immediately instead of on next launch.
                withContext(Dispatchers.IO) {
                    container.syncDeviceToken()
                }

                _state.value = LoginUiState.Success
            } catch (e: Exception) {
                val code = (e as? com.nanu.chat.signalpoc.net.ApiException)?.code
                val message = if (code == "DEVICE_LIMIT_REACHED") {
                    "You can use NanuChat on up to 3 devices. Log out on another device to add this one."
                } else {
                    e.message ?: e.javaClass.simpleName
                }
                _state.value = LoginUiState.Error(message)
            }
        }
    }
}

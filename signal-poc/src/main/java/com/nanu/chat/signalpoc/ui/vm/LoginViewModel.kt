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
                    val fcmToken = currentFcmToken()
                    container.api.login(username, password, container.deviceId(), fcmToken)
                }
                finishSignIn(me, password = password)
            } catch (e: Exception) {
                _state.value = LoginUiState.Error(loginErrorMessage(e))
            }
        }
    }

    /**
     * Links this installation as a secondary device using a single-use token
     * from the primary device's QR code / manual code. No password is needed
     * and no backup key is cached: history arrives via Signal multi-device sync.
     */
    fun pairWithToken(serverUrl: String, rawToken: String) {
        if (_state.value is LoginUiState.Working) return
        val token = extractPairingToken(rawToken)
        if (token.isBlank()) {
            _state.value = LoginUiState.Error("Enter the linking code shown on your primary device.")
            return
        }

        viewModelScope.launch {
            _state.value = LoginUiState.Working("Linking device…")
            try {
                container.api.baseUrl = serverUrl.ifBlank { defaultServerUrl }
                val me = withContext(Dispatchers.IO) {
                    val fcmToken = currentFcmToken()
                    container.api.claimPairing(token, container.deviceId(), fcmToken)
                }
                finishSignIn(me, password = null)
            } catch (e: Exception) {
                _state.value = LoginUiState.Error(loginErrorMessage(e))
            }
        }
    }

    private suspend fun currentFcmToken(): String =
        try {
            Tasks.await(FirebaseMessaging.getInstance().token, 10, TimeUnit.SECONDS)
        } catch (e: Exception) {
            ""
        }

    private suspend fun finishSignIn(
        me: com.nanu.chat.signalpoc.net.Me,
        password: String?
    ) {
        container.saveSession(me.id, me.username)
        container.applyMe(me)

        if (container.api.consumeSignalDeviceIdChange()) {
            withContext(Dispatchers.IO) { container.signal.resetAllSessions() }
        }
        // A link/sign-in may have attached this installation under an existing
        // device ID whose sibling still holds a stale session; re-negotiate.
        container.forgetLinkedDeviceKnowledge()

        // Cache the backup key derived from the account password on the
        // primary device only; linked devices sync history via Signal and
        // never keep a backup key.
        withContext(Dispatchers.IO) {
            if (password != null && me.isPrimary) {
                container.backup.cacheKeyFromPassword(password)
            } else if (!me.isPrimary) {
                container.backup.clearCachedKey()
            }
        }

        _state.value = LoginUiState.Working("Preparing end-to-end encryption…")
        withContext(Dispatchers.IO) {
            container.signal.ensureRegistered(container.api)
        }
        // onActivityStarted() fires when the single-activity host first shows
        // the login screen, before any token exists; reset the repository so
        // Conversations reconnects the socket with the fresh credentials.
        container.chatRepository.stop()

        withContext(Dispatchers.IO) {
            container.syncDeviceToken()
        }

        _state.value = LoginUiState.Success
    }

    private fun loginErrorMessage(e: Exception): String {
        val code = (e as? com.nanu.chat.signalpoc.net.ApiException)?.code
        return when (code) {
            "DEVICE_LIMIT_REACHED" ->
                "You can use NanuChat on up to 3 devices. Log out on another device to add this one."
            "PAIRING_REQUIRED" ->
                "This account is already set up on another device. Tap \"Scan QR code to link\" and scan the QR code shown on your primary device."
            "INVALID_PAIRING_CODE" ->
                "That linking code is invalid or has expired. Ask your primary device for a new QR code."
            "NOT_PRIMARY_DEVICE" ->
                "Only the primary device can link a new device."
            else -> e.message ?: e.javaClass.simpleName
        }
    }

    companion object {
        /** Accepts either the raw token or the `nanuchat://pair?token=...` QR payload. */
        fun extractPairingToken(raw: String): String {
            val text = raw.trim()
            if (text.isEmpty()) return ""
            val marker = "token="
            val index = text.indexOf(marker)
            return if (index >= 0) {
                text.substring(index + marker.length).substringBefore('&').trim()
            } else {
                text
            }
        }
    }
}

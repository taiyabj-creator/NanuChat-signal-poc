package com.nanu.chat.signalpoc.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.nanu.chat.signalpoc.AppContainer

/** Factory for the screens that need nothing but the shared container. */
class AppViewModelFactory(private val container: AppContainer) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = when {
        modelClass.isAssignableFrom(LoginViewModel::class.java) -> LoginViewModel(container) as T
        modelClass.isAssignableFrom(ConversationsViewModel::class.java) ->
            ConversationsViewModel(container) as T
        modelClass.isAssignableFrom(SettingsViewModel::class.java) ->
            SettingsViewModel(container) as T
        else -> throw IllegalArgumentException("Unknown ViewModel: ${modelClass.name}")
    }
}

/** The chat screen is scoped to one peer, so it needs its own factory. */
class ChatViewModelFactory(
    private val container: AppContainer,
    private val peerId: Long,
    private val peerName: String
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(ChatViewModel::class.java)) {
            "Unknown ViewModel: ${modelClass.name}"
        }
        return ChatViewModel(container, peerId, peerName) as T
    }
}

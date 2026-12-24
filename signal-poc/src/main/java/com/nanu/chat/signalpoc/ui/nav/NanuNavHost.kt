package com.nanu.chat.signalpoc.ui.nav

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.nanu.chat.signalpoc.AppContainer
import com.nanu.chat.signalpoc.ui.screen.CallsScreen
import com.nanu.chat.signalpoc.ui.screen.ChatScreen
import com.nanu.chat.signalpoc.ui.screen.ConversationsScreen
import com.nanu.chat.signalpoc.ui.screen.LoginScreen
import com.nanu.chat.signalpoc.ui.screen.SettingsScreen
import com.nanu.chat.signalpoc.ui.vm.AppViewModelFactory
import com.nanu.chat.signalpoc.ui.vm.ChatViewModel
import com.nanu.chat.signalpoc.ui.vm.ChatViewModelFactory
import com.nanu.chat.signalpoc.ui.vm.ConversationsViewModel
import com.nanu.chat.signalpoc.ui.vm.LoginViewModel
import com.nanu.chat.signalpoc.ui.vm.SettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object Routes {
    const val LOGIN = "login"
    const val CONVERSATIONS = "conversations"
    const val CALLS = "calls"
    const val SETTINGS = "settings"
    const val CHAT_PATTERN = "chat/{peerId}?name={name}&draft={draft}"

    fun chat(peerId: Long, name: String, draft: String = ""): String =
        "chat/$peerId?name=${Uri.encode(name)}&draft=${Uri.encode(draft)}"
}

/** Three-screen graph: sign-in → conversations → one-to-one chat. */
@Composable
fun NanuNavHost(
    container: AppContainer,
    openPeerId: Long? = null,
    onPeerOpened: () -> Unit = {},
    shareText: String? = null,
    onShareHandled: () -> Unit = {}
) {
    val navController = rememberNavController()
    val startDestination = if (container.hasSession()) Routes.CONVERSATIONS else Routes.LOGIN

    // A notification tap asks for one specific conversation. The request is
    // consumed either way: without a session the tap can only land on the
    // sign-in screen, and replaying it later would be surprising.
    LaunchedEffect(openPeerId) {
        val peerId = openPeerId ?: return@LaunchedEffect
        if (container.hasSession()) {
            navController.navigate(Routes.chat(peerId, container.peerName(peerId) ?: "")) {
                popUpTo(Routes.CONVERSATIONS)
                launchSingleTop = true
            }
        }
        onPeerOpened()
    }

    // Share sheet / link handling: land in the most recent chat with the shared
    // text already typed in the composer, which is the shortest path to what
    // WhatsApp does after its contact picker. If there is no history yet, just
    // open the conversation list — never silently drop the shared text.
    LaunchedEffect(shareText) {
        val text = shareText ?: return@LaunchedEffect
        if (!container.hasSession()) {
            onShareHandled()
            return@LaunchedEffect
        }
        val peerId: Long? = withContext(Dispatchers.IO) {
            runCatching {
                container.chatDb.messageDao().all()
                    .lastOrNull { !it.deletedLocally && !it.deletedForEveryone }
                    ?.peerId
            }.getOrNull()
        }
        if (peerId != null) {
            navController.navigate(Routes.chat(peerId, container.peerName(peerId) ?: "", text)) {
                popUpTo(Routes.CONVERSATIONS)
                launchSingleTop = true
            }
        }
        onShareHandled()
    }

    NavHost(
        navController = navController,
        startDestination = startDestination
    ) {
        composable(Routes.LOGIN) {
            val viewModel: LoginViewModel = viewModel(factory = AppViewModelFactory(container))
            LoginScreen(
                viewModel = viewModel,
                onSignedIn = {
                    navController.navigate(Routes.CONVERSATIONS) {
                        popUpTo(Routes.LOGIN) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            )
        }

        composable(Routes.CONVERSATIONS) {
            val viewModel: ConversationsViewModel =
                viewModel(factory = AppViewModelFactory(container))
            ConversationsScreen(
                viewModel = viewModel,
                onOpenChat = { peerId, name ->
                    navController.navigate(Routes.chat(peerId, name))
                },
                onOpenCalls = {
                    navController.navigate(Routes.CALLS) { launchSingleTop = true }
                },
                onOpenSettings = {
                    navController.navigate(Routes.SETTINGS) { launchSingleTop = true }
                },
                onSignedOut = {
                    navController.navigate(Routes.LOGIN) {
                        popUpTo(navController.graph.id) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            )
        }

        composable(Routes.CALLS) {
            CallsScreen(
                container = container,
                onOpenChat = { peerId, name ->
                    navController.navigate(Routes.chat(peerId, name))
                },
                onOpenChats = {
                    if (!navController.popBackStack(Routes.CONVERSATIONS, false)) {
                        navController.navigate(Routes.CONVERSATIONS) { launchSingleTop = true }
                    }
                },
                onOpenSettings = {
                    navController.navigate(Routes.SETTINGS) { launchSingleTop = true }
                }
            )
        }

        composable(Routes.SETTINGS) {
            val viewModel: SettingsViewModel =
                viewModel(factory = AppViewModelFactory(container))
            SettingsScreen(
                viewModel = viewModel,
                avatars = container.avatars,
                onOpenChats = {
                    // Chat stays at the bottom of the back stack, so pop back
                    // instead of stacking a second copy of the list.
                    if (!navController.popBackStack(Routes.CONVERSATIONS, false)) {
                        navController.navigate(Routes.CONVERSATIONS) { launchSingleTop = true }
                    }
                },
                onOpenCalls = {
                    navController.navigate(Routes.CALLS) { launchSingleTop = true }
                },
                onSignedOut = {
                    navController.navigate(Routes.LOGIN) {
                        popUpTo(navController.graph.id) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            )
        }

        composable(
            route = Routes.CHAT_PATTERN,
            arguments = listOf(
                navArgument("peerId") { type = NavType.LongType },
                navArgument("name") {
                    type = NavType.StringType
                    defaultValue = ""
                },
                navArgument("draft") {
                    type = NavType.StringType
                    defaultValue = ""
                }
            )
        ) { entry ->
            val peerId = entry.arguments?.getLong("peerId") ?: 0L
            val name = entry.arguments?.getString("name").orEmpty()
            val draft = entry.arguments?.getString("draft").orEmpty()
            val viewModel: ChatViewModel = viewModel(
                factory = ChatViewModelFactory(container, peerId, name)
            )
            ChatScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                initialDraft = draft
            )
        }
    }
}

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
import com.nanu.chat.signalpoc.ui.screen.ChatScreen
import com.nanu.chat.signalpoc.ui.screen.ConversationsScreen
import com.nanu.chat.signalpoc.ui.screen.LoginScreen
import com.nanu.chat.signalpoc.ui.vm.AppViewModelFactory
import com.nanu.chat.signalpoc.ui.vm.ChatViewModel
import com.nanu.chat.signalpoc.ui.vm.ChatViewModelFactory
import com.nanu.chat.signalpoc.ui.vm.ConversationsViewModel
import com.nanu.chat.signalpoc.ui.vm.LoginViewModel

object Routes {
    const val LOGIN = "login"
    const val CONVERSATIONS = "conversations"
    const val CHAT_PATTERN = "chat/{peerId}?name={name}"

    fun chat(peerId: Long, name: String): String =
        "chat/$peerId?name=${Uri.encode(name)}"
}

/** Three-screen graph: sign-in → conversations → one-to-one chat. */
@Composable
fun NanuNavHost(
    container: AppContainer,
    openPeerId: Long? = null,
    onPeerOpened: () -> Unit = {}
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
                }
            )
        ) { entry ->
            val peerId = entry.arguments?.getLong("peerId") ?: 0L
            val name = entry.arguments?.getString("name").orEmpty()
            val viewModel: ChatViewModel = viewModel(
                factory = ChatViewModelFactory(container, peerId, name)
            )
            ChatScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() }
            )
        }
    }
}

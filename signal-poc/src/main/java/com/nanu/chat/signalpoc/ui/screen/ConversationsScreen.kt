package com.nanu.chat.signalpoc.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nanu.chat.signalpoc.ui.component.Avatar
import com.nanu.chat.signalpoc.ui.component.ConnectionBadge
import com.nanu.chat.signalpoc.ui.component.EmptyState
import com.nanu.chat.signalpoc.ui.component.LoadingWheel
import com.nanu.chat.signalpoc.ui.model.ConversationUi
import com.nanu.chat.signalpoc.ui.theme.Coral
import com.nanu.chat.signalpoc.ui.theme.MistMuted
import com.nanu.chat.signalpoc.ui.util.formatConversationTime
import com.nanu.chat.signalpoc.ui.vm.ConversationsUiState
import com.nanu.chat.signalpoc.ui.vm.ConversationsViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationsScreen(
    viewModel: ConversationsViewModel,
    onOpenChat: (peerId: Long, name: String) -> Unit,
    onSignedOut: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val signedOut by viewModel.signedOut.collectAsStateWithLifecycle()
    var menuOpen by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { viewModel.onResume() }
    LaunchedEffect(signedOut) { if (signedOut) onSignedOut() }

    val connected = (state as? ConversationsUiState.Ready)?.connected ?: false

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "NanuChat",
                            style = MaterialTheme.typography.titleLarge
                        )
                        ConnectionBadge(connected = connected)
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.onResume() }) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Sync now",
                            tint = MistMuted
                        )
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = "More options",
                                tint = MistMuted
                            )
                        }
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Sign out") },
                                onClick = {
                                    menuOpen = false
                                    viewModel.signOut()
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                                        contentDescription = null
                                    )
                                }
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (val current = state) {
                ConversationsUiState.Loading -> LoadingWheel(
                    modifier = Modifier.align(Alignment.Center)
                )

                is ConversationsUiState.Empty -> EmptyState(
                    icon = Icons.Filled.Person,
                    title = "No contacts yet",
                    message = current.message,
                    modifier = Modifier.align(Alignment.Center),
                    action = {
                        OutlinedButton(onClick = { viewModel.onResume() }) {
                            Text("Check again")
                        }
                    }
                )

                is ConversationsUiState.Error -> EmptyState(
                    icon = Icons.Filled.Warning,
                    title = "Cannot reach the server",
                    message = current.message,
                    modifier = Modifier.align(Alignment.Center),
                    action = {
                        OutlinedButton(onClick = { viewModel.onResume() }) {
                            Text("Retry")
                        }
                    }
                )

                is ConversationsUiState.Ready -> ConversationList(
                    conversations = current.conversations,
                    onOpenChat = onOpenChat
                )
            }
        }
    }
}

@Composable
private fun ConversationList(
    conversations: List<ConversationUi>,
    onOpenChat: (Long, String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Messages",
                    style = MaterialTheme.typography.labelMedium,
                    color = MistMuted,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = conversations.size.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MistMuted
                )
            }
        }

        items(conversations, key = { it.peerId }) { conversation ->
            ConversationRow(
                conversation = conversation,
                onClick = { onOpenChat(conversation.peerId, conversation.name) }
            )
            HorizontalDivider(
                modifier = Modifier.padding(start = 88.dp, end = 20.dp),
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
            )
        }
    }
}

@Composable
private fun ConversationRow(
    conversation: ConversationUi,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(name = conversation.name, size = 54.dp)
        Spacer(Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = conversation.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (conversation.timestamp > 0L) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = formatConversationTime(conversation.timestamp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MistMuted
                    )
                }
            }

            Spacer(Modifier.height(3.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (conversation.outgoing && conversation.status == "failed") {
                    Text(
                        text = "Not sent · ",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Coral
                    )
                } else if (conversation.outgoing) {
                    Text(
                        text = "You: ",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MistMuted
                    )
                }
                Text(
                    text = conversation.preview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MistMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
        }
    }
}

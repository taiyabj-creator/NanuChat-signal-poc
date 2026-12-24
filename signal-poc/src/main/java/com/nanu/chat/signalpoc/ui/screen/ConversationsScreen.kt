package com.nanu.chat.signalpoc.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MarkChatRead
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.widget.Toast
import com.nanu.chat.signalpoc.ui.component.BottomTab
import com.nanu.chat.signalpoc.ui.component.EmptyState
import com.nanu.chat.signalpoc.ui.component.LoadingWheel
import com.nanu.chat.signalpoc.ui.component.NanuBottomBar
import com.nanu.chat.signalpoc.ui.component.OpenBackupDocument
import com.nanu.chat.signalpoc.ui.component.UserAvatar
import com.nanu.chat.signalpoc.ui.component.WaStatusTicks
import com.nanu.chat.signalpoc.ui.component.waTickKind
import com.nanu.chat.signalpoc.ui.model.ConversationUi
import com.nanu.chat.signalpoc.ui.theme.Coral
import com.nanu.chat.signalpoc.ui.theme.Mint
import com.nanu.chat.signalpoc.ui.theme.MintInk
import com.nanu.chat.signalpoc.ui.theme.MistMuted
import com.nanu.chat.signalpoc.ui.theme.WaAccent
import com.nanu.chat.signalpoc.ui.theme.WaBrandGreen
import com.nanu.chat.signalpoc.ui.theme.WaTeal
import com.nanu.chat.signalpoc.ui.theme.WaTickRead
import com.nanu.chat.signalpoc.ui.util.formatConversationTime
import com.nanu.chat.signalpoc.ui.util.restartApp
import com.nanu.chat.signalpoc.ui.vm.BackupEvent
import com.nanu.chat.signalpoc.ui.vm.ConversationsUiState
import com.nanu.chat.signalpoc.ui.vm.ConversationsViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationsScreen(
    viewModel: ConversationsViewModel,
    onOpenChat: (peerId: Long, name: String) -> Unit,
    onOpenCalls: () -> Unit,
    onOpenSettings: () -> Unit,
    onSignedOut: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val signedOut by viewModel.signedOut.collectAsStateWithLifecycle()
    var menuOpen by remember { mutableStateOf(false) }

    val context = LocalContext.current

    LaunchedEffect(Unit) { viewModel.onResume() }
    LaunchedEffect(signedOut) { if (signedOut) onSignedOut() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "NanuChat",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = WaTeal
                    )
                },
                actions = {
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
        },
        bottomBar = {
            NanuBottomBar(
                selected = BottomTab.CHATS,
                onSelect = { tab ->
                    when (tab) {
                        BottomTab.CALLS -> onOpenCalls()
                        BottomTab.SETTINGS -> onOpenSettings()
                        BottomTab.CHATS -> Unit
                    }
                }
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
                    avatars = viewModel.avatars,
                    onOpenChat = { peerId, name -> onOpenChat(peerId, name) },
                    onTogglePin = { conversation ->
                        viewModel.setPinned(conversation.peerId, !conversation.pinned)
                    },
                    onToggleMute = { conversation ->
                        viewModel.setMuted(conversation.peerId, !conversation.muted)
                    },
                    onMarkRead = { conversation -> viewModel.markRead(conversation.peerId) },
                    onDeleteChat = { conversation -> viewModel.deleteChat(conversation.peerId) }
                )
            }
        }
    }
}

@Composable
private fun ConversationList(
    conversations: List<ConversationUi>,
    avatars: com.nanu.chat.signalpoc.data.AvatarStore,
    onOpenChat: (Long, String) -> Unit,
    onTogglePin: (ConversationUi) -> Unit,
    onToggleMute: (ConversationUi) -> Unit,
    onMarkRead: (ConversationUi) -> Unit,
    onDeleteChat: (ConversationUi) -> Unit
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
                avatars = avatars,
                onClick = { onOpenChat(conversation.peerId, conversation.name) },
                onTogglePin = { onTogglePin(conversation) },
                onToggleMute = { onToggleMute(conversation) },
                onMarkRead = { onMarkRead(conversation) },
                onDeleteChat = { onDeleteChat(conversation) }
            )
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ConversationRow(
    conversation: ConversationUi,
    avatars: com.nanu.chat.signalpoc.data.AvatarStore,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleMute: () -> Unit,
    onMarkRead: () -> Unit,
    onDeleteChat: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }

    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = { menuOpen = true }
                )
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            UserAvatar(
                name = conversation.name,
                userId = conversation.peerId,
                store = avatars,
                size = 49.dp
            )
            Spacer(Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = conversation.name,
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    // WhatsApp marks pinned and muted chats with tiny glyphs next
                    // to the timestamp instead of a separate row.
                    if (conversation.muted) {
                        Spacer(Modifier.width(5.dp))
                        Icon(
                            imageVector = Icons.Filled.NotificationsOff,
                            contentDescription = "Muted",
                            tint = MistMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    if (conversation.pinned) {
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Filled.PushPin,
                            contentDescription = "Pinned",
                            tint = MistMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    if (conversation.timestamp > 0L) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = formatConversationTime(conversation.timestamp),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                            // WhatsApp tints the timestamp green while unread.
                            color = if (conversation.unreadCount > 0) WaAccent else MistMuted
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
                    } else if (conversation.outgoing && conversation.messageCount > 0) {
                        // WhatsApp shows the tick state of your own last message
                        // straight in the chat list: one tick sent, two ticks
                        // delivered, blue ticks read.
                        val tickKind = waTickKind(
                            conversation.status,
                            conversation.readAt,
                            conversation.deliveredAt
                        )
                        if (tickKind != null) {
                            WaStatusTicks(
                                kind = tickKind,
                                tint = if (conversation.readAt != null) WaTickRead else MistMuted,
                                modifier = Modifier.padding(top = 1.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                        }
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
                    if (conversation.unreadCount > 0) {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(WaBrandGreen),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = conversation.unreadCount.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // Long-press menu, matching WhatsApp's chat-list actions and order:
        // Mark as read, Pin chat, Mute notifications, Delete chat.
        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            // WhatsApp centres the popup over the pressed row instead of
            // anchoring it to the row's leading edge. This has to go through
            // the popup's offset, not a Modifier.offset: the latter shifts the
            // menu content inside its own window, which clips every label and
            // pushes the text against the right edge of the card.
            offset = DpOffset(x = 84.dp, y = 0.dp)
        ) {
            DropdownMenuItem(
                text = { Text("Mark as read") },
                onClick = {
                    menuOpen = false
                    onMarkRead()
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.MarkChatRead,
                        contentDescription = null
                    )
                }
            )
            DropdownMenuItem(
                text = { Text(if (conversation.pinned) "Unpin chat" else "Pin chat") },
                onClick = {
                    menuOpen = false
                    onTogglePin()
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.PushPin,
                        contentDescription = null
                    )
                }
            )
            DropdownMenuItem(
                text = {
                    Text(
                        if (conversation.muted) "Unmute notifications"
                        else "Mute notifications"
                    )
                },
                onClick = {
                    menuOpen = false
                    onToggleMute()
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.NotificationsOff,
                        contentDescription = null
                    )
                }
            )
            DropdownMenuItem(
                text = { Text("Delete chat") },
                onClick = {
                    menuOpen = false
                    onDeleteChat()
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = null
                    )
                }
            )
        }
    }
}

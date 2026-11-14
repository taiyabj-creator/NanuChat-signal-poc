package com.nanu.chat.signalpoc.ui.screen

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nanu.chat.signalpoc.data.ChatMessageEntity
import com.nanu.chat.signalpoc.ui.component.Avatar
import com.nanu.chat.signalpoc.ui.component.DayChip
import com.nanu.chat.signalpoc.ui.component.EmptyState
import com.nanu.chat.signalpoc.ui.component.LoadingWheel
import com.nanu.chat.signalpoc.ui.theme.BubbleIncoming
import com.nanu.chat.signalpoc.ui.theme.BubbleOutgoing
import com.nanu.chat.signalpoc.ui.theme.Coral
import com.nanu.chat.signalpoc.ui.theme.Mint
import com.nanu.chat.signalpoc.ui.theme.MintInk
import com.nanu.chat.signalpoc.ui.theme.Mist
import com.nanu.chat.signalpoc.ui.theme.MistMuted
import com.nanu.chat.signalpoc.ui.theme.TickRead
import com.nanu.chat.signalpoc.ui.util.dayKey
import com.nanu.chat.signalpoc.ui.util.formatClock
import com.nanu.chat.signalpoc.ui.util.formatDayHeader
import com.nanu.chat.signalpoc.ui.util.formatFullStamp
import com.nanu.chat.signalpoc.ui.util.formatLastSeen
import com.nanu.chat.signalpoc.ui.vm.ChatUiState
import com.nanu.chat.signalpoc.ui.vm.ChatViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var draft by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) { viewModel.onResume() }

    val ready = state as? ChatUiState.Ready
    val peerName = ready?.peerName ?: "Conversation"
    val messages = ready?.messages.orEmpty()
    val items = remember(messages) { buildChatItems(messages) }

    // Quoted replies resolve against the messages already stored on this device.
    val messagesByServerId = remember(messages) {
        messages.mapNotNull { message -> message.serverId?.let { it to message } }.toMap()
    }

    // Any inbound message that becomes visible while this screen is open is
    // marked read locally and receipted to the peer (unless privacy disables it).
    LaunchedEffect(messages.size, messages.lastOrNull()?.id) {
        if (messages.isNotEmpty()) viewModel.markRead()
    }

    val replyingTo by viewModel.replyingTo.collectAsStateWithLifecycle()
    val replyPreview = replyingTo?.let { target ->
        val stored = target.serverId?.let { messagesByServerId[it] } ?: target
        QuotePreview(
            author = if (stored.outgoing) "You" else peerName,
            text = if (stored.deletedForEveryone) DELETED_TEXT else stored.body
        )
    }

    // Typing indicator from peer
    val peerTyping by viewModel.peerTyping.collectAsStateWithLifecycle()

    // Presence info for peer
    val peerPresence by viewModel.peerPresence.collectAsStateWithLifecycle()

    // Presence visibility toggle
    val presenceVisible by viewModel.presenceVisible.collectAsStateWithLifecycle()

    var menuFor by remember { mutableStateOf<ChatMessageEntity?>(null) }
    var infoFor by remember { mutableStateOf<ChatMessageEntity?>(null) }
    var confirmDeleteForEveryone by remember { mutableStateOf<ChatMessageEntity?>(null) }
    var topMenuOpen by remember { mutableStateOf(false) }
    val receiptsEnabled by viewModel.readReceiptsEnabled.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current

    // Tapping a quoted block jumps to the original message when it is loaded.
    val scrollToServerId: (Long) -> Unit = { serverId ->
        val index = items.indexOfFirst {
            it is ChatListItem.Bubble && it.message.serverId == serverId
        }
        if (index >= 0) scope.launch { listState.animateScrollToItem(index) }
    }

    var didInitialScroll by remember { mutableStateOf(false) }
    LaunchedEffect(items.size) {
        if (items.isEmpty()) return@LaunchedEffect
        if (!didInitialScroll) {
            listState.scrollToItem(items.lastIndex)
            didInitialScroll = true
        } else {
            listState.animateScrollToItem(items.lastIndex)
        }
    }

    val send: () -> Unit = {
        val body = draft.trim()
        if (body.isNotEmpty()) {
            draft = ""
            viewModel.send(body)
            keyboard?.hide()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Mist
                        )
                    }
                },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(name = peerName, size = 36.dp)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = peerName,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            // Show typing indicator or presence status
                            val statusText = when {
                                peerTyping -> "typing…"
                                peerPresence?.online == true -> "online"
                                peerPresence?.presenceVisible == true -> peerPresence?.lastSeenAt?.let { formatLastSeen(it) }
                                else -> if (ready?.connected == true) "End-to-end encrypted" else "Reconnecting…"
                            }
                            Text(
                                text = statusText ?: if (ready?.connected == true) "End-to-end encrypted" else "Reconnecting…",
                                style = MaterialTheme.typography.labelSmall,
                                color = when {
                                    peerTyping -> Mint
                                    peerPresence?.online == true -> Mint
                                    else -> MistMuted
                                }
                            )
                        }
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
                        IconButton(onClick = { topMenuOpen = true }) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = "Chat options",
                                tint = MistMuted
                            )
                        }
                        DropdownMenu(
                            expanded = topMenuOpen,
                            onDismissRequest = { topMenuOpen = false }
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (receiptsEnabled) {
                                            "Read receipts: On"
                                        } else {
                                            "Read receipts: Off"
                                        }
                                    )
                                },
                                onClick = {
                                    viewModel.setReadReceiptsEnabled(!receiptsEnabled)
                                    topMenuOpen = false
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (presenceVisible) {
                                            "Show online status: On"
                                        } else {
                                            "Show online status: Off"
                                        }
                                    )
                                },
                                onClick = {
                                    viewModel.setPresenceVisible(!presenceVisible)
                                    topMenuOpen = false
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
            Composer(
                value = draft,
                onValueChange = { draft = it },
                onSend = send,
                onTypingStart = { viewModel.onTypingStart() },
                onTypingStop = { viewModel.onTypingStop() },
                replyPreview = replyPreview,
                onCancelReply = { viewModel.cancelReply() }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when {
                state is ChatUiState.Loading -> LoadingWheel(
                    modifier = Modifier.align(Alignment.Center)
                )

                items.isEmpty() -> EmptyState(
                    icon = Icons.Filled.Lock,
                    title = "Say hello to $peerName",
                    message = "Messages are end-to-end encrypted with the Signal Protocol. " +
                        "Only the two of you can read them.",
                    modifier = Modifier.align(Alignment.Center)
                )

                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(items, key = { itemKey(it) }) { item ->
                        when (item) {
                            is ChatListItem.Header -> Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                DayChip(label = item.label)
                            }

                            is ChatListItem.Bubble -> {
                                val message = item.message
                                val quoted = message.replyToServerId?.let { messagesByServerId[it] }
                                MessageBubble(
                                    message = message,
                                    quotedAuthor = when {
                                        message.replyToServerId == null -> null
                                        quoted == null -> peerName
                                        quoted.outgoing -> "You"
                                        else -> peerName
                                    },
                                    quotedText = when {
                                        quoted == null -> "Original message not available"
                                        quoted.deletedForEveryone -> DELETED_TEXT
                                        else -> quoted.body
                                    },
                                    onQuoteClick = message.replyToServerId?.let { target ->
                                        { scrollToServerId(target) }
                                    },
                                    onLongPress = { menuFor = it }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    menuFor?.let { message ->
        MessageMenuDialog(
            message = message,
            canReply = message.serverId != null && !message.deletedForEveryone,
            canDeleteForEveryone = message.outgoing &&
                message.serverId != null &&
                !message.deletedForEveryone,
            onDismiss = { menuFor = null },
            onReply = {
                menuFor = null
                viewModel.beginReply(message)
            },
            onCopy = {
                clipboard.setText(AnnotatedString(message.body))
                menuFor = null
            },
            onDeleteForMe = {
                menuFor = null
                viewModel.deleteForMe(message)
            },
            onDeleteForEveryone = {
                menuFor = null
                confirmDeleteForEveryone = message
            },
            onInfo = {
                menuFor = null
                infoFor = message
            }
        )
    }

    confirmDeleteForEveryone?.let { message ->
        DeleteForEveryoneDialog(
            peerName = peerName,
            onDismiss = { confirmDeleteForEveryone = null },
            onConfirm = {
                confirmDeleteForEveryone = null
                viewModel.deleteForEveryone(message)
            }
        )
    }

    infoFor?.let { message ->
        MessageInfoDialog(
            message = message,
            peerName = peerName,
            onDismiss = { infoFor = null }
        )
    }
}

private const val DELETED_TEXT = "This message was deleted"

// ---------------------------------------------------------------------------
// Message list model
// ---------------------------------------------------------------------------

private sealed interface ChatListItem {
    data class Header(val key: Int, val label: String) : ChatListItem
    data class Bubble(val message: ChatMessageEntity) : ChatListItem
}

private fun buildChatItems(messages: List<ChatMessageEntity>): List<ChatListItem> {
    val out = ArrayList<ChatListItem>(messages.size + 2)
    var currentDay = Int.MIN_VALUE
    messages.forEach { message ->
        val key = dayKey(message.timestamp)
        if (key != currentDay) {
            out += ChatListItem.Header(key, formatDayHeader(message.timestamp))
            currentDay = key
        }
        out += ChatListItem.Bubble(message)
    }
    return out
}

private fun itemKey(item: ChatListItem): String = when (item) {
    is ChatListItem.Header -> "day-${item.key}"
    is ChatListItem.Bubble -> "msg-${item.message.id}"
}

/** A quoted message rendered either in a bubble or above the composer. */
private data class QuotePreview(val author: String, val text: String)

// ---------------------------------------------------------------------------
// Bubbles
// ---------------------------------------------------------------------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: ChatMessageEntity,
    quotedAuthor: String?,
    quotedText: String,
    onQuoteClick: (() -> Unit)?,
    onLongPress: (ChatMessageEntity) -> Unit
) {
    val outgoing = message.outgoing
    val deleted = message.deletedForEveryone
    val shape = if (outgoing) {
        RoundedCornerShape(18.dp, 18.dp, 5.dp, 18.dp)
    } else {
        RoundedCornerShape(18.dp, 18.dp, 18.dp, 5.dp)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (outgoing) Arrangement.End else Arrangement.Start
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 310.dp)
                .clip(shape)
                .background(if (outgoing) BubbleOutgoing else BubbleIncoming)
                .combinedClickable(
                    onClick = {},
                    onLongClick = { onLongPress(message) }
                )
                .padding(horizontal = 14.dp, vertical = 9.dp)
        ) {
            if (!deleted && quotedAuthor != null) {
                QuoteBlock(
                    author = quotedAuthor,
                    text = quotedText,
                    onClick = onQuoteClick
                )
                Spacer(Modifier.height(6.dp))
            }

            if (deleted) {
                Text(
                    text = DELETED_TEXT,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MistMuted,
                    fontStyle = FontStyle.Italic
                )
            } else {
                Text(
                    text = message.body,
                    style = MaterialTheme.typography.bodyLarge,
                    color = Mist
                )
            }

            Spacer(Modifier.height(3.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = formatClock(message.timestamp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MistMuted
                )
                if (outgoing) {
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = statusLabel(message.status, message.readAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = when {
                            message.status == "failed" -> Coral
                            message.status == "pending" -> MistMuted
                            message.readAt != null -> TickRead
                            else -> Mint
                        }
                    )
                }
            }
        }
    }
}

/** The quoted original shown inside a reply bubble. */
@Composable
private fun QuoteBlock(
    author: String,
    text: String,
    onClick: (() -> Unit)?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .then(
                if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
            )
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(30.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Mint)
        )
        Spacer(Modifier.width(9.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = author,
                style = MaterialTheme.typography.labelSmall,
                color = Mint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MistMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun statusLabel(status: String, readAt: Long?): String = when (status) {
    "pending" -> "◌"
    // One tick means the server accepted the message; two ticks mean the
    // recipient's device confirmed it. Read state only changes the colour.
    "sent" -> if (readAt != null) "✓✓" else "✓"
    "delivered" -> "✓✓"
    "failed" -> "Not sent"
    else -> ""
}

// ---------------------------------------------------------------------------
// Long-press actions, confirmation and message info
// ---------------------------------------------------------------------------

@Composable
private fun MessageMenuDialog(
    message: ChatMessageEntity,
    canReply: Boolean,
    canDeleteForEveryone: Boolean,
    onDismiss: () -> Unit,
    onReply: () -> Unit,
    onCopy: () -> Unit,
    onDeleteForMe: () -> Unit,
    onDeleteForEveryone: () -> Unit,
    onInfo: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (message.outgoing) "Your message" else "Message") },
        text = {
            Column {
                Text(
                    text = if (message.deletedForEveryone) DELETED_TEXT else message.body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MistMuted,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    fontStyle = if (message.deletedForEveryone) FontStyle.Italic else FontStyle.Normal
                )
                Spacer(Modifier.height(12.dp))
                if (canReply) {
                    TextButton(onClick = onReply) { Text("Reply") }
                }
                if (!message.deletedForEveryone) {
                    TextButton(onClick = onCopy) { Text("Copy text") }
                }
                TextButton(onClick = onDeleteForMe) { Text("Delete for me") }
                if (canDeleteForEveryone) {
                    TextButton(onClick = onDeleteForEveryone) {
                        Text("Delete for everyone", color = Coral)
                    }
                }
                TextButton(onClick = onInfo) { Text("Message info") }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun DeleteForEveryoneDialog(
    peerName: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete for everyone?") },
        text = {
            Text(
                "This removes the message for both you and $peerName. " +
                    "This cannot be undone.",
                color = MistMuted
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Delete for everyone", color = Coral)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun MessageInfoDialog(
    message: ChatMessageEntity,
    peerName: String,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Message info") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                InfoRow("Sent", formatFullStamp(message.timestamp))
                InfoRow(
                    label = "Delivered",
                    value = message.deliveredAt?.let { formatFullStamp(it) }
                        ?: if (message.outgoing) "Not yet" else "Received"
                )
                InfoRow(
                    label = "Read",
                    value = message.readAt?.let { formatFullStamp(it) }
                        ?: if (message.outgoing) "Not yet" else "Not marked"
                )
                if (message.replyToServerId != null) {
                    InfoRow("Reply to", "#${message.replyToServerId}")
                }
                if (message.deletedForEveryone) {
                    InfoRow(
                        "Deleted",
                        message.deletedAt?.let { formatFullStamp(it) } ?: "For everyone"
                    )
                }
                InfoRow("Type", if (message.outgoing) "Sent by you" else "From $peerName")
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            modifier = Modifier.width(84.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MistMuted
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = Mist
        )
    }
}

// ---------------------------------------------------------------------------
// Composer
// ---------------------------------------------------------------------------

@Composable
private fun Composer(
    value: String,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    onTypingStart: () -> Unit,
    onTypingStop: () -> Unit,
    replyPreview: QuotePreview?,
    onCancelReply: () -> Unit
) {
    var hasTyped by remember { mutableStateOf(false) }

    Surface(color = MaterialTheme.colorScheme.surface) {
        Column(modifier = Modifier.navigationBarsPadding()) {
            if (replyPreview != null) {
                ReplyComposerBanner(
                    preview = replyPreview,
                    onCancel = onCancelReply
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                OutlinedTextField(
                    value = value,
                    onValueChange = { newValue ->
                        onValueChange(newValue)
                        if (newValue.isNotBlank() && !hasTyped) {
                            hasTyped = true
                            onTypingStart()
                        } else if (newValue.isBlank() && hasTyped) {
                            hasTyped = false
                            onTypingStop()
                        }
                    },
                    modifier = Modifier.weight(1f),
                    placeholder = {
                        Text(
                            if (replyPreview != null) "Reply" else "Message",
                            style = MaterialTheme.typography.bodyLarge
                        )
                    },
                    maxLines = 5,
                    shape = RoundedCornerShape(22.dp),
                    textStyle = MaterialTheme.typography.bodyLarge,
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        focusedBorderColor = Mint.copy(alpha = 0.5f),
                        unfocusedBorderColor = Color.Transparent,
                        cursorColor = Mint,
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                        focusedPlaceholderColor = MistMuted,
                        unfocusedPlaceholderColor = MistMuted
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = {
                        onSend()
                        hasTyped = false
                        onTypingStop()
                    })
                )

                Spacer(Modifier.width(8.dp))

                FilledIconButton(
                    onClick = onSend,
                    enabled = value.isNotBlank(),
                    modifier = Modifier.size(48.dp),
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = Mint,
                        contentColor = MintInk,
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        disabledContentColor = MistMuted
                    )
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ReplyComposerBanner(
    preview: QuotePreview,
    onCancel: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(34.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Mint)
        )
        Spacer(Modifier.width(9.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Replying to ${preview.author}",
                style = MaterialTheme.typography.labelSmall,
                color = Mint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = preview.text,
                style = MaterialTheme.typography.bodySmall,
                color = MistMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onCancel) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "Cancel reply",
                tint = MistMuted
            )
        }
    }
}

package com.nanu.chat.signalpoc.ui.screen

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.PhoneMissed
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Poll
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nanu.chat.signalpoc.call.CallLogEntry
import com.nanu.chat.signalpoc.data.AttachmentEnvelope
import com.nanu.chat.signalpoc.data.ChatMessageEntity
import com.nanu.chat.signalpoc.data.SpecialMessage
import com.nanu.chat.signalpoc.ui.component.DayChip
import com.nanu.chat.signalpoc.ui.component.EmptyState
import com.nanu.chat.signalpoc.ui.component.LoadingWheel
import com.nanu.chat.signalpoc.ui.component.FullScreenAvatar
import com.nanu.chat.signalpoc.ui.component.UserAvatar
import com.nanu.chat.signalpoc.ui.component.WaStatusTicks
import com.nanu.chat.signalpoc.ui.component.WaTickKind
import com.nanu.chat.signalpoc.ui.component.WallpaperPickerDialog
import com.nanu.chat.signalpoc.ui.component.waTickKind
import com.nanu.chat.signalpoc.ui.signal.actions.MessageAction
import com.nanu.chat.signalpoc.ui.signal.actions.MessageActionBar
import com.nanu.chat.signalpoc.ui.signal.bubble.BubbleDimens
import com.nanu.chat.signalpoc.ui.signal.bubble.BubbleRunPosition
import com.nanu.chat.signalpoc.ui.signal.bubble.ChatWallpaper
import com.nanu.chat.signalpoc.ui.theme.WallpaperPreset
import com.nanu.chat.signalpoc.ui.signal.bubble.assignRunPositions
import com.nanu.chat.signalpoc.ui.signal.bubble.bubbleShape
import com.nanu.chat.signalpoc.ui.signal.emoji.EmojiKeyboard
import com.nanu.chat.signalpoc.ui.signal.emoji.EmojiRecents
import com.nanu.chat.signalpoc.ui.signal.emoji.EmojiText
import com.nanu.chat.signalpoc.ui.component.rememberWaHaptics
import com.nanu.chat.signalpoc.ui.signal.emoji.LiveEmoji
import com.nanu.chat.signalpoc.ui.signal.keyboard.ChatKeyboards
import com.nanu.chat.signalpoc.ui.signal.keyboard.ChatKeyboardDriver
import com.nanu.chat.signalpoc.ui.signal.keyboard.KeyboardSheetController
import com.nanu.chat.signalpoc.ui.signal.keyboard.KeyboardSheetScaffold
import com.nanu.chat.signalpoc.ui.signal.media.WhatsAppMediaViewer
import com.nanu.chat.signalpoc.ui.signal.keyboard.rememberKeyboardSheetController
import com.nanu.chat.signalpoc.ui.signal.keyboard.rememberSoftwareKeyboard
import com.nanu.chat.signalpoc.ui.signal.profile.ChatProfileScreen
import com.nanu.chat.signalpoc.ui.theme.ChatTheme
import com.nanu.chat.signalpoc.ui.theme.Coral
import com.nanu.chat.signalpoc.ui.theme.LocalChatTheme
import com.nanu.chat.signalpoc.ui.theme.LocalNanuPalette
import com.nanu.chat.signalpoc.ui.theme.Mint
import com.nanu.chat.signalpoc.ui.theme.MintInk
import com.nanu.chat.signalpoc.ui.theme.Mist
import com.nanu.chat.signalpoc.ui.theme.MistMuted
import com.nanu.chat.signalpoc.ui.theme.SignalCanvas
import com.nanu.chat.signalpoc.ui.theme.SignalDivider
import com.nanu.chat.signalpoc.ui.theme.SignalField
import com.nanu.chat.signalpoc.ui.theme.SignalIncomingBubble
import com.nanu.chat.signalpoc.ui.theme.SignalIncomingMeta
import com.nanu.chat.signalpoc.ui.theme.SignalIncomingText
import com.nanu.chat.signalpoc.ui.theme.SignalOutgoingBubble
import com.nanu.chat.signalpoc.ui.theme.SignalOutgoingMeta
import com.nanu.chat.signalpoc.ui.theme.SignalOutgoingText
import com.nanu.chat.signalpoc.ui.theme.SignalSecondaryText
import com.nanu.chat.signalpoc.ui.theme.TickRead
import com.nanu.chat.signalpoc.ui.theme.WaAccent
import com.nanu.chat.signalpoc.ui.theme.WaBrandGreen
import com.nanu.chat.signalpoc.ui.theme.WaChatBackground
import com.nanu.chat.signalpoc.ui.theme.WaPillBackground
import com.nanu.chat.signalpoc.ui.theme.WaPillTextStrong
import com.nanu.chat.signalpoc.ui.util.dayKey
import com.nanu.chat.signalpoc.ui.util.formatClock
import com.nanu.chat.signalpoc.ui.util.formatDayHeader
import com.nanu.chat.signalpoc.ui.util.formatFullStamp
import com.nanu.chat.signalpoc.ui.util.formatLastSeen
import com.nanu.chat.signalpoc.ui.util.formatLastSeenShort
import com.nanu.chat.signalpoc.ui.util.toEpochMillis
import com.nanu.chat.signalpoc.ui.util.LinkMetadata
import com.nanu.chat.signalpoc.ui.util.loadAvatarBytes
import com.nanu.chat.signalpoc.ui.util.LocationSharing
import com.nanu.chat.signalpoc.ui.util.VoiceRecorder
import com.nanu.chat.signalpoc.ui.model.PhotoQuality
import com.nanu.chat.signalpoc.ui.vm.ChatUiState
import com.nanu.chat.signalpoc.ui.vm.ChatViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.ceil
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    onBack: () -> Unit,
    initialDraft: String = ""
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // The draft keeps a caret, not just a string: the emoji keyboard inserts at
    // the caret and its backspace deletes the character before it.
    var draft by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(
            if (initialDraft.isBlank()) TextFieldValue("")
            else TextFieldValue(initialDraft, TextRange(initialDraft.length))
        )
    }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val waHaptics = rememberWaHaptics()
    // WhatsApp-style media auto-download policy for the current network. Off
    // by default, so received photos arrive as blurred previews that download
    // on tap instead of silently spending data.
    val autoDownloadMedia = remember(state) { viewModel.autoDownloadMedia() }

    // Keyboard sheet controller (Signal-style)
    val keyboardController = rememberKeyboardSheetController()
    val softwareKeyboard = rememberSoftwareKeyboard()
    val keyboardDriver = remember(keyboardController, softwareKeyboard) {
        ChatKeyboardDriver(keyboardController) { softwareKeyboard }
    }

    // Selection model: the first long-press selects one message and shows the
    // reaction strip; tapping further messages extends the selection and hides
    // the strip. Top-bar actions then apply to the whole selection.
    var selectedMessages by remember { mutableStateOf<List<ChatMessageEntity>>(emptyList()) }
    val selectedIds = remember(selectedMessages) { selectedMessages.map { it.id }.toSet() }
    val selectionActive = selectedMessages.isNotEmpty()
    // Reaction bar only shows for the single selected message (not in multi-select mode)
    val reactionTarget = if (selectedMessages.size == 1) selectedMessages.firstOrNull() else null
    // Full emoji picker opened by the "+" button in the reaction strip.
    var reactionPickerFor by remember { mutableStateOf<ChatMessageEntity?>(null) }
    var infoFor by remember { mutableStateOf<ChatMessageEntity?>(null) }
    // The photo currently open in WhatsApp's full-screen viewer.
    var viewerFor by remember { mutableStateOf<ChatMessageEntity?>(null) }
    // A video opened from its bubble; plays in the full-screen video dialog.
    var videoPlaybackFor by remember { mutableStateOf<ChatMessageEntity?>(null) }
    // A clip just recorded in the in-app camera, waiting for review + send.
    var videoReviewUris by remember { mutableStateOf<List<android.net.Uri>>(emptyList()) }
    // Photos picked in the same gallery selection as videos: sent with the
    // video review's caption so a mixed pick goes out in one tap.
    var videoReviewPhotos by remember { mutableStateOf<List<android.net.Uri>>(emptyList()) }
    // Caption carried from the gallery picker when opening the editor.
    var videoReviewInitialCaption by remember { mutableStateOf("") }
    var photoEditorInitialCaption by remember { mutableStateOf("") }
    var showMediaGallery by remember { mutableStateOf(false) }
    var showFilesPicker by remember { mutableStateOf(false) }
    // WhatsApp-style overflow menu inside the contextual action bar.
    var selectionMenuOpen by remember { mutableStateOf(false) }
    var confirmDeleteForEveryone by remember {
        mutableStateOf<List<ChatMessageEntity>>(emptyList())
    }
    var confirmDeleteForMe by remember {
        mutableStateOf<List<ChatMessageEntity>>(emptyList())
    }
    var deleteMenuOpen by remember { mutableStateOf(false) }
    var topMenuOpen by remember { mutableStateOf(false) }
    var showProfile by remember { mutableStateOf(false) }
    // Tapping the header picture opens it full screen, like WhatsApp; the name
    // and status open the contact sheet.
    var showPeerAvatar by remember { mutableStateOf(false) }
    // Double-tapping a sticker opens WhatsApp's sticker options sheet.
    var stickerOptionsFor by remember { mutableStateOf<ChatMessageEntity?>(null) }
    var showDisappearingInfo by remember { mutableStateOf(false) }
    var showWallpaperPicker by remember { mutableStateOf(false) }
    var showMoreActions by remember { mutableStateOf(false) }
    var confirmClearChat by remember { mutableStateOf(false) }

    // Handle back press: clear a selection first, then dismiss the
    // keyboard/emoji picker, then navigate back.
    androidx.activity.compose.BackHandler(enabled = true) {
        if (selectionActive) {
            selectedMessages = emptyList()
            selectionMenuOpen = false
        } else if (keyboardController.isShowing ||
            keyboardController.awaitingSystemKeyboard ||
            keyboardController.isSystemKeyboardVisible
        ) {
            keyboardDriver.hideAll()
        } else {
            onBack()
        }
    }

    LaunchedEffect(Unit) { viewModel.onResume() }

    // Track the visible lifecycle so notifications are suppressed while this
    // chat is actually on screen, including after returning from background or
    // another activity such as the camera/photo editor.
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_START -> viewModel.onScreenStarted()
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> viewModel.onScreenStopped()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(
                androidx.lifecycle.Lifecycle.State.STARTED
            )
        ) {
            viewModel.onScreenStarted()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.onScreenStopped()
        }
    }

    val ready = state as? ChatUiState.Ready
    val peerName = ready?.peerName ?: "Conversation"
    val messages = ready?.messages.orEmpty()
    val callLogs by viewModel.callLogs.collectAsStateWithLifecycle()
    // WhatsApp's unread divider: snapshot the incoming messages that were still
    // unread when this screen opened, then mark them read. The divider sits
    // above the first of those messages until the user sends something.
    var unreadAnchorId by remember { mutableStateOf<Long?>(null) }
    var unreadCount by remember { mutableIntStateOf(0) }
    var unreadInitialized by remember { mutableStateOf(false) }
    val baseItems = remember(messages, callLogs) {
        buildChatItemsWithRunPositions(messages, callLogs)
    }
    val items = remember(baseItems, unreadAnchorId, unreadCount) {
        val anchor = unreadAnchorId
        if (anchor == null || unreadCount <= 0) {
            baseItems
        } else {
            buildList {
                var inserted = false
                baseItems.forEach { item ->
                    if (!inserted && item is ChatListItem.Bubble && item.message.id == anchor) {
                        add(ChatListItem.Unread(unreadCount))
                        inserted = true
                    }
                    add(item)
                }
            }
        }
    }

    // Resolves a message to its LazyColumn position (day headers included), so
    // the profile screen's search, pinned and starred lists can scroll to it.
    val jumpToMessage: (ChatMessageEntity) -> Unit = { target ->
        val index = items.indexOfFirst {
            it is ChatListItem.Bubble && it.message.id == target.id
        }
        if (index >= 0) scope.launch { listState.animateScrollToItem(index) }
    }

    // The most recently pinned message shows as a banner until it is un-pinned.
    val pinnedBanner = messages.lastOrNull { it.pinned && !it.deletedForEveryone && !it.deletedLocally }

    // Quoted replies resolve against the messages already stored on this device.
    val messagesByServerId = remember(messages) {
        messages.mapNotNull { message -> message.serverId?.let { it to message } }.toMap()
    }

    // Every photo in the conversation, in order. The full-screen viewer pages
    // through this list so swiping left/right walks the gallery like WhatsApp.
    // Voice notes share the attachment pipeline, so audio is excluded here, and
    // one-time photos stay out entirely: they are viewed once, in place, and
    // must never be reachable again through the swipe gallery.
    val photos = remember(messages) {
        messages.filter { message ->
            if (message.deletedForEveryone || message.deletedLocally) return@filter false
            if (message.attachmentId == null) return@filter false
            val meta = AttachmentEnvelope.decode(message.body) ?: return@filter false
            !AttachmentEnvelope.isAudio(meta) &&
                !AttachmentEnvelope.isVideo(meta) &&
                !AttachmentEnvelope.isDocument(meta) &&
                !meta.viewOnce
        }
    }

    // Any inbound message that becomes visible while this screen is open is
    // marked read locally and receipted to the peer (unless privacy disables it).
    LaunchedEffect(messages.size, messages.lastOrNull()?.id) {
        if (!unreadInitialized && messages.isNotEmpty()) {
            unreadInitialized = true
            val unread = messages.filter {
                !it.outgoing && !it.deletedForEveryone &&
                    !it.deletedLocally && it.readAt == null
            }
            if (unread.isNotEmpty()) {
                unreadAnchorId = unread.first().id
                unreadCount = unread.size
            }
        }
        viewModel.markRead()
        // Clear any pending notifications for this conversation when screen is open,
        // even before the first message lands.
        viewModel.clearNotifications()
    }

    val replyingTo by viewModel.replyingTo.collectAsStateWithLifecycle()
    // WhatsApp shows the quoted photo/sticker as a thumbnail in the reply bar.
    // Resolve the local copy once (outgoing messages usually already have one;
    // incoming media is fetched the same way message bubbles fetch it).
    val replyThumbPath by produceState<String?>(
        initialValue = null,
        replyingTo?.id
    ) {
        val target = replyingTo
        if (target == null) {
            value = null
            return@produceState
        }
        val meta = AttachmentEnvelope.decode(target.body)
        // Audio has no thumbnail; one-time photos/videos must never show their
        // thumbnail in the reply bar while composing - WhatsApp shows only the
        // generic "Photo" line, so skip both the cached path and any fetch.
        if (meta == null || AttachmentEnvelope.isAudio(meta) || meta.viewOnce) {
            value = null
            return@produceState
        }
        value = target.attachmentPath ?: viewModel.loadAttachment(target)
    }
    val replyPreview = replyingTo?.let { target ->
        val stored = target.serverId?.let { messagesByServerId[it] } ?: target
        QuotePreview(
            author = if (stored.outgoing) "You" else peerName,
            text = if (stored.deletedForEveryone) DELETED_TEXT else AttachmentEnvelope.preview(stored.body),
            thumbPath = replyThumbPath
        )
    }
    val replyJumpTarget = replyingTo?.let { target ->
        target.serverId?.let { messagesByServerId[it] } ?: target
    }

    // Edit mode: the composer prefills the message being edited. When the user
    // enters edit mode the draft is replaced with the message body and the
    // keyboard opens; leaving edit mode (cancel or success) clears the draft.
    val editing by viewModel.editing.collectAsStateWithLifecycle()
    val editingId = editing?.id
    LaunchedEffect(editingId) {
        val target = editing ?: return@LaunchedEffect
        draft = TextFieldValue(target.body)
        keyboardDriver.showSoftkey()
    }
    val editPreview = editing?.let { target ->
        QuotePreview(
            author = "You",
            text = if (target.deletedForEveryone) DELETED_TEXT else AttachmentEnvelope.preview(target.body)
        )
    }

    // The reaction bar is the first row of the selected item, so it is visible
    // whenever the item's top edge is visible. If the selected bubble is partly
    // scrolled off the top, pull it back into view *instantly*: an animated
    // scroll would move the bar while the user is already reaching for it, which
    // makes taps land where the bar used to be.
    val density = LocalDensity.current
    LaunchedEffect(reactionTarget?.id) {
        val selected = reactionTarget ?: return@LaunchedEffect
        val index = items.indexOfFirst {
            it is ChatListItem.Bubble && it.message.id == selected.id
        }
        if (index < 0) return@LaunchedEffect
        val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
            ?: return@LaunchedEffect
        if (info.offset < 0) {
            runCatching { listState.scrollBy(-info.offset.toFloat()) }
        }
    }

    // Typing indicator from peer
    val peerTyping by viewModel.peerTyping.collectAsStateWithLifecycle()

    // Presence info for peer
    val peerPresence by viewModel.peerPresence.collectAsStateWithLifecycle()

    // Presence visibility toggle
    val presenceVisible by viewModel.presenceVisible.collectAsStateWithLifecycle()

    val receiptsEnabled by viewModel.readReceiptsEnabled.collectAsStateWithLifecycle()
    val muted by viewModel.muted.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current

    // In-conversation search. E2EE means the query runs against the local
    // decrypted cache, never the server.
    val searchActive by viewModel.searchActive.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
    // The search bar takes focus the moment it opens so the keyboard is ready
    // to type instead of leaving focus in the message composer.
    val searchFocusRequester = remember { FocusRequester() }
    LaunchedEffect(searchActive) {
        if (searchActive) {
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    // Change your own picture from the chat screen, like Telegram's profile
    // sheet. The picked image is downscaled before it is uploaded.
    val context = LocalContext.current
    var pendingCallVideo by remember { mutableStateOf(false) }
    val callPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result.values.all { it }) {
            val app = context.applicationContext as? com.nanu.chat.signalpoc.NanuChatApp
            app?.container?.callManager?.startOutgoing(viewModel.peerId, pendingCallVideo)
        } else {
            android.widget.Toast.makeText(
                context,
                if (pendingCallVideo) "Camera and microphone permissions are required"
                else "Microphone permission is required",
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
    }
    fun startCall(video: Boolean) {
        pendingCallVideo = video
        val missing = buildList {
            if (androidx.core.content.ContextCompat.checkSelfPermission(
                    context, android.Manifest.permission.RECORD_AUDIO
                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) add(android.Manifest.permission.RECORD_AUDIO)
            if (video && androidx.core.content.ContextCompat.checkSelfPermission(
                    context, android.Manifest.permission.CAMERA
                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) add(android.Manifest.permission.CAMERA)
        }
        if (missing.isEmpty()) {
            val app = context.applicationContext as? com.nanu.chat.signalpoc.NanuChatApp
            app?.container?.callManager?.startOutgoing(viewModel.peerId, video)
        } else {
            callPermissionLauncher.launch(missing.toTypedArray())
        }
    }
    // Emoji keyboard state: recents persist across launches. The order shown
    // while the emoji sheet is open is a snapshot, so tapping an emoji never
    // makes the grid jump under the finger; it rearranges only once the
    // keyboard closes.
    var recents by remember { mutableStateOf(EmojiRecents.load(context)) }
    var recentsDirty by remember { mutableStateOf(false) }
    LaunchedEffect(keyboardController.current) {
        if (keyboardController.current == null && recentsDirty) {
            recents = EmojiRecents.load(context)
            recentsDirty = false
        }
    }
    // Sticker "Recents" rail, persisted the same way as emoji recents.
    var stickerRecents by remember {
        mutableStateOf(com.nanu.chat.signalpoc.ui.signal.emoji.StickerRecents.load(context))
    }
    // "My stickers" — the user's favourite set. Newest favourite first.
    var stickerFavorites by remember {
        mutableStateOf(com.nanu.chat.signalpoc.data.StickerFavorites.load(context))
    }
    // Library state of the sticker whose options sheet is open, loaded before
    // the sheet is drawn so the action rows are correct on the first frame.
    var stickerSavedId by remember { mutableStateOf<String?>(null) }
    var stickerIsFavorite by remember { mutableStateOf(false) }
    var stickerInfoReady by remember { mutableStateOf(false) }

    // Signal's "+" sheet: Photos / Camera. Capture goes through FileProvider so
    // the camera app never needs a file path (scoped storage safe).
    var attachSheetOpen by remember { mutableStateOf(false) }
    var photoQuality by remember { mutableStateOf(viewModel.defaultPhotoQuality) }
    // Photos picked or captured open in the WhatsApp-style editor before send.
    var photoEditorUris by remember { mutableStateOf<List<android.net.Uri>>(emptyList()) }
    // Attach-sheet recents peek: the newest photos/videos on the device.
    var attachRecentMedia by remember { mutableStateOf<List<GalleryMedia>>(emptyList()) }
    var attachMediaGranted by remember { mutableStateOf(hasVisualMediaAccess(context)) }
    var attachMediaRequested by remember { mutableStateOf(false) }
    val attachMediaPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        attachMediaGranted = hasVisualMediaAccess(context)
        attachMediaRequested = true
    }

    LaunchedEffect(attachSheetOpen) {
        if (!attachSheetOpen) return@LaunchedEffect
        attachMediaGranted = hasVisualMediaAccess(context)
        if (!hasFullVisualMediaAccess(context) && !attachMediaRequested) {
            attachMediaRequested = true
            val missing = missingVisualMediaPermissions(context)
            if (missing.isNotEmpty()) attachMediaPermission.launch(missing)
        }
    }
    LaunchedEffect(attachSheetOpen, attachMediaGranted) {
        if (attachSheetOpen && attachMediaGranted) {
            attachRecentMedia = withContext(Dispatchers.IO) {
                loadGalleryMedia(context, limit = 8)
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == android.app.Activity.RESULT_OK && data != null) {
            val uriString = data.getStringExtra(CameraActivity.EXTRA_URI)
            if (uriString != null) {
                val hd = data.getBooleanExtra(CameraActivity.EXTRA_HD, false)
                val kind = data.getStringExtra(CameraActivity.EXTRA_KIND)
                    ?: CameraActivity.KIND_PHOTO
                val uri = android.net.Uri.parse(uriString)
                when (kind) {
                    CameraActivity.KIND_VIDEO_NOTE -> {
                        // Round notes are short and captionless: send directly,
                        // like WhatsApp's quick video-note capture.
                        viewModel.sendVideo(uri, videoNote = true)
                    }
                    CameraActivity.KIND_VIDEO -> {
                        // Regular clips open the pre-send review with caption.
                        videoReviewInitialCaption = ""
                        videoReviewPhotos = emptyList()
                        videoReviewUris = listOf(uri)
                    }
                    else -> {
                        photoQuality = if (hd) PhotoQuality.HD else PhotoQuality.Standard
                        photoEditorInitialCaption = ""
                        photoEditorUris = listOf(uri)
                    }
                }
            }
        }
    }

    // The in-app camera replaces the old system-camera intent: it renders its
    // own preview, filmstrip and HD toggle.

    // Stickers: the picker shows a library imported once from WhatsApp's
    // on-device sticker folder. Importing copies the .webp files into app
    // storage, so the picker keeps working without any storage permission.
    val stickerStore = viewModel.stickerStore
    val stickers by stickerStore.stickers.collectAsStateWithLifecycle()
    var importingStickers by remember { mutableStateOf(false) }

    val stickerFilePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        importingStickers = true
        scope.launch {
            val total = stickerStore.importUris(uris)
            importingStickers = false
            android.widget.Toast
                .makeText(context, "$total stickers ready", android.widget.Toast.LENGTH_SHORT)
                .show()
        }
    }

    val storagePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        importingStickers = true
        scope.launch {
            val total = stickerStore.importFromWhatsApp()
            importingStickers = false
            val message = when {
                total > 0 -> "$total stickers imported from WhatsApp"
                granted -> "No WhatsApp stickers found on this device"
                else -> "Allow storage access, or add sticker files manually"
            }
            android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    // Android 13 split gallery access into READ_MEDIA_IMAGES. Without this grant
    // the WhatsApp sticker folder is invisible, which is why importing could
    // come back with zero stickers on newer phones.
    val mediaImagesPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        importingStickers = true
        scope.launch {
            val total = stickerStore.importFromWhatsApp()
            importingStickers = false
            val message = when {
                total > 0 -> "$total stickers imported from WhatsApp"
                granted -> "No WhatsApp stickers found on this device"
                else -> "Allow photo access, or add sticker files manually"
            }
            android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    val runStickerImport: () -> Unit = {
        importingStickers = true
        scope.launch {
            val total = stickerStore.importFromWhatsApp()
            importingStickers = false
            val message = if (total > 0) {
                "$total stickers imported from WhatsApp"
            } else {
                "No WhatsApp stickers found — use Files to add some"
            }
            android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    // ── Location and contact sharing ─────────────────────────────────────
    // Both ride the normal encrypted text body (see SpecialMessage), so the
    // server stays unaware of the message type and older builds degrade to a
    // readable "Location" / "Contact" line.
    // One bounded fix request (cached point first, then a single network/GPS
    // update) so a freshly installed app can still share where it is.
    fun shareLastKnownLocation() {
        scope.launch {
            var point = LocationSharing.lastKnown(context)
            if (point == null) {
                android.widget.Toast.makeText(
                    context,
                    "Getting your location…",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
                point = LocationSharing.current(context)
            }
            if (point == null) {
                android.widget.Toast.makeText(
                    context,
                    "No location fix yet — turn on GPS and try again",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            } else {
                viewModel.send(SpecialMessage.location(point.first, point.second))
            }
        }
    }

    val locationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.any { it }) {
            shareLastKnownLocation()
        } else {
            android.widget.Toast.makeText(
                context,
                "Allow location access to share where you are",
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
    }

    val shareLocation: () -> Unit = {
        if (LocationSharing.hasLocationPermission(context)) {
            shareLastKnownLocation()
        } else {
            locationPermission.launch(
                arrayOf(
                    android.Manifest.permission.ACCESS_FINE_LOCATION,
                    android.Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    val contactPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickContact()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val picked = LocationSharing.readContact(context, uri)
        if (picked == null || (picked.first.isBlank() && picked.second.isBlank())) {
            android.widget.Toast.makeText(
                context,
                "Could not read that contact",
                android.widget.Toast.LENGTH_SHORT
            ).show()
        } else {
            viewModel.send(SpecialMessage.contact(picked.first, picked.second))
        }
    }

    val contactPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            contactPicker.launch(null)
        } else {
            android.widget.Toast.makeText(
                context,
                "Allow contacts to share a contact card",
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
    }

    val shareContact: () -> Unit = {
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.READ_CONTACTS
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (granted) contactPicker.launch(null) else contactPermission.launch(android.Manifest.permission.READ_CONTACTS)
    }

    val importStickers: () -> Unit = {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.READ_MEDIA_IMAGES
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (granted) {
                runStickerImport()
            } else {
                mediaImagesPermission.launch(android.Manifest.permission.READ_MEDIA_IMAGES)
            }
        } else {
            val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.READ_EXTERNAL_STORAGE
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (granted) {
                runStickerImport()
            } else {
                storagePermission.launch(android.Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }
    }

    // Voice notes. The mic button starts a tap-to-record session: the composer
    // swaps to a recording bar with a live timer, and the user either sends or
    // discards. Capture is released whenever the screen leaves composition so a
    // forgotten recording never keeps the microphone busy.
    val voiceRecorder = remember { VoiceRecorder(context) }
    DisposableEffect(Unit) {
        onDispose { voiceRecorder.cancel() }
    }
    var recordingStartedAt by remember { mutableStateOf(0L) }
    var recordingElapsedMs by remember { mutableStateOf(0L) }
    val isRecording = recordingStartedAt > 0L

    LaunchedEffect(recordingStartedAt) {
        if (recordingStartedAt == 0L) return@LaunchedEffect
        while (true) {
            delay(200)
            recordingElapsedMs = System.currentTimeMillis() - recordingStartedAt
        }
    }

    val startRecording: () -> Unit = {
        if (voiceRecorder.start()) {
            keyboardDriver.hideAll()
            recordingElapsedMs = 0L
            recordingStartedAt = System.currentTimeMillis()
        } else {
            android.widget.Toast
                .makeText(context, "Could not start recording", android.widget.Toast.LENGTH_SHORT)
                .show()
        }
    }

    val recordPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startRecording()
        } else {
            android.widget.Toast
                .makeText(context, "Microphone permission is needed for voice messages", android.widget.Toast.LENGTH_SHORT)
                .show()
        }
    }

    val cancelRecording: () -> Unit = {
        voiceRecorder.cancel()
        recordingStartedAt = 0L
        recordingElapsedMs = 0L
    }

    val sendRecording: () -> Unit = {
        waHaptics.tick()
        val finished = voiceRecorder.stop()
        recordingStartedAt = 0L
        recordingElapsedMs = 0L
        if (finished != null) {
            viewModel.sendVoice(finished.bytes, finished.durationMs)
        } else {
            android.widget.Toast
                .makeText(context, "Too short — hold a little longer", android.widget.Toast.LENGTH_SHORT)
                .show()
        }
    }

    val onMicTapped: () -> Unit = {
        waHaptics.key()
        if (androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.RECORD_AUDIO
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            startRecording()
        } else {
            recordPermission.launch(android.Manifest.permission.RECORD_AUDIO)
        }
    }

    val launchCamera: () -> Unit = {
        waHaptics.key()
        keyboardDriver.hideAll()
        cameraLauncher.launch(
            android.content.Intent(context, CameraActivity::class.java)
                .putExtra(CameraActivity.EXTRA_HD, photoQuality == PhotoQuality.HD)
        )
    }

    val sendError by viewModel.sendError.collectAsStateWithLifecycle()
    LaunchedEffect(sendError) {
        val message = sendError ?: return@LaunchedEffect
        android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
        viewModel.clearSendError()
    }

    val avatarPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                loadAvatarBytes(context, uri)
            }
            if (bytes != null) viewModel.setAvatar(bytes)
        }
    }

    // Tapping a quoted block jumps to the original message when it is loaded.
    val scrollToServerId: (Long) -> Unit = { serverId ->
        val index = items.indexOfFirst {
            it is ChatListItem.Bubble && it.message.serverId == serverId
        }
        if (index >= 0) scope.launch { listState.animateScrollToItem(index) }
    }

    var didInitialScroll by remember { mutableStateOf(false) }
    var unreadWhileScrolled by remember { mutableIntStateOf(0) }
    var previousItemCount by remember { mutableIntStateOf(0) }

    // WhatsApp follows the conversation only while the reader is parked on the
    // newest message. `canScrollForward` alone cannot drive that: it flips the
    // instant a message is appended, which would make the list stop following
    // its own conversation. So the flag is only recomputed from real scroll
    // gestures and from reaching the end.
    var followLatest by remember { mutableStateOf(true) }

    // How many whole items sit below the viewport. The "go to latest" arrow
    // stays hidden until a couple of messages have scrolled past, so it does
    // not flicker in on the smallest nudge.
    val hiddenBelow by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull() ?: return@derivedStateOf 0
            (info.totalItemsCount - 1 - last.index).coerceAtLeast(0)
        }
    }
    val showJumpToLatest by remember { derivedStateOf { hiddenBelow >= 2 } }

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress to listState.canScrollForward }
            .collect { (scrolling, canForward) ->
                if (scrolling) {
                    followLatest = !canForward
                } else if (!canForward) {
                    followLatest = true
                }
                if (followLatest) unreadWhileScrolled = 0
            }
    }

    LaunchedEffect(items.size) {
        if (items.isEmpty()) return@LaunchedEffect
        val added = if (previousItemCount in 0 until items.size) {
            items.subList(previousItemCount, items.size)
        } else {
            emptyList()
        }
        val addedIncoming = added
            .filterIsInstance<ChatListItem.Bubble>()
            .count { !it.message.outgoing && !it.message.deletedForEveryone }
        val addedOutgoing = added
            .filterIsInstance<ChatListItem.Bubble>()
            .any { it.message.outgoing }

        if (!didInitialScroll) {
            // Opening a chat always lands on the newest item. Wait a beat for
            // the LazyColumn to measure the full history first; otherwise the
            // scroll can be dropped and the screen stays at the top.
            followLatest = true
            delay(60)
            runCatching { listState.scrollToItem(items.lastIndex) }
            delay(30)
            runCatching { listState.scrollToItem(items.lastIndex) }
            didInitialScroll = true
        } else if (addedOutgoing || followLatest) {
            // The newest message must end up above the composer whether the
            // keyboard is open or closed; animateScrollToItem lands it exactly
            // at the bottom of whatever height the list has right now.
            listState.animateScrollToItem(items.lastIndex)
        } else {
            unreadWhileScrolled += addedIncoming
        }
        previousItemCount = items.size
    }

    // Follow the keyboard: with it open the newest message must sit just above
    // the composer, and when it closes the newest message must fall back to the
    // bottom of the screen instead of leaving a gap. This only applies while
    // the reader is following the conversation, so history keeps its place.
    // The custom emoji/GIF/sticker sheet is not an IME, so it is tracked
    // separately.
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    val imeOpen = imeBottom > 0
    val sheetOpen = keyboardController.current != null
    LaunchedEffect(imeOpen, sheetOpen) {
        if (items.isNotEmpty() && followLatest) {
            // Let the inset animation settle before pinning to the bottom.
            kotlinx.coroutines.delay(120)
            runCatching { listState.animateScrollToItem(items.lastIndex) }
        }
    }

    // When the typing bubble appears it takes height from the list, so pin the
    // newest message above it; when typing stops, pin back to the bottom. This
    // makes the last message move up and down with the indicator.
    LaunchedEffect(peerTyping) {
        if (items.isNotEmpty()) {
            kotlinx.coroutines.delay(60)
            runCatching { listState.animateScrollToItem(items.lastIndex) }
        }
    }

    // Dragging the sheet taller shrinks the list frame every frame; keep the
    // newest message glued to the bottom of the visible area while that happens.
    LaunchedEffect(items.size) {
        snapshotFlow { keyboardController.expandFraction }
            .collect { fraction ->
                if (fraction > 0f && items.isNotEmpty() && followLatest) {
                    runCatching { listState.scrollToItem(items.lastIndex) }
                }
            }
    }

    val send: () -> Unit = {
        val body = draft.text.trim()
        if (body.isNotEmpty()) {
            waHaptics.tick()
            // Sending closes the unread divider, exactly like WhatsApp.
            unreadAnchorId = null
            unreadCount = 0
            draft = TextFieldValue("")
            val editingTarget = viewModel.editing.value
            if (editingTarget != null) {
                viewModel.submitEdit(body)
            } else {
                viewModel.send(body)
            }
            // Don't hide keyboard - let the user keep typing
            // keyboardDriver.hideAll()
        }
    }

    val onTextFieldFocus: (Boolean) -> Unit = { hasFocus ->
        if (hasFocus) {
            keyboardDriver.showSoftkey()
        }
    }

    val attachPalette = LocalNanuPalette.current
    if (attachSheetOpen) {
        ModalBottomSheet(
            onDismissRequest = { attachSheetOpen = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface,
            dragHandle = { androidx.compose.material3.BottomSheetDefaults.DragHandle() }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp)
            ) {
                // WhatsApp's 4 x 2 attachment grid: outlined icon pills with labels below.
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        WhatsAppAttachOption(
                            icon = Icons.Filled.PhotoLibrary,
                            label = "Gallery",
                            tint = Color(0xFF34B7F1),
                            modifier = Modifier.weight(1f),
                            onClick = {
                                attachSheetOpen = false
                                showMediaGallery = true
                            }
                        )
                        WhatsAppAttachOption(
                            icon = Icons.Filled.PhotoCamera,
                            label = "Camera",
                            tint = Color(0xFFFF3B6E),
                            modifier = Modifier.weight(1f),
                            onClick = {
                                attachSheetOpen = false
                                launchCamera()
                            }
                        )
                        WhatsAppAttachOption(
                            icon = Icons.Filled.LocationOn,
                            label = "Location",
                            tint = Color(0xFF25D366),
                            modifier = Modifier.weight(1f),
                            onClick = {
                                attachSheetOpen = false
                                shareLocation()
                            }
                        )
                        WhatsAppAttachOption(
                            icon = Icons.Filled.Person,
                            label = "Contact",
                            tint = Color(0xFF34B7F1),
                            modifier = Modifier.weight(1f),
                            onClick = {
                                attachSheetOpen = false
                                shareContact()
                            }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        WhatsAppAttachOption(
                            icon = Icons.Filled.Description,
                            label = "Document",
                            tint = Color(0xFFA78BFA),
                            modifier = Modifier.weight(1f),
                            onClick = {
                                attachSheetOpen = false
                                showFilesPicker = true
                            }
                        )
                        WhatsAppAttachOption(
                            icon = Icons.Filled.Poll,
                            label = "Poll",
                            tint = Color(0xFFFFB300),
                            modifier = Modifier.weight(1f),
                            onClick = {
                                attachSheetOpen = false
                                android.widget.Toast
                                    .makeText(context, "Polls are coming soon", android.widget.Toast.LENGTH_SHORT)
                                    .show()
                            }
                        )
                        WhatsAppAttachOption(
                            icon = Icons.Filled.Event,
                            label = "Event",
                            tint = Color(0xFFFF3B6E),
                            modifier = Modifier.weight(1f),
                            onClick = {
                                attachSheetOpen = false
                                android.widget.Toast
                                    .makeText(context, "Events are coming soon", android.widget.Toast.LENGTH_SHORT)
                                    .show()
                            }
                        )
                        WhatsAppAttachOption(
                            icon = Icons.Filled.AutoAwesome,
                            label = "AI images",
                            tint = Color(0xFF34B7F1),
                            modifier = Modifier.weight(1f),
                            onClick = {
                                attachSheetOpen = false
                                android.widget.Toast
                                    .makeText(context, "AI images are coming soon", android.widget.Toast.LENGTH_SHORT)
                                    .show()
                            }
                        )
                    }
                }

                if (attachRecentMedia.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        attachRecentMedia.take(8).chunked(4).forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                rowItems.forEach { item ->
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(1f)
                                            .clickable {
                                                attachSheetOpen = false
                                                if (item.isVideo) {
                                                    videoReviewInitialCaption = ""
                                                    videoReviewPhotos = emptyList()
                                                    videoReviewUris = listOf(item.uri)
                                                } else {
                                                    photoEditorInitialCaption = ""
                                                    photoEditorUris = listOf(item.uri)
                                                }
                                            }
                                    ) {
                                        GalleryThumb(
                                            media = item,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        if (item.isVideo) {
                                            GalleryVideoBadge(
                                                durationMs = item.durationMs,
                                                modifier = Modifier
                                                    .align(Alignment.BottomStart)
                                                    .padding(5.dp)
                                            )
                                        }
                                    }
                                }
                                repeat(4 - rowItems.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    KeyboardSheetScaffold(
        controller = keyboardController,
        modifier = Modifier
            .fillMaxSize()
            .background(SignalCanvas),
        keyboardContent = { key ->
            when (key) {
                ChatKeyboards.Emoji -> EmojiKeyboard(
                    recents = recents,
                    onPick = {
                        draft = draft.insertAtCaret(it)
                        EmojiRecents.record(context, it)
                        recentsDirty = true
                    },
                    onBackspace = { draft = draft.deleteBeforeCaret() },
                    onSearchFocusChange = { focused ->
                        if (focused) keyboardController.keepSheetForIme()
                        else keyboardController.releaseSheetForIme()
                    },
                    stickers = stickers,
                    stickersImporting = importingStickers,
                    onImportStickers = importStickers,
                    onPickStickerFiles = { stickerFilePicker.launch(arrayOf("image/*")) },
                    onPickSticker = { sticker ->
                        stickerRecents = com.nanu.chat.signalpoc.ui.signal.emoji.StickerRecents
                            .record(context, sticker.id)
                        viewModel.sendSticker(sticker.file)
                    },
                    stickerRecents = stickerRecents,
                    stickerFavorites = stickerFavorites,
                    onRemoveSticker = { sticker ->
                        // Mirror WhatsApp: removing deletes the library entry and
                        // drops the sticker from My stickers and Recents so no
                        // tile points at a missing file.
                        stickerStore.remove(sticker)
                        stickerFavorites = com.nanu.chat.signalpoc.data.StickerFavorites
                            .remove(context, sticker.id)
                        stickerRecents = com.nanu.chat.signalpoc.ui.signal.emoji.StickerRecents
                            .remove(context, sticker.id)
                        android.widget.Toast
                            .makeText(context, "Sticker removed", android.widget.Toast.LENGTH_SHORT)
                            .show()
                    },
                    onPickGif = { gif -> viewModel.sendGifFromUrl(gif.sendUrl) }
                )
            }
        },
        content = {
            Scaffold(
                // imePadding lifts the whole Scaffold (top bar, list and
                // composer together) above the system keyboard, so the input
                // pill never ends up hidden behind it.
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding(),
                containerColor = SignalCanvas,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                topBar = {
                    // When messages are selected, swap the standard header for a
                    // contextual action bar that applies to the whole selection.
                    if (searchActive) {
                        TopAppBar(
                            navigationIcon = {
                                IconButton(onClick = { viewModel.closeSearch() }) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = "Close search",
                                        tint = Mist
                                    )
                                }
                            },
                            title = {
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = { viewModel.setSearchQuery(it) },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(Mint),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(searchFocusRequester),
                                    decorationBox = { inner ->
                                        if (searchQuery.isEmpty()) {
                                            Text(
                                                text = "Search messages",
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = MistMuted
                                            )
                                        }
                                        inner()
                                    }
                                )
                            },
                            actions = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Clear search",
                                            tint = MistMuted
                                        )
                                    }
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.surface,
                                titleContentColor = MaterialTheme.colorScheme.onSurface
                            )
                        )
                    } else if (selectionActive) {
                        TopAppBar(
                            navigationIcon = {
                                IconButton(onClick = {
                                    selectedMessages = emptyList()
                                    infoFor = null
                                    reactionPickerFor = null
                                    selectionMenuOpen = false
                                }) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Clear selection",
                                        tint = Mist
                                    )
                                }
                            },
                            title = {
                                // WhatsApp shows just the count: the icon row needs
                                // the horizontal space, and "2 selected" would wrap.
                                Text(
                                    text = selectedMessages.size.toString(),
                                    style = MaterialTheme.typography.titleLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            actions = {
                                IconButton(
                                    onClick = {
                                        val target = selectedMessages.firstOrNull() ?: return@IconButton
                                        selectedMessages = emptyList()
                                        viewModel.beginReply(target)
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Reply,
                                        contentDescription = "Reply",
                                        tint = Mist
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        val text = selectedMessages
                                            .joinToString("\n") {
                                                AttachmentEnvelope.preview(it.body)
                                            }
                                        if (text.isNotEmpty()) {
                                            clipboard.setText(AnnotatedString(text))
                                        }
                                        selectedMessages = emptyList()
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ContentCopy,
                                        contentDescription = "Copy",
                                        tint = Mist
                                    )
                                }
                                // Deleting is the one destructive action that stays a
                                // first-class icon, so it is never buried in the menu.
                                // It opens the scope picker first: the sender chooses
                                // between removing the message only here or for both
                                // sides, and either choice is confirmed.
                                Box {
                                    IconButton(
                                        onClick = {
                                            val targets = selectedMessages.filter {
                                                !it.deletedForEveryone
                                            }
                                            if (targets.isEmpty()) return@IconButton
                                            if (targets.any { it.canDeleteForEveryone }) {
                                                deleteMenuOpen = true
                                            } else {
                                                confirmDeleteForMe = targets
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Delete,
                                            contentDescription = "Delete",
                                            tint = Mist
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = deleteMenuOpen,
                                        onDismissRequest = { deleteMenuOpen = false }
                                    ) {
                                        val targets = selectedMessages.filter {
                                            !it.deletedForEveryone
                                        }
                                        DropdownMenuItem(
                                            text = { Text("Delete for me") },
                                            onClick = {
                                                deleteMenuOpen = false
                                                confirmDeleteForMe = targets
                                            }
                                        )
                                        val forEveryone = targets.filter { it.canDeleteForEveryone }
                                        if (forEveryone.isNotEmpty()) {
                                            DropdownMenuItem(
                                                text = { Text("Delete for everyone") },
                                                onClick = {
                                                    deleteMenuOpen = false
                                                    confirmDeleteForEveryone = forEveryone
                                                }
                                            )
                                        }
                                    }
                                }
                                // WhatsApp-style overflow: every remaining action is
                                // spelled out instead of shown as an icon, and Info only
                                // exists for a single selection.
                                Box {
                                    IconButton(onClick = { selectionMenuOpen = true }) {
                                        Icon(
                                            imageVector = Icons.Filled.MoreVert,
                                            contentDescription = "More options",
                                            tint = Mist
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = selectionMenuOpen,
                                        onDismissRequest = { selectionMenuOpen = false }
                                    ) {
                                        val single = selectedMessages.singleOrNull()
                                        if (single != null) {
                                            if (single.canEdit) {
                                                DropdownMenuItem(
                                                    text = { Text("Edit") },
                                                    onClick = {
                                                        selectionMenuOpen = false
                                                        viewModel.beginEdit(single)
                                                        selectedMessages = emptyList()
                                                    }
                                                )
                                            }
                                            DropdownMenuItem(
                                                text = { Text("Message info") },
                                                onClick = {
                                                    selectionMenuOpen = false
                                                    infoFor = single
                                                    selectedMessages = emptyList()
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = {
                                                    Text(if (single.pinned) "Unpin" else "Pin")
                                                },
                                                onClick = {
                                                    selectionMenuOpen = false
                                                    val alreadyPinned = messages.count { it.pinned && !it.deletedForEveryone && !it.deletedLocally }
                                                    if (!single.pinned && alreadyPinned >= MAX_PINNED) {
                                                        android.widget.Toast.makeText(
                                                            context,
                                                            "Maximum $MAX_PINNED pinned messages",
                                                            android.widget.Toast.LENGTH_LONG
                                                        ).show()
                                                    } else {
                                                        viewModel.setPinned(single, !single.pinned)
                                                    }
                                                    selectedMessages = emptyList()
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = {
                                                    Text(if (single.starred) "Unstar" else "Star")
                                                },
                                                onClick = {
                                                    selectionMenuOpen = false
                                                    viewModel.setStarred(single, !single.starred)
                                                    selectedMessages = emptyList()
                                                }
                                            )
                                            // WhatsApp opens the sticker options with a
                                            // double tap on the sticker itself, so the
                                            // overflow keeps only the message actions.
                                        }
                                        DropdownMenuItem(
                                            text = { Text("Select all") },
                                            onClick = {
                                                selectionMenuOpen = false
                                                selectedMessages = items
                                                    .filterIsInstance<ChatListItem.Bubble>()
                                                    .map { it.message }
                                            }
                                        )
                                        // Available whenever the selection holds at
                                        // least one message that can still be removed
                                        // for the other side.
                                        val deletableForEveryone = selectedMessages.filter {
                                            it.outgoing && !it.deletedForEveryone &&
                                                it.serverId != null
                                        }
                                        if (deletableForEveryone.isNotEmpty()) {
                                            DropdownMenuItem(
                                                text = { Text("Delete for everyone") },
                                                onClick = {
                                                    selectionMenuOpen = false
                                                    confirmDeleteForEveryone =
                                                        deletableForEveryone
                                                }
                                            )
                                        }
                                    }
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.surface,
                                titleContentColor = MaterialTheme.colorScheme.onSurface
                            )
                        )
                    } else {
                        // WhatsApp-measured header: 56dp tall, 48dp back and
                        // avatar slots, then 48/48/40dp call and menu actions.
                        // The title column gets exactly 128dp, enough for the
                        // full "last seen today at ..." line before it collapses
                        // to the clock only.
                        Surface(
                            color = MaterialTheme.colorScheme.background,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .statusBarsPadding()
                                    .height(56.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = {
                                        keyboardDriver.hideAll()
                                        onBack()
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = "Back",
                                        tint = Mist
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .clickable { showPeerAvatar = true },
                                    contentAlignment = Alignment.Center
                                ) {
                                    UserAvatar(
                                        name = peerName,
                                        userId = viewModel.peerId,
                                        store = viewModel.avatars,
                                        size = 40.dp
                                    )
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(start = 4.dp)
                                        .clickable { showProfile = true }
                                ) {
                                    Text(
                                        text = peerName,
                                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 23.sp),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    // Presence is reciprocal: when either side hides online
                                    // status, the header falls back to the encryption label.
                                    // Like WhatsApp, the full "last seen today at ..." line
                                    // shows briefly, then slides towards the avatar leaving
                                    // only the clock, so the header stays one line tall.
                                    val presenceShared = presenceVisible && ready?.peerPresenceVisible != false
                                    val lastSeenAt = peerPresence?.lastSeenAt
                                    val showLastSeen = presenceShared &&
                                        !peerTyping &&
                                        peerPresence?.online != true &&
                                        peerPresence?.presenceVisible == true &&
                                        lastSeenAt != null
                                    var lastSeenCollapsed by remember(
                                        lastSeenAt,
                                        peerTyping,
                                        peerPresence?.online,
                                        peerPresence?.presenceVisible,
                                        presenceShared
                                    ) { mutableStateOf(false) }
                                    LaunchedEffect(
                                        lastSeenAt,
                                        peerTyping,
                                        peerPresence?.online,
                                        peerPresence?.presenceVisible,
                                        presenceShared
                                    ) {
                                        lastSeenCollapsed = false
                                        if (showLastSeen) {
                                            delay(2_200)
                                            lastSeenCollapsed = true
                                        }
                                    }
                                    val fallback = if (ready?.connected == true) {
                                        "End-to-end encrypted"
                                    } else {
                                        "Reconnecting\u2026"
                                    }
                                    val statusText = when {
                                        peerTyping -> "typing\u2026"
                                        !presenceShared -> fallback
                                        peerPresence?.online == true -> "online"
                                        showLastSeen && lastSeenAt != null -> {
                                            if (lastSeenCollapsed) {
                                                formatLastSeenShort(lastSeenAt)
                                            } else {
                                                formatLastSeen(lastSeenAt)
                                            }
                                        }
                                        else -> fallback
                                    }
                                    val statusColor = when {
                                        peerTyping -> Mint
                                        presenceShared && peerPresence?.online == true -> Mint
                                        else -> MistMuted
                                    }
                                    AnimatedContent(
                                        targetState = statusText,
                                        modifier = Modifier.height(16.dp),
                                        contentAlignment = Alignment.CenterStart,
                                        transitionSpec = {
                                            (slideInHorizontally(tween(260)) { it / 2 } +
                                                fadeIn(tween(200, delayMillis = 60))) togetherWith
                                                (slideOutHorizontally(tween(260)) { -it / 2 } +
                                                    fadeOut(tween(160)))
                                        },
                                        label = "presenceStatus"
                                    ) { text ->
                                        // The expanded "last seen yesterday at ..."
                                        // line is the longest header string; at
                                        // 8.8sp it fits the 128dp title column
                                        // without an ellipsis. Short statuses use
                                        // WhatsApp's 13sp subtitle.
                                        val expandedLastSeen = text.startsWith("last seen ")
                                        val statusStyle = if (expandedLastSeen) {
                                            MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 8.8.sp,
                                                lineHeight = 12.sp,
                                                letterSpacing = 0.sp
                                            )
                                        } else {
                                            MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 13.sp,
                                                lineHeight = 16.sp,
                                                letterSpacing = 0.sp
                                            )
                                        }
                                        Text(
                                            text = text,
                                            style = statusStyle,
                                            color = statusColor,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { startCall(true) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Videocam,
                                        contentDescription = "Video call",
                                        tint = MistMuted
                                    )
                                }
                                IconButton(
                                    onClick = { startCall(false) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Call,
                                        contentDescription = "Voice call",
                                        tint = MistMuted
                                    )
                                }
                                Box(
                                    modifier = Modifier.size(40.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CompositionLocalProvider(
                                        LocalMinimumInteractiveComponentSize provides 40.dp
                                    ) {
                                        IconButton(
                                            onClick = { topMenuOpen = true },
                                            modifier = Modifier.size(40.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.MoreVert,
                                                contentDescription = "Chat options",
                                                tint = MistMuted
                                            )
                                        }
                                    }
                                    WhatsAppChatMenu(
                                        expanded = topMenuOpen,
                                        onDismissRequest = { topMenuOpen = false },
                                        muted = muted,
                                        onViewContact = {
                                            topMenuOpen = false
                                            showProfile = true
                                        },
                                        onMedia = {
                                            topMenuOpen = false
                                            val newest = photos.lastOrNull()
                                            if (newest == null) {
                                                android.widget.Toast.makeText(
                                                    context,
                                                    "No media in this chat yet",
                                                    android.widget.Toast.LENGTH_SHORT
                                                ).show()
                                            } else {
                                                viewerFor = newest
                                            }
                                        },
                                        onSearch = {
                                            topMenuOpen = false
                                            viewModel.openSearch()
                                        },
                                        onToggleMute = {
                                            topMenuOpen = false
                                            viewModel.setMuted(!muted)
                                        },
                                        onDisappearing = {
                                            topMenuOpen = false
                                            showDisappearingInfo = true
                                        },
                                        onWallpaper = {
                                            topMenuOpen = false
                                            showWallpaperPicker = true
                                        },
                                        onMore = {
                                            topMenuOpen = false
                                            showMoreActions = true
                                        }
                                    )
                                }
                            }
                        }
                    }
                },
                bottomBar = {
                    Composer(
                        value = draft,
                        onValueChange = { draft = it },
                        onSend = send,
                        onTypingStart = { viewModel.onTypingStart() },
                        onTypingStop = { viewModel.onTypingStop() },
                        replyPreview = if (editing == null) replyPreview else null,
                        onCancelReply = { viewModel.cancelReply() },
                        onReplyPreviewClick = {
                            replyJumpTarget?.let { jumpToMessage(it) }
                        },
                        editPreview = editPreview,
                        onCancelEdit = {
                            viewModel.cancelEdit()
                            draft = TextFieldValue("")
                        },
                        onToggleEmoji = {
                            keyboardDriver.toggleInput(ChatKeyboards.Emoji)
                        },
                        onAttach = {
                            waHaptics.key()
                            // Paperclip: Photos, Camera, Location and Contact.
                            keyboardDriver.hideAll()
                            attachSheetOpen = true
                        },
                        onEmoji = { draft = draft.insertAtCaret(it) },
                        onTextFieldFocus = onTextFieldFocus,
                        emojiActive = keyboardController.isShowing,
                        onCamera = {
                            // Camera glyph opens the in-app camera directly, like
                            // WhatsApp; attachments live behind the paperclip.
                            launchCamera()
                        },
                        onMic = onMicTapped,
                        recordingElapsedMs = if (isRecording) recordingElapsedMs else null,
                        onCancelRecording = cancelRecording,
                        onSendRecording = sendRecording
                    )
                }
            ) { padding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                ) {
                    // WhatsApp's cream doodle canvas sits behind every state of
                    // the conversation, including the empty and loading states.
                    ChatWallpaper()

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

                        else -> Box(modifier = Modifier.fillMaxSize()) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                if (pinnedBanner != null) {
                                    PinnedBanner(
                                        text = AttachmentEnvelope.preview(pinnedBanner.body),
                                        onClick = { jumpToMessage(pinnedBanner) }
                                    )
                                }
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .weight(1f),
                                    contentPadding = PaddingValues(
                                        horizontal = BubbleDimens.edgeMargin,
                                        vertical = 14.dp
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(BubbleDimens.runInset)
                                ) {
                                    items(items, key = { itemKey(it) }) { item ->
                                        when (item) {
                                            is ChatListItem.Header -> Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(
                                                        top = BubbleDimens.headerGap,
                                                        bottom = BubbleDimens.headerGap / 2
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                DayChip(label = item.label)
                                            }

                                            is ChatListItem.Unread -> Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 4.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(11.dp))
                                                        .background(WaPillBackground)
                                                        .padding(horizontal = 20.dp, vertical = 8.dp)
                                                ) {
                                                    Text(
                                                        text = if (item.count == 1) {
                                                            "1 unread message"
                                                        } else {
                                                            "${item.count} unread messages"
                                                        },
                                                        style = MaterialTheme.typography.labelSmall.copy(
                                                            fontWeight = FontWeight.Medium,
                                                            fontSize = 12.5.sp
                                                        ),
                                                        color = WaPillTextStrong
                                                    )
                                                }
                                            }

                                            is ChatListItem.CallLog -> CallLogBubble(
                                                entry = item.entry,
                                                onCallBack = {
                                                    startCall(item.entry.video)
                                                }
                                            )

                                            is ChatListItem.Bubble -> {
                                                val message = item.message
                                                val position = item.runPosition
                                                val quoted = message.replyToServerId?.let { messagesByServerId[it] }
                                                val selected = message.id in selectedIds
                                                // A new run (different sender, a long
                                                // pause, or a day change) gets a wider
                                                // gap than bubbles in the same run. The
                                                // LazyColumn itself already contributes
                                                // runInset between every pair of items.
                                                val runSpacing = when (position) {
                                                    BubbleRunPosition.Alone,
                                                    BubbleRunPosition.Start ->
                                                        (BubbleDimens.runGap - BubbleDimens.runInset)
                                                            .coerceAtLeast(0.dp)
                                                    else -> 0.dp
                                                }
                                                // The reaction bar lives in normal flow above the
                                                // bubble: an offset outside the item's bounds would
                                                // draw correctly but never receive touches.
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(top = runSpacing)
                                                ) {
                                                    // Only a single selected message shows reactions;
                                                    // in multi-select the bar gets out of the way.
                                                    if (selected && selectedMessages.size == 1) {
                                                        val serverId = message.serverId
                                                        val myReaction = message.reactions.orEmpty()
                                                            .firstOrNull { it.userId == viewModel.ownUserId }
                                                            ?.emoji
                                                            .orEmpty()
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                // Nudge the pill down so it
                                                                // floats over the bubble's top
                                                                // edge, the way WhatsApp's does.
                                                                .offset(y = 12.dp)
                                                                .zIndex(1f),
                                                            horizontalArrangement = if (message.outgoing) {
                                                                Arrangement.End
                                                            } else {
                                                                Arrangement.Start
                                                            }
                                                        ) {
                                                            val reactions = message.reactions ?: emptyList()
                                                            MessageActionBar(
                                                                reactions = reactions.map { it.emoji },
                                                                myReaction = myReaction,
                                                                onReaction = { emoji ->
                                                                    if (!message.outgoing) {
                                                                        waHaptics.reaction()
                                                                    } else {
                                                                        waHaptics.tick()
                                                                    }
                                                                    when {
                                                                        serverId == null -> Unit
                                                                        emoji == "+" -> {
                                                                            // Open the full emoji picker.
                                                                            reactionPickerFor = message
                                                                        }
                                                                        myReaction == emoji ->
                                                                            viewModel.removeReaction(serverId, emoji)
                                                                        else ->
                                                                            viewModel.addReaction(serverId, emoji)
                                                                    }
                                                                    // A sent reaction ends the action, exactly
                                                                    // like WhatsApp: the message is deselected so
                                                                    // the pill disappears and the chat is usable.
                                                                    if (emoji != "+") {
                                                                        selectedMessages = emptyList()
                                                                    }
                                                                }
                                                            )
                                                        }
                                                    }

                                                    MessageBubble(
                                                        message = message,
                                                        position = position,
                                                        quotedAuthor = when {
                                                            message.replyToServerId == null -> null
                                                            quoted == null -> peerName
                                                            quoted.outgoing -> "You"
                                                            else -> peerName
                                                        },
                                                        quotedText = when {
                                                            quoted == null -> "Original message not available"
                                                            quoted.deletedForEveryone -> DELETED_TEXT
                                                            else -> AttachmentEnvelope.preview(quoted.body)
                                                        },
                                                        onQuoteClick = message.replyToServerId?.let { target ->
                                                            { scrollToServerId(target) }
                                                        },
                                                        selectionActive = selectionActive,
                                                        isSelected = selected,
                                                        onLongPress = { tapped ->
                                                            waHaptics.key()
                                                            if (selectedMessages.isEmpty()) {
                                                                // First long-press: select this message and show reaction bar
                                                                selectedMessages = listOf(tapped)
                                                                reactionPickerFor = null
                                                            } else if (selectedMessages.any { it.id == tapped.id }) {
                                                                // Deselect this message
                                                                selectedMessages = selectedMessages.filterNot { it.id == tapped.id }
                                                                if (selectedMessages.isEmpty()) {
                                                                    reactionPickerFor = null
                                                                }
                                                            } else {
                                                                // Add to selection: hide reaction bar (multi-select mode)
                                                                selectedMessages = selectedMessages + tapped
                                                                reactionPickerFor = null
                                                            }
                                                        },
                                                        onClick = {
                                                            if (selectedMessages.isNotEmpty()) {
                                                                waHaptics.tick()
                                                                // In selection mode: toggle this message
                                                                selectedMessages =
                                                                    if (selectedIds.contains(message.id)) {
                                                                        selectedMessages.filterNot {
                                                                            it.id == message.id
                                                                        }
                                                                    } else {
                                                                        selectedMessages + message
                                                                    }
                                                                // If we're down to 1 message, we can show reactions again
                                                                if (selectedMessages.size == 1) {
                                                                    reactionPickerFor = null
                                                                } else {
                                                                    reactionPickerFor = null
                                                                }
                                                            } else {
                                                                keyboardDriver.hideAll()
                                                            }
                                                        },
                                                        onSwipeReply = { message ->
    if (!message.deletedForEveryone && !message.deletedLocally) {
        viewModel.beginReply(message)
        keyboardDriver.showSoftkey()
    }
},
                                                        loadAttachment = viewModel::loadAttachment,
                                                        autoDownloadMedia = autoDownloadMedia,
                                                        onOpenMedia = { msg ->
                                                            val meta = AttachmentEnvelope.decode(msg.body)
                                                            if (meta != null && AttachmentEnvelope.isVideo(meta)) {
                                                                videoPlaybackFor = msg
                                                            } else {
                                                                viewerFor = msg
                                                            }
                                                        },
                                                        onStickerOptions = { stickerOptionsFor = it },
                                                        onToggleReaction = { target, emoji ->
                                                            if (!target.outgoing) {
                                                                waHaptics.reaction()
                                                            } else {
                                                                waHaptics.tick()
                                                            }
                                                            val serverId = target.serverId
                                                            if (serverId != null) {
                                                                val mine = target.reactions.orEmpty()
                                                                    .firstOrNull { it.userId == viewModel.ownUserId }
                                                                    ?.emoji
                                                                if (mine == emoji) {
                                                                    viewModel.removeReaction(serverId, emoji)
                                                                } else {
                                                                    viewModel.addReaction(serverId, emoji)
                                                                }
                                                            }
                                                        },
                                                        viewModel = viewModel
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                // Typing indicator below message list (WhatsApp/Telegram style)
                                if (peerTyping) {
                                    TypingIndicator(
                                        peerName = peerName,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(
                                                start = BubbleDimens.edgeMargin,
                                                end = BubbleDimens.edgeMargin,
                                                bottom = 12.dp
                                            )
                                    )
                                }
                            }

                            // WhatsApp's "go to latest message" arrow, with the
                            // unread badge while new messages arrive off-screen.
                            if (showJumpToLatest) {
                                ScrollToLatestButton(
                                    unread = unreadWhileScrolled,
                                    onClick = {
                                        scope.launch {
                                            listState.animateScrollToItem(items.lastIndex)
                                        }
                                    },
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(end = 14.dp, bottom = 14.dp)
                                )
                            }
                        }
                    }

                    // Search results sheet covers the conversation while the
                    // search bar is open. Tapping a result closes search and
                    // scrolls the conversation to that message.
                    if (searchActive) {
                        SearchResultsOverlay(
                            query = searchQuery,
                            results = searchResults,
                            peerName = peerName,
                            onSelect = { target ->
                                viewModel.closeSearch()
                                jumpToMessage(target)
                            }
                        )
                    }
                }
            }
        }
    )

    // WhatsApp's full-screen photo viewer sits above the chat chrome. Its
    // actions reuse the chat screen's existing flows so deleting or starring
    // from the viewer behaves exactly like doing it from the bubble.
    viewerFor?.let { message ->
        // Fall back to the tapped photo if it is not (yet) in the derived list.
        val viewerPhotos = remember(photos, message) {
            if (photos.any { it.id == message.id }) photos else listOf(message)
        }
        WhatsAppMediaViewer(
            photos = viewerPhotos,
            startIndex = viewerPhotos.indexOfFirst { it.id == message.id }.coerceAtLeast(0),
            peerName = peerName,
            peerId = viewModel.peerId,
            avatarStore = viewModel.avatars,
            onDismiss = { viewerFor = null },
            onReply = { current ->
                viewerFor = null
                viewModel.beginReply(current)
                keyboardDriver.showSoftkey()
            },
            onStar = { current -> viewModel.setStarred(current, !current.starred) },
            onInfo = { current ->
                viewerFor = null
                infoFor = current
            },
            onDelete = { current ->
                viewerFor = null
                if (current.canDeleteForEveryone) {
                    confirmDeleteForEveryone = listOf(current)
                } else {
                    confirmDeleteForMe = listOf(current)
                }
            },
            loadAttachment = viewModel::loadAttachment,
            onMediaOpened = { viewModel.markViewOnceOpened(it) }
        )
    }

    videoPlaybackFor?.let { message ->
        VideoPlaybackDialog(
            message = message,
            loadAttachment = viewModel::loadAttachment,
            onDismiss = { videoPlaybackFor = null }
        )
    }

    videoReviewUris.takeIf { it.isNotEmpty() }?.let { uris ->
        VideoReviewDialog(
            uris = uris,
            initialHd = photoQuality == PhotoQuality.HD,
            initialCaption = videoReviewInitialCaption,
            recipientName = peerName,
            onDismiss = {
                videoReviewUris = emptyList()
                videoReviewPhotos = emptyList()
                videoReviewInitialCaption = ""
            },
            onSend = { result ->
                val photos = videoReviewPhotos
                videoReviewUris = emptyList()
                videoReviewPhotos = emptyList()
                videoReviewInitialCaption = ""
                photoQuality = if (result.hd) PhotoQuality.HD else PhotoQuality.Standard
                if (result.uris.isNotEmpty()) {
                    viewModel.sendVideos(
                        result.uris,
                        caption = result.caption,
                        hd = result.hd
                    )
                }
                photos.forEachIndexed { index, uri ->
                    viewModel.sendImage(
                        uri = uri,
                        quality = photoQuality,
                        caption = if (result.uris.isEmpty() && index == 0) result.caption else ""
                    )
                }
            }
        )
    }

    if (showFilesPicker) {
        FilesPickerDialog(
            onDismiss = { showFilesPicker = false },
            onSendDocument = { uri ->
                showFilesPicker = false
                viewModel.sendDocument(uri)
            },
            onChooseGallery = {
                showFilesPicker = false
                showMediaGallery = true
            },
            onScanDocument = {
                showFilesPicker = false
                launchCamera()
            }
        )
    }

    if (showMediaGallery) {
        MediaGalleryPickerDialog(
            initialHd = photoQuality == PhotoQuality.HD,
            onDismiss = { showMediaGallery = false },
            onEdit = { picks, caption, hd ->
                showMediaGallery = false
                photoQuality = if (hd) PhotoQuality.HD else PhotoQuality.Standard
                val photos = picks.filter { !it.isVideo }.map { it.uri }
                val videos = picks.filter { it.isVideo }.map { it.uri }
                if (videos.isNotEmpty()) {
                    videoReviewInitialCaption = caption
                    videoReviewPhotos = photos
                    videoReviewUris = videos
                } else if (photos.isNotEmpty()) {
                    photoEditorInitialCaption = caption
                    photoEditorUris = photos
                }
            },
            onSend = { picks, caption, hd ->
                showMediaGallery = false
                photoQuality = if (hd) PhotoQuality.HD else PhotoQuality.Standard
                viewModel.sendGalleryPicks(
                    picks = picks.map { it.uri to it.isVideo },
                    caption = caption,
                    hd = hd
                )
            }
        )
    }

    if (showPeerAvatar) {
        FullScreenAvatar(
            name = peerName,
            userId = viewModel.peerId,
            store = viewModel.avatars,
            onDismiss = { showPeerAvatar = false }
        )
    }

    val stickerSheetMessage = stickerOptionsFor
    LaunchedEffect(stickerSheetMessage?.id) {
        val target = stickerSheetMessage ?: return@LaunchedEffect
        stickerInfoReady = false
        stickerSavedId = null
        stickerIsFavorite = false
        val id = runCatching { viewModel.savedStickerId(target) }.getOrNull()
        stickerSavedId = id
        stickerIsFavorite = id != null &&
            com.nanu.chat.signalpoc.data.StickerFavorites.contains(context, id)
        stickerInfoReady = true
    }

    if (stickerSheetMessage != null && stickerInfoReady) {
        com.nanu.chat.signalpoc.ui.signal.emoji.StickerOptionsSheet(
            previewPath = stickerSheetMessage.attachmentPath,
            loadPreview = { viewModel.loadAttachment(stickerSheetMessage) },
            initialSavedId = stickerSavedId,
            initialFavorite = stickerIsFavorite,
            packLabel = "NanuChat • Stickers",
            onSave = { viewModel.ensureStickerSaved(stickerSheetMessage) },
            onAddFavorite = { id ->
                stickerFavorites =
                    com.nanu.chat.signalpoc.data.StickerFavorites.add(context, id)
                true
            },
            onRemoveFavorite = { id ->
                stickerFavorites =
                    com.nanu.chat.signalpoc.data.StickerFavorites.remove(context, id)
                true
            },
            onRemove = { id ->
                val ok = viewModel.removeSticker(id)
                if (ok) {
                    stickerFavorites =
                        com.nanu.chat.signalpoc.data.StickerFavorites.remove(context, id)
                }
                ok
            },
            onDismiss = {
                stickerOptionsFor = null
                stickerInfoReady = false
            }
        )
    }

    if (showProfile) {
        ChatProfileScreen(
            peerName = peerName,
            peerId = viewModel.peerId,
            avatars = viewModel.avatars,
            status = when {
                peerTyping -> "typing…"
                !(presenceVisible && ready?.peerPresenceVisible != false) -> "End-to-end encrypted"
                peerPresence?.online == true -> "online"
                peerPresence?.presenceVisible == true ->
                    peerPresence?.lastSeenAt?.let { formatLastSeen(it) } ?: "End-to-end encrypted"
                else -> "End-to-end encrypted"
            },
            messages = messages,
            readReceiptsEnabled = receiptsEnabled,
            presenceVisible = presenceVisible,
            onToggleReadReceipts = { viewModel.setReadReceiptsEnabled(!receiptsEnabled) },
            onTogglePresence = { viewModel.setPresenceVisible(!presenceVisible) },
            loadAttachment = { viewModel.loadAttachment(it) },
            onJumpToMessage = { target -> jumpToMessage(target) },
            onClearChat = { viewModel.clearChat() },
            onDismiss = { showProfile = false }
        )
    }

    if (showDisappearingInfo) {
        AlertDialog(
            onDismissRequest = { showDisappearingInfo = false },
            title = { Text("Disappearing messages") },
            text = {
                Text(
                    "Off\n\n" +
                        "Messages in this chat stay in your history. Turning " +
                        "disappearing messages on is not available yet."
                )
            },
            confirmButton = {
                TextButton(onClick = { showDisappearingInfo = false }) { Text("OK") }
            }
        )
    }

    if (showWallpaperPicker) {
        val currentWallpaper by viewModel.wallpaper.collectAsStateWithLifecycle()
        val customWallpaper by viewModel.customWallpaper.collectAsStateWithLifecycle()
        val wallpaperAmoled by viewModel.wallpaperAmoled.collectAsStateWithLifecycle()
        WallpaperPickerDialog(
            current = currentWallpaper,
            customImage = customWallpaper,
            amoled = wallpaperAmoled,
            onSelect = viewModel::setWallpaper,
            onCustomWallpaper = viewModel::setCustomWallpaper,
            onRemoveCustom = viewModel::removeCustomWallpaper,
            onDismiss = { showWallpaperPicker = false }
        )
    }

    if (showMoreActions) {
        AlertDialog(
            onDismissRequest = { showMoreActions = false },
            title = { Text("More") },
            text = {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                showMoreActions = false
                                confirmClearChat = true
                            }
                            .padding(vertical = 12.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = null,
                            tint = MistMuted,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(14.dp))
                        Text("Clear chat", style = MaterialTheme.typography.bodyLarge)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMoreActions = false }) { Text("Close") }
            }
        )
    }

    if (confirmClearChat) {
        AlertDialog(
            onDismissRequest = { confirmClearChat = false },
            title = { Text("Clear chat?") },
            text = {
                Text(
                    "All messages in this chat will be deleted from this device. " +
                        "Messages already on your contact's phone are not affected."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearChat = false
                        viewModel.clearChat()
                        onBack()
                    }
                ) {
                    Text("Clear", color = WaAccent)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearChat = false }) { Text("Cancel") }
            }
        )
    }

    if (confirmDeleteForMe.isNotEmpty()) {
        DeleteForMeDialog(
            count = confirmDeleteForMe.size,
            onDismiss = { confirmDeleteForMe = emptyList() },
            onConfirm = {
                val targets = confirmDeleteForMe
                confirmDeleteForMe = emptyList()
                selectedMessages = emptyList()
                selectionMenuOpen = false
                deleteMenuOpen = false
                targets.forEach { viewModel.deleteForMe(it) }
            }
        )
    }

    if (confirmDeleteForEveryone.isNotEmpty()) {
        DeleteForEveryoneDialog(
            peerName = peerName,
            count = confirmDeleteForEveryone.size,
            onDismiss = { confirmDeleteForEveryone = emptyList() },
            onConfirm = {
                val targets = confirmDeleteForEveryone
                confirmDeleteForEveryone = emptyList()
                selectedMessages = emptyList()
                selectionMenuOpen = false
                targets.forEach { viewModel.deleteForEveryone(it) }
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

    reactionPickerFor?.let { message ->
        val serverId = message.serverId ?: return@let
        ReactionPickerDialog(
            onDismiss = { reactionPickerFor = null },
            onReaction = { emoji ->
                if (!message.outgoing) {
                    waHaptics.reaction()
                } else {
                    waHaptics.tick()
                }
                reactionPickerFor = null
                selectedMessages = emptyList()
                viewModel.addReaction(serverId, emoji)
            }
        )
    }

    if (photoEditorUris.isNotEmpty()) {
        // A dedicated dialog window: it keeps the photo pinned while the IME
        // opens and lets the caption bar ride above the keyboard (see
        // ChatPhotoEditorScreen's window setup), instead of resizing the whole
        // conversation underneath.
        Dialog(
            onDismissRequest = {
                photoEditorUris = emptyList()
                photoEditorInitialCaption = ""
            },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
                dismissOnClickOutside = false
            )
        ) {
            ChatPhotoEditorScreen(
                uris = photoEditorUris,
                initialHd = photoQuality == PhotoQuality.HD,
                initialCaption = photoEditorInitialCaption,
                onClose = {
                    photoEditorUris = emptyList()
                    photoEditorInitialCaption = ""
                },
                onSend = { items, hd ->
                    photoQuality = if (hd) PhotoQuality.HD else PhotoQuality.Standard
                    photoEditorUris = emptyList()
                    photoEditorInitialCaption = ""
                    viewModel.sendEditedImages(items, photoQuality)
                }
            )
        }
    }
}

private const val DELETED_TEXT = "This message was deleted"
private const val MAX_PINNED = 5

/** WhatsApp allows editing for 15 minutes after sending. */
private const val EDIT_WINDOW_SECONDS = 15L * 60L

/** Only a message this device sent, still present, can be revoked for both sides. */
private val ChatMessageEntity.canDeleteForEveryone: Boolean
    get() = outgoing && !deletedForEveryone && serverId != null

/** Only an outgoing, live, server-backed text message can be edited. */
private val ChatMessageEntity.canEdit: Boolean
    get() {
        if (!outgoing || deletedForEveryone || deletedLocally) return false
        if (serverId == null) return false
        if (attachmentId != null) return false
        val nowSeconds = System.currentTimeMillis() / 1000
        return nowSeconds - timestamp <= EDIT_WINDOW_SECONDS
    }

// ---------------------------------------------------------------------------
// Message list model with run positions
// ---------------------------------------------------------------------------

private sealed interface ChatListItem {
    data class Header(val key: Int, val label: String) : ChatListItem
    data class Unread(val count: Int) : ChatListItem
    data class Bubble(
        val message: ChatMessageEntity,
        val runPosition: BubbleRunPosition
    ) : ChatListItem
    data class CallLog(val entry: CallLogEntry) : ChatListItem
}

private fun buildChatItemsWithRunPositions(
    messages: List<ChatMessageEntity>,
    callLogs: List<CallLogEntry> = emptyList()
): List<ChatListItem> {
    // Merge the encrypted message timeline with the local call history so call
    // bubbles appear in chronological order alongside messages.
    val timeline = ArrayList<ChatListItem>(messages.size + callLogs.size + 2)
    val sortedLogs = callLogs.sortedBy { it.timestamp }
    var mi = 0
    var ci = 0
    var currentDay = Int.MIN_VALUE
    val bubbleMessages = mutableListOf<ChatMessageEntity>()

    fun addHeaderIfNeeded(timestamp: Long) {
        val key = dayKey(timestamp)
        if (key != currentDay) {
            timeline += ChatListItem.Header(key, formatDayHeader(timestamp))
            currentDay = key
        }
    }

    while (mi < messages.size || ci < sortedLogs.size) {
        val message = messages.getOrNull(mi)
        val call = sortedLogs.getOrNull(ci)
        val takeMessage = when {
            call == null -> true
            message == null -> false
            // Chat rows use epoch seconds while call logs store epoch millis.
            else -> toEpochMillis(message.timestamp) <= call.timestamp
        }
        if (takeMessage && message != null) {
            addHeaderIfNeeded(message.timestamp)
            timeline += ChatListItem.Bubble(message, BubbleRunPosition.Alone)
            bubbleMessages += message
            mi++
        } else if (call != null) {
            addHeaderIfNeeded(call.timestamp)
            timeline += ChatListItem.CallLog(call)
            ci++
        }
    }

    // Assign run positions to bubble messages
    val positions = assignRunPositions(
        items = bubbleMessages,
        author = { it.peerId },
        outgoing = { it.outgoing },
        timestamp = { it.timestamp },
        breaksRun = { it.replyToServerId != null || it.deletedForEveryone },
        dayChanged = { prev, curr -> dayKey(prev.timestamp) != dayKey(curr.timestamp) }
    )

    // Replace placeholder positions with actual ones
    var bubbleIndex = 0
    return timeline.map { item ->
        if (item is ChatListItem.Bubble) {
            val pos = positions[bubbleIndex]
            bubbleIndex++
            item.copy(runPosition = pos)
        } else {
            item
        }
    }
}

private fun itemKey(item: ChatListItem): String = when (item) {
    is ChatListItem.Header -> "day-${item.key}"
    is ChatListItem.Unread -> "unread"
    is ChatListItem.Bubble -> "msg-${item.message.id}"
    is ChatListItem.CallLog -> "call-${item.entry.id}"
}

@Composable
private fun CallLogBubble(
    entry: CallLogEntry,
    onCallBack: () -> Unit
) {
    val outgoing = entry.outgoing
    val dark = LocalNanuPalette.current.isDark
    val haptic = rememberWaHaptics()
    val bubbleBg = if (outgoing) SignalOutgoingBubble else SignalIncomingBubble
    val titleColor = if (outgoing) SignalOutgoingText else SignalIncomingText
    val subColor = if (outgoing) SignalOutgoingMeta else MistMuted
    val iconTint = when {
        entry.missed -> Coral
        outgoing -> SignalOutgoingMeta
        else -> MistMuted
    }
    val icon = when {
        entry.video && entry.missed -> Icons.Filled.VideocamOff
        entry.video -> Icons.Filled.Videocam
        entry.missed -> Icons.Filled.PhoneMissed
        else -> Icons.Filled.Call
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = if (outgoing) BubbleDimens.sideLane else 0.dp,
                end = if (outgoing) 0.dp else BubbleDimens.sideLane
            )
    ) {
        Row(
            modifier = Modifier
                .align(if (outgoing) Alignment.CenterEnd else Alignment.CenterStart)
                .widthIn(max = BubbleDimens.maxTextWidth)
                .clip(RoundedCornerShape(12.dp))
                .background(bubbleBg)
                .clickable {
                    haptic.key()
                    onCallBack()
                }
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(
                        if (dark) Color.White.copy(alpha = 0.08f)
                        else Color.Black.copy(alpha = 0.06f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = entry.title(),
                    color = titleColor,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = entry.bubbleSubtitle(),
                        color = subColor,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = formatClock(entry.timestamp),
                        color = subColor,
                        fontSize = 11.sp,
                        maxLines = 1,
                        modifier = Modifier.align(Alignment.Bottom)
                    )
                }
            }
        }
    }
}

/** A quoted message rendered either in a bubble or above the composer. */
private data class QuotePreview(
    val author: String,
    val text: String,
    /** Local copy of the quoted media, when it has one, for the reply thumbnail. */
    val thumbPath: String? = null
)

// Deletes the last user-perceived character, keeping surrogate pairs intact so
// the backspace key in the emoji keyboard never leaves half an emoji behind.
/** Inserts [insert] at the caret (or replaces the selection) and moves the caret past it. */
private fun TextFieldValue.insertAtCaret(insert: String): TextFieldValue {
    val start = selection.min.coerceIn(0, text.length)
    val end = selection.max.coerceIn(0, text.length)
    val updated = text.replaceRange(start, end, insert)
    return copy(text = updated, selection = TextRange(start + insert.length))
}

/**
 * Deletes the selection, or one whole grapheme before the caret.
 *
 * A grapheme can span several chars (surrogate pairs, skin tones, ZWJ
 * sequences), so deleting a single char would leave half an emoji behind.
 */
private fun TextFieldValue.deleteBeforeCaret(): TextFieldValue {
    if (text.isEmpty()) return this
    val sel = selection
    if (!sel.collapsed) {
        val start = sel.min.coerceIn(0, text.length)
        val end = sel.max.coerceIn(0, text.length)
        return copy(
            text = text.removeRange(start, end),
            selection = TextRange(start)
        )
    }
    val caret = sel.start.coerceIn(0, text.length)
    if (caret == 0) return this
    val start = previousGraphemeBoundary(text, caret)
    return copy(
        text = text.removeRange(start, caret),
        selection = TextRange(start)
    )
}

private fun previousGraphemeBoundary(text: String, caret: Int): Int {
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
        // ICU knows about ZWJ sequences and skin-tone modifiers.
        val boundary = runCatching {
            val iterator = android.icu.text.BreakIterator.getCharacterInstance()
            iterator.setText(text)
            iterator.preceding(caret)
        }.getOrNull()
        if (boundary != null && boundary in 0 until caret) return boundary
    }
    var index = caret - 1
    if (index > 0 && text[index].isLowSurrogate() && text[index - 1].isHighSurrogate()) {
        index--
    }
    return index.coerceAtLeast(0)
}

// ---------------------------------------------------------------------------
// Bubbles with run positions
// ---------------------------------------------------------------------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: ChatMessageEntity,
    position: BubbleRunPosition,
    quotedAuthor: String?,
    quotedText: String,
    onQuoteClick: (() -> Unit)?,
    selectionActive: Boolean,
    isSelected: Boolean,
    onLongPress: (ChatMessageEntity) -> Unit,
    onClick: () -> Unit,
    onSwipeReply: (ChatMessageEntity) -> Unit,
    loadAttachment: suspend (ChatMessageEntity) -> String?,
    autoDownloadMedia: Boolean = false,
    onOpenMedia: (ChatMessageEntity) -> Unit,
    onStickerOptions: (ChatMessageEntity) -> Unit = {},
    onToggleReaction: (ChatMessageEntity, String) -> Unit = { _, _ -> },
    viewModel: com.nanu.chat.signalpoc.ui.vm.ChatViewModel
) {
    val outgoing = message.outgoing
    val deleted = message.deletedForEveryone
    // Location / contact cards and maps links need the host context.
    val context = LocalContext.current
    val bubbleDensity = LocalDensity.current
    val meta = remember(message.body) { AttachmentEnvelope.decode(message.body) }
    val isMedia = !deleted && meta != null && message.attachmentId != null
    val isVoice = isMedia && AttachmentEnvelope.isAudio(meta)
    // Stickers and GIFs share the encrypted attachment path with photos but
    // render differently: stickers are borderless, GIFs animate in place.
    val isSticker = isMedia && AttachmentEnvelope.isSticker(meta)
    val isGif = isMedia && AttachmentEnvelope.isGif(meta)
    val isVideo = isMedia && AttachmentEnvelope.isVideo(meta)
    val isVideoNote = isMedia && AttachmentEnvelope.isVideoNote(meta)
    val isDocument = isMedia && AttachmentEnvelope.isDocument(meta)
    /** True when the media is marked view-once (disappears after first open). */
    val isViewOnce = isMedia && meta?.viewOnce == true
    // Stickers get no bubble chrome at all; photos keep the 3dp media inset.
    val mediaInset = isMedia && !isVoice && !isSticker
    val plainBody = remember(message.body) { AttachmentEnvelope.preview(message.body) }
    // Location / contact shares are still text messages under the hood; the
    // marker decides whether the bubble renders a card instead of the payload.
    val special = if (deleted) null else remember(message.body) { SpecialMessage.decode(message.body) }
    // WhatsApp drops the bubble for a message that is nothing but up to three
    // emoji, draws them large, and plays the animation for the supported ones.
    val emojiOnly = !deleted && !isMedia && quotedAuthor == null &&
        EmojiText.isEmojiOnly(plainBody)
    // A text body with a link gets a WhatsApp-style preview card underneath.
    val linkUrl = if (deleted || isMedia || special != null || emojiOnly) {
        null
    } else {
        remember(plainBody) { LinkMetadata.firstUrl(plainBody) }
    }
    // Stickers and emoji-only bubbles have no bubble chrome, so the tail shape
    // (which reserves a transparent side gutter) must not clip them.
    val shape = remember(outgoing, position, bubbleDensity, isSticker, emojiOnly) {
        if (isSticker || emojiOnly) {
            RectangleShape
        } else {
            bubbleShape(
                outgoing = outgoing,
                position = position,
                radiusPx = with(bubbleDensity) { BubbleDimens.cornerRadius.toPx() },
                tailWidthPx = with(bubbleDensity) { BubbleDimens.tailWidth.toPx() }
            )
        }
    }

    // Swipe-to-reply, WhatsApp style: any bubble slides right towards a reply
    // arrow pinned to the leading edge. Crossing the threshold arms the arrow
    // (green tint plus one haptic tick) and releasing inserts the quote.
    // The threshold stays modest because outgoing bubbles sit against the right
    // screen edge: a short right-aligned "Hey" has only ~40-60dp of travel
    // before the finger reaches the edge, so a 64dp bar made own messages feel
    // un-swipeable.
    val dragThreshold = 64.dp
    val maxSwipe = 120.dp
    val density = LocalDensity.current
    val thresholdPx = with(density) { dragThreshold.toPx() }
    val maxSwipePx = with(density) { maxSwipe.toPx() }
    val waHaptics = rememberWaHaptics()
    val latestMessage by rememberUpdatedState(message)
    val latestSwipeReply by rememberUpdatedState(onSwipeReply)
    var swipeOffset by remember { mutableStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var ignoreSwipeDrag by remember { mutableStateOf(false) }
    var rowWidthPx by remember { mutableStateOf(0f) }
    val backEdgePx = with(density) { 28.dp.toPx() }
    val animatedOffset by animateFloatAsState(
        targetValue = if (dragging) swipeOffset else 0f,
        animationSpec = if (dragging) {
            tween(durationMillis = 0)
        } else {
            spring(dampingRatio = 0.62f, stiffness = 520f)
        },
        label = "swipeOffset"
    )
    val reveal = (animatedOffset / maxSwipePx.coerceAtLeast(1f)).coerceIn(0f, 1f)
    val armed = animatedOffset >= thresholdPx

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { rowWidthPx = it.width.toFloat() }
            // WhatsApp lets you drag from anywhere across the message row -
            // the bubble itself or the empty horizontal run beside it - to
            // reply to that message. Gestures that begin in the system back
            // edge zones are ignored so Android's swipe-back gesture wins
            // instead of accidentally arming a reply.
            .pointerInput(message.id) {
                detectHorizontalDragGestures(
                    onDragStart = { start ->
                        val nearLeftEdge = start.x <= backEdgePx
                        val nearRightEdge = rowWidthPx > 0f &&
                            start.x >= rowWidthPx - backEdgePx
                        // Outgoing rows keep swipe-to-reply from the right
                        // edge (the earlier full-row reply fix); incoming rows
                        // never steal either back edge.
                        ignoreSwipeDrag = nearLeftEdge || (!outgoing && nearRightEdge)
                        dragging = !ignoreSwipeDrag
                        swipeOffset = 0f
                    },
                    onDragEnd = {
                        if (!ignoreSwipeDrag) {
                            val passed = swipeOffset >= thresholdPx
                            dragging = false
                            swipeOffset = 0f
                            if (passed && !latestMessage.deletedForEveryone) {
                                latestSwipeReply(latestMessage)
                            }
                        }
                        ignoreSwipeDrag = false
                        dragging = false
                        swipeOffset = 0f
                    },
                    onDragCancel = {
                        ignoreSwipeDrag = false
                        dragging = false
                        swipeOffset = 0f
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        if (!ignoreSwipeDrag) {
                            change.consume()
                            val next = (swipeOffset + dragAmount).coerceIn(0f, maxSwipePx)
                            // One tick the moment the swipe becomes a reply,
                            // exactly like WhatsApp's haptic cue.
                            if (swipeOffset < thresholdPx && next >= thresholdPx) {
                                waHaptics.swipeReply()
                            }
                            swipeOffset = next
                        }
                    }
                )
            }
    ) {
        // Reply arrow revealed behind the bubble as it slides.
        if (reveal > 0.01f) {
            val dark = LocalNanuPalette.current.isDark
            val circleColor = if (dark) Color(0xFF1D2429) else Color.White
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(horizontal = BubbleDimens.edgeMargin)
                    .size((28 + 12 * reveal).dp)
                    .clip(CircleShape)
                    .background(circleColor)
                    .border(
                        0.5.dp,
                        if (dark) {
                            Color.White.copy(alpha = 0.08f)
                        } else {
                            Color.Black.copy(alpha = 0.08f)
                        },
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                SwipeReplyGlyph(
                    tint = if (armed) {
                        if (dark) Color(0xFF21C063) else WaAccent
                    } else {
                        if (dark) Color.White else WaAccent
                    },
                    modifier = Modifier.size((15 + 5 * reveal).dp)
                )
            }
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            // WhatsApp gently lifts the selected bubble; the small scale plus
            // the soft shadow reads as "picked up" without moving layout.
            val selectionScale by animateFloatAsState(
                targetValue = if (isSelected) 1.018f else 1f,
                animationSpec = spring(dampingRatio = 0.62f, stiffness = 700f),
                label = "selectionScale"
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // A hard lane on the opposite side keeps long bubbles from
                    // running into the other column, so incoming and outgoing
                    // messages always read as two separate rails.
                    .padding(
                        start = if (outgoing) BubbleDimens.sideLane else 0.dp,
                        end = if (outgoing) 0.dp else BubbleDimens.sideLane
                    )
                    .graphicsLayer {
                        translationX = animatedOffset
                        scaleX = selectionScale
                        scaleY = selectionScale
                        transformOrigin = TransformOrigin(
                            if (outgoing) 1f else 0f,
                            0.5f
                        )
                    },
                horizontalArrangement = if (outgoing) Arrangement.End else Arrangement.Start
            ) {
                Column(
                modifier = Modifier
                    .widthIn(max = BubbleDimens.maxTextWidth)
                    // Keep edge-gesture navigation from stealing the rightward
                    // swipe that starts on an outgoing bubble near the right edge.
                    // Incoming bubbles never opt out so back-swipes from the
                    // left edge remain a system navigation gesture.
                    .then(if (outgoing) Modifier.systemGestureExclusion() else Modifier)
                    .clip(shape)
                    .background(
                        when {
                            isSticker || emojiOnly || isVideoNote -> Color.Transparent
                            outgoing -> SignalOutgoingBubble
                            else -> SignalIncomingBubble
                        }
                    )
                    .then(
                        if (isSelected) {
                            Modifier.border(2.dp, Mint, shape)
                        } else {
                            Modifier
                        }
                    )
                    .combinedClickable(
                        onClick = {
                            // WhatsApp opens the sticker options with a single tap;
                            // in selection mode the tap toggles the selection instead.
                            if (isSticker && !selectionActive) {
                                onStickerOptions(message)
                            } else {
                                onClick()
                            }
                        },
                        onLongClick = { onLongPress(message) }
                    )
                    .padding(
                        // The bubble shape reserves a 7dp transparent gutter on
                        // the sender's side for the tail, so content padding has
                        // to add that gutter to reach the measured WhatsApp insets.
                        start = when {
                            isSticker -> 3.dp
                            emojiOnly -> 0.dp
                            outgoing -> if (mediaInset) 3.dp else BubbleDimens.horizontalPaddingStart
                            else -> BubbleDimens.tailWidth +
                                if (mediaInset) 3.dp else BubbleDimens.horizontalPaddingStart
                        },
                        end = when {
                            isSticker -> 3.dp
                            emojiOnly -> 0.dp
                            outgoing -> BubbleDimens.tailWidth +
                                if (mediaInset) 3.dp else BubbleDimens.horizontalPaddingEnd
                            else -> if (mediaInset) 3.dp else BubbleDimens.horizontalPaddingEnd
                        },
                        top = when {
                            isSticker || mediaInset -> 3.dp
                            emojiOnly -> 4.dp
                            else -> BubbleDimens.topPadding
                        },
                        bottom = when {
                            isSticker || mediaInset -> 3.dp
                            emojiOnly -> 2.dp
                            else -> BubbleDimens.bottomPadding
                        }
                    )
                    // Keyed on the row id, not the whole entity: read receipts
                    // update the entity mid-gesture and used to restart this
                    // coroutine, cancelling the swipe in the user's hand.
                    // Gesture lives on the full-width row above, so the empty
                    // area beside the bubble replies to the same message too.
            ) {
            if (!deleted && quotedAuthor != null) {
                QuoteBlock(
                    author = quotedAuthor,
                    text = quotedText,
                    outgoing = outgoing,
                    onClick = onQuoteClick
                )
                Spacer(Modifier.height(5.dp))
            }

            when {
                deleted -> {
                    Text(
                        text = DELETED_TEXT,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (outgoing) SignalOutgoingText.copy(alpha = 0.8f) else MistMuted,
                        fontStyle = FontStyle.Italic
                    )
                    Spacer(Modifier.height(4.dp))
                    MessageFooter(message, modifier = Modifier.align(Alignment.End))
                }

                isSticker && meta != null -> {
                    StickerContent(
                        message = message,
                        loadAttachment = loadAttachment
                    )
                    MessageFooter(
                        message = message,
                        modifier = Modifier
                            .align(Alignment.End)
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }

                isVoice && meta != null -> {
                    VoiceContent(
                        message = message,
                        durationMs = meta.durationMs,
                        sizeBytes = meta.size,
                        loadAttachment = loadAttachment,
                        autoDownload = autoDownloadMedia,
                        outgoing = outgoing,
                        selectionActive = selectionActive,
                        onSelect = onClick,
                        onLongPress = { onLongPress(message) }
                    )
                    Spacer(Modifier.height(4.dp))
                    MessageFooter(message, modifier = Modifier.align(Alignment.End))
                }

                isDocument && meta != null -> {
                    DocumentContent(
                        message = message,
                        name = meta.name,
                        sizeBytes = meta.size,
                        mime = meta.mime,
                        loadAttachment = loadAttachment
                    )
                    Spacer(Modifier.height(4.dp))
                    MessageFooter(message, modifier = Modifier.align(Alignment.End))
                }

                isMedia && meta != null -> {
                    val mediaHasCaption = !meta.viewOnce && !isVideoNote && meta.caption.isNotBlank()
                    MediaContent(
                        message = message,
                        width = meta.width,
                        height = meta.height,
                        isGif = isGif,
                        isVideo = isVideo,
                        videoNote = isVideoNote,
                        durationMs = meta.durationMs,
                        hd = meta.hd,
                        viewOnce = meta.viewOnce,
                        thumb = meta.thumb,
                        sizeBytes = meta.size,
                        autoDownload = autoDownloadMedia,
                        loadAttachment = loadAttachment,
                        selectionActive = selectionActive,
                        onSelect = onClick,
                        onLongPress = { onLongPress(message) },
                        onOpen = { onOpenMedia(message) },
                        viewModel = viewModel,
                        showFooter = !mediaHasCaption
                    )
                    // A one-time photo's caption belongs to the photo, not the
                    // chat: it is drawn over the picture in the viewer and never
                    // left behind once the photo is gone.
                    if (mediaHasCaption) {
                        // Like WhatsApp, the caption wraps inside the photo's own
                        // width: it can make the bubble taller, never wider than
                        // the picture above it. The timestamp + ticks sit on
                        // their own row under the caption, right-aligned.
                        Column(
                            modifier = Modifier
                                .width(mediaBubbleWidth(meta.width, meta.height))
                                .padding(top = 6.dp, start = 2.dp, end = 2.dp)
                        ) {
                            Text(
                                text = meta.caption,
                                style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 27.sp),
                                color = if (outgoing) SignalOutgoingText else SignalIncomingText
                            )
                            Spacer(Modifier.height(3.dp))
                            MessageFooter(message = message, modifier = Modifier.align(Alignment.End))
                        }
                    }
                }

                special is SpecialMessage.Body.SharedLocation -> {
                    LocationContent(
                        location = special.location,
                        outgoing = outgoing,
                        onOpen = {
                            LocationSharing.openInMaps(
                                context,
                                special.location.latitude,
                                special.location.longitude
                            )
                        }
                    )
                    Spacer(Modifier.height(4.dp))
                    MessageFooter(message, modifier = Modifier.align(Alignment.End))
                }

                special is SpecialMessage.Body.SharedContact -> {
                    ContactContent(
                        contact = special.contact,
                        outgoing = outgoing,
                        onCall = { LocationSharing.callContact(context, special.contact.phone) }
                    )
                    Spacer(Modifier.height(4.dp))
                    MessageFooter(message, modifier = Modifier.align(Alignment.End))
                }

                else -> {
                    // Never render a raw attachment envelope: a photo whose
                    // upload failed has no attachment id (so it is not treated
                    // as media above) but its body is still envelope JSON.
                    if (emojiOnly) {
                        EmojiOnlyBody(text = plainBody)
                        // Emoji-only messages drop the bubble for a green
                        // timestamp pill under the glyphs, exactly like WhatsApp.
                        MessageFooter(
                            message = message,
                            modifier = Modifier
                                .align(Alignment.End)
                                .padding(top = 4.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(
                                    if (outgoing) SignalOutgoingBubble else SignalIncomingBubble
                                )
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    } else if (linkUrl == null) {
                        TextBubbleBody(
                            message = message,
                            text = plainBody,
                            style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 27.sp),
                            color = if (outgoing) SignalOutgoingText else SignalIncomingText
                        )
                    } else {
                        LinkBubbleBody(
                            message = message,
                            url = linkUrl,
                            text = plainBody,
                            textColor = if (outgoing) SignalOutgoingText else SignalIncomingText,
                            metaColor = if (outgoing) SignalOutgoingMeta else MistMuted
                        )
                    }
                }
            }
            }
            }

            // Reaction chips, WhatsApp style: a small white pill that overlaps
            // the bubble's bottom edge, tinted with a hairline border so it
            // reads on any wallpaper. Each emoji is a toggle.
            val reactionChips = message.reactions.orEmpty().map { it.emoji }.distinct()
            if (!deleted && reactionChips.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .offset(y = (-9).dp)
                        .zIndex(1f),
                    horizontalArrangement = if (outgoing) Arrangement.End else Arrangement.Start
                ) {
                    Row(
                        modifier = Modifier
                            .shadow(
                                elevation = 2.dp,
                                shape = RoundedCornerShape(13.dp),
                                ambientColor = Color.Black.copy(alpha = 0.18f),
                                spotColor = Color.Black.copy(alpha = 0.22f)
                            )
                            .clip(RoundedCornerShape(13.dp))
                            .background(SignalIncomingBubble)
                            .border(0.5.dp, Color.Black.copy(alpha = 0.08f), RoundedCornerShape(13.dp))
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                        horizontalArrangement = Arrangement.spacedBy(1.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        reactionChips.take(8).forEach { emoji ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { onToggleReaction(message, emoji) }
                                    .padding(horizontal = 3.dp, vertical = 2.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                LiveEmoji(
                                    emoji = emoji,
                                    fontSize = 14.sp,
                                    tapToToggle = false,
                                    showGlow = false
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * An emoji-only message: no bubble, jumbo glyphs, and the single-emoji
 * animation WhatsApp plays when the message is opened.
 */
@Composable
private fun EmojiOnlyBody(text: String) {
    val count = EmojiText.countGraphemes(text)
    val size = when {
        count <= 1 -> 56.sp
        count == 2 -> 42.sp
        else -> 34.sp
    }
    val live = EmojiText.singleLiveEmoji(text)
    Box(contentAlignment = Alignment.Center) {
        if (live != null) {
            LiveEmoji(emoji = live, fontSize = size)
        } else {
            Text(text = text, fontSize = size, lineHeight = size * 1.08f)
        }
    }
}

/**
 * A shared location, drawn as WhatsApp's map card. No maps SDK is bundled, so
 * the "map" is a neutral green grid with a pin; tapping opens the system maps
 * app, which is the behaviour that matters.
 */
@Composable
private fun LocationContent(
    location: SpecialMessage.Location,
    outgoing: Boolean,
    onOpen: () -> Unit
) {
    val titleColor = if (outgoing) SignalOutgoingText else SignalIncomingText
    val subColor = if (outgoing) SignalOutgoingMeta else MistMuted
    Column(modifier = Modifier.width(228.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(118.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (outgoing) Color(0xFFDCEAD9) else Color(0xFFE6F0E2))
                .clickable(onClick = onOpen)
                .drawBehind {
                    val step = size.width / 5f
                    val line = Color(0xFF93B98C).copy(alpha = 0.45f)
                    var x = 0f
                    while (x <= size.width) {
                        drawLine(line, Offset(x, 0f), Offset(x, size.height), 1.5f)
                        x += step
                    }
                    var y = 0f
                    while (y <= size.height) {
                        drawLine(line, Offset(0f, y), Offset(size.width, y), 1.5f)
                        y += step
                    }
                    // Two diagonal "roads" so the tile reads as a map.
                    drawLine(
                        Color(0xFFF6F9F2),
                        Offset(0f, size.height * 0.78f),
                        Offset(size.width, size.height * 0.24f),
                        12f
                    )
                    drawLine(
                        Color(0xFFF6F9F2),
                        Offset(size.width * 0.2f, 0f),
                        Offset(size.width * 0.62f, size.height),
                        9f
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.LocationOn,
                contentDescription = null,
                tint = Color(0xFFD64B3F),
                modifier = Modifier.size(34.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Location",
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            color = titleColor
        )
        Text(
            text = String.format("%.5f, %.5f", location.latitude, location.longitude),
            style = MaterialTheme.typography.bodySmall,
            color = subColor
        )
    }
}

/** A shared contact card: avatar, name, number, and a tap-to-call row. */
@Composable
private fun ContactContent(
    contact: SpecialMessage.Contact,
    outgoing: Boolean,
    onCall: () -> Unit
) {
    val titleColor = if (outgoing) SignalOutgoingText else SignalIncomingText
    val subColor = if (outgoing) SignalOutgoingMeta else MistMuted
    val initials = contact.name.trim().take(1).uppercase().ifBlank { "?" }
    Column(modifier = Modifier.width(228.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Mint),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = initials,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MintInk
                )
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = contact.name.ifBlank { "Contact" },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = titleColor
                )
                if (contact.phone.isNotBlank()) {
                    Text(
                        text = contact.phone,
                        style = MaterialTheme.typography.bodySmall,
                        color = subColor
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        HorizontalDivider(color = subColor.copy(alpha = 0.25f))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onCall)
                .padding(vertical = 7.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Call",
                style = MaterialTheme.typography.bodyMedium,
                color = if (outgoing) SignalOutgoingMeta else Mint
            )
        }
    }
}

/**
 * Renders message text with clickable URLs.
 *
 * Links are tagged with a string annotation ("url") on the exact character
 * range, so a tap anywhere inside the link opens it while the rest of the
 * bubble stays plain. Tapping uses ACTION_VIEW, which lets Android route
 * social-media links to their installed app and everything else to the
 * browser (with the browser as the natural fallback).
 *
 * The tap detector below deliberately consumes nothing: `ClickableText` (and
 * `detectTapGestures`) mark the down event as consumed, which starved the
 * bubble's own `combinedClickable` and made long-press — react and select —
 * dead on every text message. It also gives up once the long-press threshold
 * passes so holding a bubble never fires the link on release.
 */
@Composable
private fun TextBubbleBody(
    message: ChatMessageEntity,
    text: String,
    style: androidx.compose.ui.text.TextStyle,
    color: androidx.compose.ui.graphics.Color
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val inlineGapPx = with(density) { 4.dp.roundToPx() }
    val footerGapPx = with(density) { 2.dp.roundToPx() }
    // WhatsApp drops the inline clock/ticks slightly below the message text
    // baseline instead of sitting exactly on it (measured on the live app).
    val inlineLowerPx = with(density) { 3.dp.roundToPx() }
    Layout(
        // A quoted reply bubble is as wide as its quote panel, so let the
        // body fill that width; this keeps the footer pinned to the bubble's
        // far right edge. Plain text bubbles stay wrap-content.
        modifier = if (message.replyToServerId != null) Modifier.fillMaxWidth() else Modifier,
        content = {
            ClickableTextWithLinks(
                text = text,
                style = style,
                color = color
            )
            MessageFooter(message = message)
        }
    ) { measurables, constraints ->
        val body = measurables[0].measure(Constraints(maxWidth = constraints.maxWidth))
        val footer = measurables[1].measure(Constraints())
        // WhatsApp keeps the clock + ticks inline at the end of a single-line
        // message when they fit, and drops them onto their own right-aligned
        // line for wrapped text (measured from the shipping app). Quoted
        // replies follow the same rule, pinned to the bubble's far right edge.
        val probe = measurer.measure(
            text = text,
            style = style,
            constraints = Constraints(maxWidth = constraints.maxWidth),
            softWrap = true
        )
        val inline = probe.lineCount <= 1 &&
            body.width + inlineGapPx + footer.width <= constraints.maxWidth
        if (inline) {
            val width = (body.width + inlineGapPx + footer.width)
                .coerceIn(constraints.minWidth, constraints.maxWidth)
            val bodyBaseline = body[LastBaseline]
            val footerBaseline = footer[LastBaseline]
            val footerY = if (bodyBaseline != AlignmentLine.Unspecified &&
                footerBaseline != AlignmentLine.Unspecified
            ) {
                bodyBaseline - footerBaseline + inlineLowerPx
            } else {
                body.height - footer.height + inlineLowerPx
            }
            val height = maxOf(body.height, footerY + footer.height)
                .coerceIn(constraints.minHeight, constraints.maxHeight)
            layout(width, height) {
                body.placeRelative(0, 0)
                // Pin the clock + ticks to the bubble's far right edge, just
                // like WhatsApp, even if the bubble was widened by a quote or
                // another full-width row.
                footer.placeRelative(width - footer.width, footerY)
            }
        } else {
            val contentWidth = maxOf(body.width, footer.width)
            val width = contentWidth.coerceIn(constraints.minWidth, constraints.maxWidth)
            val height = (body.height + footerGapPx + footer.height)
                .coerceIn(constraints.minHeight, constraints.maxHeight)
            layout(width, height) {
                body.placeRelative(0, 0)
                footer.placeRelative(width - footer.width, body.height + footerGapPx)
            }
        }
    }
}

@Composable
private fun ClickableTextWithLinks(
    text: String,
    style: androidx.compose.ui.text.TextStyle,
    color: androidx.compose.ui.graphics.Color,
    onTextLayout: (TextLayoutResult) -> Unit = {}
) {
    val context = LocalContext.current
    val linkColor = Mint
    val annotated = remember(text, linkColor) {
        buildAnnotatedString {
            val urlRegex = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
            var lastEnd = 0
            urlRegex.findAll(text).forEach { match ->
                if (match.range.first > lastEnd) {
                    append(text.substring(lastEnd, match.range.first))
                }
                pushStringAnnotation(tag = "url", annotation = match.value)
                withStyle(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)) {
                    append(match.value)
                }
                pop()
                lastEnd = match.range.last + 1
            }
            if (lastEnd < text.length) append(text.substring(lastEnd))
        }
    }
    var layout by remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
    val openLink: (String) -> Unit = remember(context) {
        { raw ->
            // Android's VIEW resolver is case-sensitive on the scheme, so
            // normalise an auto-capitalised "Https://" before launching.
            val url = LinkMetadata.normalizeUrl(raw)
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }
        }
    }

    Text(
        text = annotated,
        style = style.merge(androidx.compose.ui.text.TextStyle(color = color)),
        onTextLayout = {
            layout = it
            onTextLayout(it)
        },
        modifier = Modifier.pointerInput(annotated) {
            val longPress = viewConfiguration.longPressTimeoutMillis
            val slop = viewConfiguration.touchSlop
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                // Wait for the finger to lift, but only within the long-press
                // window: past that the gesture belongs to the bubble menu.
                // Consumption is ignored on purpose: the bubble's clickable is
                // the parent node and consumes the up event after us.
                val release = withTimeoutOrNull(longPress) {
                    var up: androidx.compose.ui.input.pointer.PointerInputChange? = null
                    while (up == null) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                            ?: return@withTimeoutOrNull null
                        // A moving finger is a swipe-to-reply, not a link tap.
                        if ((change.position - down.position).getDistance() > slop) {
                            return@withTimeoutOrNull null
                        }
                        if (change.changedToUpIgnoreConsumed()) up = change
                    }
                    up
                } ?: return@awaitEachGesture
                val result = layout ?: return@awaitEachGesture
                val offset = result.getOffsetForPosition(release.position)
                annotated.getStringAnnotations("url", offset, offset)
                    .firstOrNull()
                    ?.let { openLink(it.item) }
            }
        }
    )
}

/**
 * WhatsApp-style conversation overflow menu: a compact, rounded, dark/light
 * surface with icon-free labels and hairline dividers.
 */
@Composable
private fun WhatsAppChatMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    muted: Boolean,
    onViewContact: () -> Unit,
    onMedia: () -> Unit,
    onSearch: () -> Unit,
    onToggleMute: () -> Unit,
    onDisappearing: () -> Unit,
    onWallpaper: () -> Unit,
    onMore: () -> Unit
) {
    val palette = LocalNanuPalette.current
    val menuColor = if (palette.isDark) Color(0xFF12181C) else Color.White
    val dividerColor = if (palette.isDark) Color(0xFF283138) else Color(0xFFE9EDEF)
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = Modifier.width(208.dp),
        shape = RoundedCornerShape(12.dp),
        containerColor = menuColor,
        tonalElevation = 0.dp,
        shadowElevation = if (palette.isDark) 0.dp else 8.dp
    ) {
        WhatsAppMenuRow(
            text = "View contact",
            textColor = palette.textPrimary,
            onClick = onViewContact
        )
        WhatsAppMenuRow(
            text = "Search",
            textColor = palette.textPrimary,
            onClick = onSearch
        )
        WhatsAppMenuRow(
            text = "Media, links and docs",
            textColor = palette.textPrimary,
            onClick = onMedia
        )
        WhatsAppMenuRow(
            text = if (muted) "Unmute notifications" else "Mute notifications",
            textColor = palette.textPrimary,
            onClick = onToggleMute
        )
        WhatsAppMenuRow(
            text = "Disappearing messages",
            textColor = palette.textPrimary,
            onClick = onDisappearing
        )
        WhatsAppMenuRow(
            text = "Chat theme",
            textColor = palette.textPrimary,
            onClick = onWallpaper
        )
        HorizontalDivider(
            thickness = 0.5.dp,
            color = dividerColor
        )
        WhatsAppMenuRow(
            text = "More",
            textColor = palette.textPrimary,
            onClick = onMore,
            trailingArrow = true,
            arrowTint = palette.textSecondary
        )
    }
}

@Composable
private fun WhatsAppMenuRow(
    text: String,
    textColor: Color,
    onClick: () -> Unit,
    trailingArrow: Boolean = false,
    arrowTint: Color = Color.Unspecified
) {
    DropdownMenuItem(
        text = {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Normal
                ),
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        trailingIcon = if (trailingArrow) {
            {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = arrowTint,
                    modifier = Modifier.size(18.dp)
                )
            }
        } else {
            null
        },
        onClick = onClick,
        modifier = Modifier.height(48.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 12.dp)
    )
}

/**
 * Text message containing a URL. Fetches the OpenGraph card once per URL and
 * mimics WhatsApp: a URL-only message swaps the raw URL for the rich preview
 * card once it loads, while mixed text keeps its caption above the card. Any
 * lookup failure leaves the plain tappable text untouched.
 */
@Composable
private fun ColumnScope.LinkBubbleBody(
    message: ChatMessageEntity,
    url: String,
    text: String,
    textColor: Color,
    metaColor: Color
) {
    var preview by remember(url) { mutableStateOf<LinkMetadata.Preview?>(null) }
    var loaded by remember(url) { mutableStateOf(false) }
    LaunchedEffect(url) {
        loaded = false
        preview = LinkMetadata.fetch(url)
        loaded = true
    }
    val onlyUrl = remember(text, url) {
        text.trim().trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '}', '"', '\'')
            .equals(url, ignoreCase = true)
    }
    if (!onlyUrl || !loaded || preview == null) {
        ClickableTextWithLinks(
            text = text,
            style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 27.sp),
            color = textColor
        )
    }
    preview?.let { card ->
        LinkPreviewCard(
            preview = card,
            url = url,
            textColor = textColor,
            metaColor = metaColor
        )
    }
    Spacer(Modifier.height(4.dp))
    MessageFooter(message, modifier = Modifier.align(Alignment.End))
}

/**
 * WhatsApp-style link preview card: rounded full-width thumbnail followed by
 * the title, description and a link glyph + domain row.
 */
@Composable
private fun LinkPreviewCard(
    preview: LinkMetadata.Preview,
    url: String,
    textColor: Color,
    metaColor: Color
) {
    val context = LocalContext.current
    val open: () -> Unit = {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(LinkMetadata.normalizeUrl(url)))
            )
        }
    }
    Column(
        modifier = Modifier
            .padding(top = 6.dp)
            .width(190.dp)
            .clickable(onClick = open)
    ) {
        preview.imageUrl?.takeIf { it.isNotBlank() }?.let { imageUrl ->
            coil.compose.AsyncImage(
                model = imageUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(8.dp))
            )
            Spacer(Modifier.height(8.dp))
        }
        preview.title?.takeIf { it.isNotBlank() }?.let { title ->
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 19.sp),
                fontWeight = FontWeight.SemiBold,
                color = textColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
        }
        preview.description?.takeIf { it.isNotBlank() }?.let { description ->
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 17.sp),
                color = metaColor,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(6.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Filled.Link,
                contentDescription = null,
                tint = metaColor,
                modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = preview.domain,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                color = metaColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** WhatsApp's curved double-arrow swipe-to-reply glyph. */
@Composable
private fun SwipeReplyGlyph(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(
            width = w * 0.11f,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
        // Draw two forward chevrons with a slight curve, like WhatsApp's icon.
        val left = Path().apply {
            moveTo(w * 0.16f, h * 0.24f)
            lineTo(w * 0.40f, h * 0.50f)
            lineTo(w * 0.16f, h * 0.76f)
        }
        val right = Path().apply {
            moveTo(w * 0.48f, h * 0.24f)
            lineTo(w * 0.72f, h * 0.50f)
            lineTo(w * 0.48f, h * 0.76f)
        }
        drawPath(left, color = tint, style = stroke)
        drawPath(right, color = tint, style = stroke)
    }
}

/** Clock + delivery state shown at the end of a bubble. */
@Composable
private fun MessageFooter(
    message: ChatMessageEntity,
    modifier: Modifier = Modifier,
    onScrim: Boolean = false
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically
    ) {
        val metaTint = when {
            onScrim -> Color.White.copy(alpha = 0.85f)
            message.outgoing -> SignalOutgoingMeta
            else -> SignalIncomingMeta
        }
        // WhatsApp marks starred and pinned messages with a tiny glyph beside
        // the timestamp instead of a separate row.
        if (message.starred) {
            Icon(
                imageVector = Icons.Filled.Star,
                contentDescription = "Starred",
                tint = metaTint,
                modifier = Modifier.size(11.dp)
            )
            Spacer(Modifier.width(4.dp))
        }
        if (message.pinned && !message.deletedForEveryone) {
            Icon(
                imageVector = Icons.Filled.PushPin,
                contentDescription = "Pinned",
                tint = metaTint,
                modifier = Modifier.size(11.dp)
            )
            Spacer(Modifier.width(4.dp))
        }
        if (message.editedAt > 0 && !message.deletedForEveryone) {
            Text(
                text = "Edited",
                style = MaterialTheme.typography.labelSmall,
                color = when {
                    onScrim -> Color.White.copy(alpha = 0.8f)
                    message.outgoing -> SignalOutgoingMeta.copy(alpha = 0.85f)
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
            Spacer(Modifier.width(5.dp))
        }
        Text(
            text = formatClock(message.timestamp),
            style = MaterialTheme.typography.labelSmall,
            color = when {
                onScrim -> Color.White
                message.outgoing -> SignalOutgoingMeta
                else -> SignalIncomingMeta
            }
        )
        if (message.outgoing) {
            val tickKind = waTickKind(message.status, message.readAt, message.deliveredAt)
            if (tickKind != null) {
                Spacer(Modifier.width(4.dp))
                val tickTint = when {
                    onScrim -> Color.White
                    message.status == "failed" -> Coral
                    message.status == "pending" -> SignalOutgoingMeta.copy(alpha = 0.7f)
                    // WhatsApp turns the double tick blue once the peer reads it.
                    message.readAt != null -> TickRead
                    else -> SignalOutgoingMeta
                }
                WaStatusTicks(
                    kind = tickKind,
                    tint = tickTint,
                    modifier = Modifier.align(Alignment.CenterVertically)
                )
            }
        }
    }
}

/**
 * An encrypted voice note: downloaded and decrypted on first play, then played
 * from the local cache with a simple waveform scrubber.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VoiceContent(
    message: ChatMessageEntity,
    durationMs: Long,
    sizeBytes: Long = 0L,
    loadAttachment: suspend (ChatMessageEntity) -> String?,
    autoDownload: Boolean = false,
    outgoing: Boolean,
    selectionActive: Boolean,
    onSelect: () -> Unit,
    onLongPress: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var path by remember(message.id) {
        mutableStateOf(
            com.nanu.chat.signalpoc.data.AttachmentFiles.pathIfExists(message.attachmentPath)
        )
    }
    var downloading by remember(message.id) { mutableStateOf(false) }

    // Auto-download only when the network policy allows it; otherwise the note
    // waits for a tap, like WhatsApp with auto-download turned off.
    LaunchedEffect(message.id, message.attachmentPath, autoDownload) {
        val cached = com.nanu.chat.signalpoc.data.AttachmentFiles.pathIfExists(message.attachmentPath)
        if (cached != null) {
            path = cached
        } else if (path == null && autoDownload) {
            path = loadAttachment(message)
        }
    }

    var player by remember { mutableStateOf<android.media.MediaPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    var positionMs by remember { mutableStateOf(0L) }
    var totalMs by remember(message.id) { mutableStateOf(durationMs) }

    fun releasePlayer() {
        player?.let { mp ->
            runCatching { mp.stop() }
            runCatching { mp.release() }
        }
        player = null
        playing = false
        positionMs = 0L
    }

    DisposableEffect(Unit) {
        onDispose { releasePlayer() }
    }

    // Poll the player while it is running. Compose observes positionMs, so the
    // waveform fills in smoothly without a manual animation.
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        while (true) {
            delay(120)
            val mp = player ?: break
            positionMs = runCatching { mp.currentPosition.toLong() }.getOrDefault(0L)
        }
    }

    fun startPlayback(local: String) {
        runCatching {
            val mp = android.media.MediaPlayer()
            mp.setDataSource(local)
            mp.prepare()
            if (mp.duration > 0) totalMs = mp.duration.toLong()
            mp.setOnCompletionListener {
                playing = false
                positionMs = 0L
                runCatching { it.release() }
                player = null
            }
            mp.start()
            player = mp
            playing = true
        }.onFailure {
            releasePlayer()
        }
    }

    val togglePlayback: () -> Unit = {
        if (selectionActive) {
            onSelect()
        } else if (playing) {
            releasePlayer()
        } else {
            val local = path
            if (local == null) {
                if (!downloading) {
                    scope.launch {
                        downloading = true
                        val downloaded = loadAttachment(message)
                        downloading = false
                        path = downloaded
                        if (downloaded == null) {
                            android.widget.Toast
                                .makeText(
                                    context,
                                    "Could not download the voice message",
                                    android.widget.Toast.LENGTH_SHORT
                                )
                                .show()
                        } else {
                            startPlayback(downloaded)
                        }
                    }
                }
            } else {
                startPlayback(local)
            }
        }
    }

    // Deterministic pseudo-waveform so each note keeps the same silhouette.
    val bars = remember(message.id) {
        val random = java.util.Random(message.id * 31L + 7L)
        List(28) { 7 + random.nextInt(17) }
    }
    val effectiveTotal = if (totalMs > 0L) totalMs else durationMs.coerceAtLeast(1L)
    val progress = (positionMs.toFloat() / effectiveTotal.toFloat()).coerceIn(0f, 1f)

    Column {
    Row(
        modifier = Modifier
            .widthIn(max = 240.dp)
            .combinedClickable(
                onClick = { if (selectionActive) onSelect() else togglePlayback() },
                onLongClick = onLongPress
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FilledIconButton(
            onClick = togglePlayback,
            modifier = Modifier.size(40.dp),
            shape = CircleShape,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = if (outgoing) MintInk.copy(alpha = 0.12f) else Mint.copy(alpha = 0.16f),
                contentColor = if (outgoing) SignalOutgoingText else Mint
            )
        ) {
            Icon(
                imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (playing) "Pause voice message" else "Play voice message",
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(10.dp))
        Row(
            modifier = Modifier
                .weight(1f)
                .height(32.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            bars.forEachIndexed { index, height ->
                val played = (index + 1).toFloat() / bars.size <= progress
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(height.dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(
                            if (played) {
                                if (outgoing) SignalOutgoingText else Mint
                            } else {
                                (if (outgoing) SignalOutgoingText else SignalIncomingText)
                                    .copy(alpha = 0.28f)
                            }
                        )
                )
                if (index != bars.lastIndex) Spacer(Modifier.width(2.5.dp))
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = formatElapsed(if (playing) positionMs else effectiveTotal),
            style = MaterialTheme.typography.labelSmall,
            color = if (outgoing) SignalOutgoingText.copy(alpha = 0.7f) else MistMuted
        )
    }
    if (path == null) {
        Spacer(Modifier.height(3.dp))
        Text(
            text = if (downloading) {
                "Downloading…"
            } else {
                val size = if (sizeBytes > 0) " • ${formatMediaSize(sizeBytes)}" else ""
                "Tap to download$size"
            },
            style = MaterialTheme.typography.labelSmall,
            color = if (outgoing) SignalOutgoingText.copy(alpha = 0.7f) else MistMuted
        )
    }
    }
}

/**
 * Floating "go to latest message" control, matching WhatsApp's down arrow.
 * The badge counts incoming messages that arrived while reading history.
 */
@Composable
private fun ScrollToLatestButton(
    unread: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.size(42.dp)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .shadow(3.dp, CircleShape)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surface)
                .clickable { onClick() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.KeyboardArrowDown,
                contentDescription = "Go to latest message",
                tint = MistMuted,
                modifier = Modifier.size(24.dp)
            )
        }
        if (unread > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 4.dp, y = (-4).dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(WaAccent),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (unread > 99) "99+" else unread.toString(),
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/**
 * An encrypted photo inside a bubble: decrypted from the local cache when it is
 * already there, otherwise downloaded on first view. Sized from the envelope's
 * aspect ratio so the bubble does not jump when the bitmap arrives.
 */
/**
 * Width the photo actually occupies inside the bubble, in dp.
 *
 * The image is capped at 262dp wide and 320dp tall; a portrait photo is as wide
 * as that height/ratio allows. The caption uses the same width so it wraps under
 * the picture instead of stretching the bubble wider than the photo.
 */
internal fun mediaBubbleWidth(width: Int, height: Int): Dp {
  if (width <= 0 || height <= 0) return 262.dp
  val aspect = (width.toFloat() / height.toFloat()).coerceIn(0.62f, 1.9f)
  return if (aspect < 1f) (320f * aspect).dp.coerceAtMost(262.dp) else 262.dp
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaContent(
    message: ChatMessageEntity,
    width: Int,
    height: Int,
    isGif: Boolean,
    isVideo: Boolean = false,
    videoNote: Boolean = false,
    durationMs: Long = 0L,
    hd: Boolean = false,
    viewOnce: Boolean = false,
    thumb: String? = null,
    sizeBytes: Long = 0L,
    autoDownload: Boolean = false,
    loadAttachment: suspend (ChatMessageEntity) -> String?,
    selectionActive: Boolean,
    onSelect: () -> Unit,
    onLongPress: () -> Unit,
    onOpen: () -> Unit,
    viewModel: com.nanu.chat.signalpoc.ui.vm.ChatViewModel,
    showFooter: Boolean = true
) {
    val scope = rememberCoroutineScope()
    var downloading by remember(message.id) { mutableStateOf(false) }
    // Only fetch the full attachment when the current network policy allows
    // it. Otherwise the bubble shows the blurred thumbnail (or a placeholder)
    // and waits for a tap, so a fresh install never spends data silently.
    //
    // The path is local state rather than derived state: a message row can
    // point at a file the cache has since dropped, so a download rewrites the
    // very same path string and Room emits nothing new. Holding the path here
    // lets the bubble repaint the photo immediately after that download.
    var path by remember(message.id) {
        mutableStateOf(com.nanu.chat.signalpoc.data.AttachmentFiles.pathIfExists(message.attachmentPath))
    }
    LaunchedEffect(message.id, message.attachmentPath, autoDownload) {
        val cached = com.nanu.chat.signalpoc.data.AttachmentFiles.pathIfExists(message.attachmentPath)
        if (cached != null) path = cached
        // View-once media is never auto-downloaded; it costs data and would put
        // the picture on disk before the single view.
        else if (path == null && autoDownload && !viewOnce) path = loadAttachment(message)
    }

    val context = androidx.compose.ui.platform.LocalContext.current
    val imageLoader = remember(context) { com.nanu.chat.signalpoc.ui.util.NanuImageLoader.get(context) }

    // The tiny preview that rides in the encrypted envelope. It is decoded once
    // and blurred, giving WhatsApp's "blurred until downloaded" look.
    val thumbBitmap by produceState<android.graphics.Bitmap?>(null, thumb) {
        value = withContext(Dispatchers.IO) {
            thumb?.let { encoded ->
                runCatching {
                    val bytes = android.util.Base64.decode(encoded, android.util.Base64.NO_WRAP)
                    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }.getOrNull()
            }
        }
    }

    /** True when the media is marked view-once (disappears after first open). */
    val isViewOnce = viewOnce

    // The view-once flag: show the "1" marker and after the user opens the viewer,
    // this message's media becomes unavailable on subsequent opens. This is a
    // client-side marker; the full persistence/removal logic requires server-side
    // coordination which is tracked separately.
    val shownViewOnce = remember(message.id) { mutableStateOf(message.viewOnceOpened) }

    // View-once media is never previewed: no thumbnail, no blurred frame, not
    // even an automatic download. WhatsApp shows a plain placeholder until the
    // user taps, so the picture cannot be seen without opening it once.
    val hiddenViewOnce = isViewOnce && !shownViewOnce.value

    // Whether the one-time photo has been opened. The sender learns this from the
    // read receipt the receiver sends when they actually open it.
    val openedViewOnce = isViewOnce && if (message.outgoing) {
        message.viewOnceOpened || message.readAt != null
    } else {
        shownViewOnce.value
    }

    val bitmap by produceState<android.graphics.Bitmap?>(null, path, isViewOnce, isVideo) {
        // A GIF is drawn by Coil so it animates; videos get a poster frame
        // extracted below, and decoding them as an image would only fail.
        if (isGif || isVideo) return@produceState
        // View-once media is never decoded for the bubble, and once opened the
        // media is gone for good.
        if (isViewOnce) return@produceState
        val local = path ?: return@produceState
        value = withContext(Dispatchers.IO) { android.graphics.BitmapFactory.decodeFile(local) }
    }

    // For a downloaded clip the first frame is the WhatsApp poster; while the
    // clip is still remote the tiny encrypted-envelope thumb is used instead.
    val videoFrame by produceState<android.graphics.Bitmap?>(null, path, isVideo, isViewOnce) {
        if (!isVideo || isViewOnce) return@produceState
        val local = path ?: return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching {
                val retriever = android.media.MediaMetadataRetriever()
                try {
                    retriever.setDataSource(local)
                    retriever.getFrameAtTime(0L)
                } finally {
                    runCatching { retriever.release() }
                }
            }.getOrNull()
        }
    }

    val aspect = if (width > 0 && height > 0) width.toFloat() / height else 1f
    val safeAspect = aspect.coerceIn(0.62f, 1.9f)
    val portrait = aspect < 1f

    // The full-screen viewer is owned by ChatScreen so the chrome (reply, star,
    // info, delete, save, share) can reuse the screen's existing actions.
    val image = bitmap

    val onTap: () -> Unit = {
        if (selectionActive) {
            onSelect()
        } else if (isViewOnce && message.outgoing) {
            // The sender can't reopen a view-once photo; only the recipient can
            // view it, and once they do the bubble shows "Opened".
            android.widget.Toast
                .makeText(
                    context,
                    "Only the receiver can open a view-once ${if (isVideo) "video" else "photo"}",
                    android.widget.Toast.LENGTH_SHORT
                )
                .show()
        } else if (isViewOnce && shownViewOnce.value) {
            // WhatsApp keeps the bubble but the media is gone for good.
            android.widget.Toast
                .makeText(
                    context,
                    "This ${if (isVideo) "video" else "photo"} was already opened",
                    android.widget.Toast.LENGTH_SHORT
                )
                .show()
        } else if (path == null) {
            // Tap-to-download only. The bubble repaints with the media, and the
            // user taps again to open it, matching WhatsApp. (A view-once photo
            // is the exception: its single tap both downloads and opens it.)
            if (!downloading) {
                scope.launch {
                    downloading = true
                    val local = loadAttachment(message)
                    downloading = false
                    if (local != null) {
                        path = local
                        // Even a view-once photo needs a second tap to open; the
                        // first tap only downloads it.
                    }
                }
            }
        } else {
            if (isViewOnce) {
                shownViewOnce.value = true
                viewModel.markViewOnceOpened(message)
            }
            onOpen()
        }
    }

    // WhatsApp renders a one-time photo as a compact row — a circled "1", the
    // word "Photo" and its size — never as a preview. This replaces the large
    // media frame entirely.
    if (isViewOnce) {
        // Row-like view-once summary with the timestamp on its own row below,
        // right-aligned inside the bubble.
        Column(
            modifier = Modifier
                .widthIn(min = 176.dp, max = 250.dp)
                .combinedClickable(onClick = onTap, onLongClick = onLongPress)
                .padding(horizontal = 10.dp, vertical = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .border(1.5.dp, MistMuted.copy(alpha = 0.8f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "1",
                        color = if (openedViewOnce) MistMuted else MaterialTheme.colorScheme.onBackground,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            openedViewOnce -> "Opened"
                            isVideo -> "Video"
                            else -> "Photo"
                        },
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            fontStyle = if (openedViewOnce) FontStyle.Italic else FontStyle.Normal
                        ),
                        color = if (message.outgoing) SignalOutgoingText else SignalIncomingText
                    )
                    if (!openedViewOnce) {
                        Spacer(Modifier.height(2.dp))
                        val subtitle = if (downloading) {
                            "Downloading…"
                        } else {
                            formatMediaSize(sizeBytes).ifBlank { "Tap to view" }
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                            color = if (message.outgoing) SignalOutgoingText.copy(alpha = 0.7f) else MistMuted
                        )
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
            MessageFooter(message = message, modifier = Modifier.align(Alignment.End))
        }
        return
    }

    val frameModifier = if (videoNote) {
        Modifier
            .size(200.dp)
            .clip(CircleShape)
    } else {
        Modifier
            .widthIn(max = 262.dp)
            .heightIn(max = 320.dp)
            .aspectRatio(safeAspect, matchHeightConstraintsFirst = portrait)
            .clip(RoundedCornerShape(BubbleDimens.cornerRadius))
    }
    val notDownloaded = path == null
    // The poster shown behind the download prompt / play badge: for a video
    // this is the extracted first frame once local, or the tiny envelope thumb
    // while still remote. Photos decode straight from the local file.
    val representative: android.graphics.Bitmap? = when {
        isVideo -> if (path != null) (videoFrame ?: thumbBitmap) else thumbBitmap
        else -> image
    }

    Box(
        modifier = frameModifier
            .background(
                if (isVideo) Color.Black else MaterialTheme.colorScheme.surfaceVariant
            )
            .combinedClickable(
                onClick = onTap,
                onLongClick = onLongPress
            ),
        contentAlignment = Alignment.Center
    ) {
        if (isGif && path != null) {
            coil.compose.AsyncImage(
                model = coil.request.ImageRequest.Builder(context)
                    .data(java.io.File(path!!))
                    .build(),
                imageLoader = imageLoader,
                contentDescription = "GIF",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else if (representative != null) {
            Image(
                bitmap = representative.asImageBitmap(),
                contentDescription = when {
                    videoNote -> "Video note"
                    isVideo -> "Video"
                    else -> "Photo"
                },
                contentScale = ContentScale.Crop,
                modifier = if (notDownloaded && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Modifier.fillMaxSize().blur(18.dp)
                } else {
                    Modifier.fillMaxSize()
                }
            )
            if (isVideo && notDownloaded) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.28f))
                )
            }
        } else if (isViewOnce) {
            // Never preview a one-time photo: a plain "Photo" placeholder, then
            // the "opened" note once the user has seen it.
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Filled.Info,
                    contentDescription = null,
                    tint = MistMuted,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = when {
                        shownViewOnce.value -> "Photo opened"
                        isVideo -> "Video"
                        else -> "Photo"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MistMuted
                )
            }
        }

        // Downloaded clips get the translucent play badge in the middle, like
        // WhatsApp's video bubble.
        if (isVideo && !notDownloaded) {
            Box(
                modifier = Modifier
                    .size(if (videoNote) 46.dp else 50.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = if (videoNote) "Play video note" else "Play video",
                    tint = Color.White,
                    modifier = Modifier.size(32.dp)
                )
            }
        }

        if (notDownloaded && !isGif && !isViewOnce) {
            // Not downloaded yet: blurred thumbnail (drawn above) behind a
            // download prompt. A tap only downloads; opening needs a second tap.
            val onPreview = representative != null
            val fg = if (onPreview) Color.White else MistMuted
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(12.dp)
            ) {
                if (autoDownload || downloading) {
                    androidx.compose.material3.CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = fg,
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Downloading…",
                        style = MaterialTheme.typography.labelSmall,
                        color = fg
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Download,
                        contentDescription = "Download",
                        tint = fg,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(
                        text = "Tap to download",
                        style = MaterialTheme.typography.labelMedium,
                        color = fg
                    )
                    if (sizeBytes > 0) {
                        Spacer(Modifier.height(1.dp))
                        Text(
                            text = formatMediaSize(sizeBytes),
                            style = MaterialTheme.typography.labelSmall,
                            color = fg.copy(alpha = 0.85f)
                        )
                    }
                }
            }
        }

        // WhatsApp marks photos that were sent in HD with a small "HD" chip in
        // the top-left corner of the bubble.
        if (hd && !isGif) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            ) {
                Text(
                    text = "HD",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }

        // WhatsApp stamps a video's duration in the bottom-left corner; round
        // notes keep it inside the circle near the top.
        if (isVideo && durationMs > 0L) {
            Box(
                modifier = Modifier
                    .align(if (videoNote) Alignment.TopCenter else Alignment.BottomStart)
                    .then(
                        if (videoNote) Modifier.padding(top = 24.dp)
                        else Modifier.padding(6.dp)
                    )
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = formatVideoDuration(durationMs),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White
                )
            }
        }

        // WhatsApp marks a one-time photo with a circular "1" in the corner.
        if (isViewOnce) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "1",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }

        // Signal draws the timestamp on a dark scrim in the corner; the round
        // video note centers it so the circle does not clip it. Media with a
        // caption draws the footer below the caption instead.
        if (showFooter) {
            Box(
                modifier = Modifier
                    .align(if (videoNote) Alignment.BottomCenter else Alignment.BottomEnd)
                    .then(
                        if (videoNote) Modifier.padding(bottom = 24.dp)
                        else Modifier.padding(6.dp)
                    )
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                MessageFooter(message = message, onScrim = true)
            }
        }
    }
}

/** "0:07", "1:42": the duration chip on a video bubble. */
private fun formatVideoDuration(durationMs: Long): String {
    val totalSeconds = (durationMs.coerceAtLeast(0L) / 1000L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return String.format(java.util.Locale.US, "%d:%02d", minutes, seconds)
}

/**
 * "820 B", "240 KB", "2.4 MB", "1.3 GB": the download size shown on
 * undownloaded media and attachments.
 */
private fun formatMediaSize(bytes: Long): String {
    if (bytes <= 0L) return ""
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(java.util.Locale.US, "%.0f KB", bytes / kb)
        bytes < 1024L * 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f MB", bytes / mb)
        else -> String.format(java.util.Locale.US, "%.2f GB", bytes / gb)
    }
}

/**
 * A sticker: no bubble, no scrim, just the animated WebP at a fixed size with
 * its timestamp underneath. Drawn through Coil so animated stickers move.
 */
@Composable
private fun StickerContent(
    message: ChatMessageEntity,
    loadAttachment: suspend (ChatMessageEntity) -> String?
) {
    val path by produceState(
        initialValue = message.attachmentPath,
        message.id,
        message.attachmentPath
    ) {
        value = message.attachmentPath ?: loadAttachment(message)
    }

    val context = androidx.compose.ui.platform.LocalContext.current
    val imageLoader = remember(context) { com.nanu.chat.signalpoc.ui.util.NanuImageLoader.get(context) }

    Box(
        modifier = Modifier.size(150.dp),
        contentAlignment = Alignment.Center
    ) {
        if (path != null) {
            coil.compose.AsyncImage(
                model = coil.request.ImageRequest.Builder(context)
                    .data(java.io.File(path!!))
                    .build(),
                imageLoader = imageLoader,
                contentDescription = "Sticker",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            androidx.compose.material3.CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                color = MistMuted,
                strokeWidth = 2.dp
            )
        }
    }
}

/**
 * A document: a file card with its name, size and type. Tapping downloads (if
 * needed) and opens it with the system viewer.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun DocumentContent(
    message: ChatMessageEntity,
    name: String,
    sizeBytes: Long,
    mime: String,
    loadAttachment: suspend (ChatMessageEntity) -> String?
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var path by remember(message.id) {
        mutableStateOf(
            com.nanu.chat.signalpoc.data.AttachmentFiles.pathIfExists(message.attachmentPath)
        )
    }
    var busy by remember(message.id) { mutableStateOf(false) }

    fun open(local: String) {
        runCatching {
            val uri = androidx.core.content.FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                java.io.File(local)
            )
            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime.ifBlank { "*/*" })
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
        }.onFailure {
            android.widget.Toast
                .makeText(context, "No app can open this file", android.widget.Toast.LENGTH_SHORT)
                .show()
        }
    }

    Row(
        modifier = Modifier
            .widthIn(min = 210.dp, max = 260.dp)
            .clip(RoundedCornerShape(BubbleDimens.cornerRadius))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .combinedClickable(
                onClick = {
                    val local = path
                    if (local != null) {
                        open(local)
                    } else if (!busy) {
                        scope.launch {
                            busy = true
                            val downloaded = loadAttachment(message)
                            busy = false
                            if (downloaded != null) {
                                path = downloaded
                                open(downloaded)
                            }
                        }
                    }
                },
                onLongClick = {}
            )
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF6C5CE7).copy(alpha = 0.20f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Description,
                contentDescription = "Document",
                tint = Color(0xFF9C8BFF),
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name.ifBlank { "Document" },
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 14.sp),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = formatMediaSize(sizeBytes),
                style = MaterialTheme.typography.labelSmall,
                color = MistMuted
            )
        }
        if (busy) {
            androidx.compose.material3.CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = MistMuted,
                strokeWidth = 2.dp
            )
        }
    }
}

/** One outlined icon pill in WhatsApp's 4 x 2 attachment sheet. */
@Composable
private fun WhatsAppAttachOption(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalNanuPalette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(22.dp))
                .border(
                    width = 1.dp,
                    color = palette.divider,
                    shape = RoundedCornerShape(22.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(26.dp)
            )
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = label,
            color = palette.textSecondary,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            maxLines = 1
        )
    }
}

/** The quoted original shown inside a reply bubble. */

@Composable
private fun PhotoQualityOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) Mint.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = Mist
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = "Selected",
                    tint = Mint,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

/** The quoted original shown inside a reply bubble. */
@Composable
private fun QuoteBlock(
    author: String,
    text: String,
    outgoing: Boolean,
    onClick: (() -> Unit)?
) {
    val palette = LocalNanuPalette.current
    val bubble = if (outgoing) SignalOutgoingBubble else SignalIncomingBubble
    val panel = quotePanelColor(bubble, palette.isDark)
    val authorColor = if (palette.isDark) Color(0xFFA6E5C0) else Color(0xFF128C7E)
    val quoteTextColor = if (palette.isDark) Color(0xFFA1B4AD) else Color(0xFF667781)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(RoundedCornerShape(8.dp))
            .background(panel)
            .then(
                if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
            )
            .padding(end = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .padding(vertical = 4.dp)
                .width(4.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(2.dp))
                .background(Mint)
        )
        Spacer(Modifier.width(8.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(top = 5.dp, bottom = 6.dp)
        ) {
            Text(
                text = author,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.5.sp,
                    lineHeight = 16.sp
                ),
                fontWeight = FontWeight.SemiBold,
                color = authorColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 14.5.sp,
                    lineHeight = 19.sp
                ),
                color = quoteTextColor,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** WhatsApp's quoted panel is a slightly darker, greener shade of the bubble. */
private fun quotePanelColor(bubble: Color, dark: Boolean): Color =
    if (dark) {
        Color(
            red = (bubble.red * 0.95f).coerceIn(0f, 1f),
            green = (bubble.green * 0.87f).coerceIn(0f, 1f),
            blue = (bubble.blue * 0.93f).coerceIn(0f, 1f)
        )
    } else {
        Color(
            red = (bubble.red * 0.93f).coerceIn(0f, 1f),
            green = (bubble.green * 0.96f).coerceIn(0f, 1f),
            blue = (bubble.blue * 0.90f).coerceIn(0f, 1f)
        )
    }

/** Full reaction picker dialog: grid of common emoji for reacting to a message. */
@Composable
private fun ReactionPickerDialog(
    onDismiss: () -> Unit,
    onReaction: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose emoji") },
        text = {
            Column(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(7),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(8.dp)
                ) {
                    gridItems(SIGNAL_REACTION_EMOJIS, key = { it }) { emoji ->
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { onReaction(emoji) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = emoji,
                                fontSize = 24.sp,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private val SIGNAL_REACTION_EMOJIS = listOf(
    "👍", "👎", "❤️", "😂", "😮", "😢", "🙏", "🎉", "👏", "🔥", "💯", "😍", "😎",
    "🤔", "😅", "🤯", "🎊", "✨", "💪", "🙌", "🍻", "🥳", "👀", "🤗", "😘", "🥰"
)

@Composable
private fun TypingIndicator(
    peerName: String,
    modifier: Modifier = Modifier
) {
    // WhatsApp shows a small incoming-style bubble with three dots that bounce
    // in a wave. No name and no full-width bar.
    Box(
        modifier = modifier.semantics { contentDescription = "typing" },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(11.dp))
                .background(SignalIncomingBubble)
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            AnimatedTypingDots()
        }
    }
}

@Composable
private fun AnimatedTypingDots() {
    val infiniteTransition = rememberInfiniteTransition(label = "typing-dots")
    val offsets = (0..2).map { index ->
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = -5f,
            animationSpec = infiniteRepeatable(
                animation = tween(360, delayMillis = index * 120),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dot$index"
        )
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        offsets.forEach { offset ->
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        translationY = offset.value.dp.toPx()
                    }
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(MistMuted)
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Long-press actions, confirmation and message info (AlertDialogs for now)
// ---------------------------------------------------------------------------

@Composable
private fun DeleteForMeDialog(
    count: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (count > 1) "Delete $count messages?" else "Delete message?")
        },
        text = {
            Text(
                if (count > 1) {
                    "The selected messages will be removed from this device. " +
                        "The other person keeps their copy."
                } else {
                    "This message will be removed from this device. " +
                        "The other person keeps their copy."
                },
                color = MistMuted
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Delete", color = Coral)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun DeleteForEveryoneDialog(
    peerName: String,
    count: Int = 1,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (count > 1) {
                    "Delete $count messages for everyone?"
                } else {
                    "Delete for everyone?"
                }
            )
        },
        text = {
            Text(
                if (count > 1) {
                    "This removes the selected messages for both you and $peerName. " +
                        "This cannot be undone."
                } else {
                    "This removes the message for both you and $peerName. " +
                        "This cannot be undone."
                },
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
// Composer with keyboard sheet integration
// ---------------------------------------------------------------------------

@Composable
private fun Composer(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    onSend: () -> Unit,
    onTypingStart: () -> Unit,
    onTypingStop: () -> Unit,
    replyPreview: QuotePreview?,
    onCancelReply: () -> Unit,
    onReplyPreviewClick: () -> Unit = {},
    editPreview: QuotePreview? = null,
    onCancelEdit: () -> Unit = {},
    onToggleEmoji: () -> Unit,
    onAttach: () -> Unit = {},
    onEmoji: (String) -> Unit,
    onTextFieldFocus: (Boolean) -> Unit,
    emojiActive: Boolean = false,
    onCamera: () -> Unit,
    onMic: () -> Unit,
    recordingElapsedMs: Long? = null,
    onCancelRecording: () -> Unit = {},
    onSendRecording: () -> Unit = {}
) {
    var hasTyped by remember { mutableStateOf(false) }
    val hasText = value.text.isNotBlank()
    val editing = editPreview != null
    val darkPalette = LocalNanuPalette.current.isDark
    val chatTheme = LocalChatTheme.current
    val actionColor = chatTheme.buttonColor(dark = darkPalette)
    val containerColor = MaterialTheme.colorScheme.surfaceContainer

    // Live link preview while composing: as soon as the draft contains a URL
    // (typed or pasted) fetch its OpenGraph metadata and show WhatsApp's
    // compact preview card above the input. Dismissing hides it for that URL.
    val linkUrl = remember(value.text) { LinkMetadata.firstUrl(value.text) }
    var linkPreview by remember(linkUrl) { mutableStateOf<LinkMetadata.Preview?>(null) }
    var linkPreviewLoading by remember(linkUrl) { mutableStateOf(linkUrl != null) }
    var linkPreviewDismissed by remember(linkUrl) { mutableStateOf(false) }
    LaunchedEffect(linkUrl) {
        val url = linkUrl
        if (url == null) {
            linkPreview = null
            linkPreviewLoading = false
            return@LaunchedEffect
        }
        linkPreview = null
        linkPreviewLoading = true
        // Short debounce absorbs keystrokes while a URL is still being typed;
        // a pasted link settles immediately after it.
        delay(300)
        linkPreview = LinkMetadata.fetch(url)
        linkPreviewLoading = false
    }

    Surface(color = WaChatBackground) {
        Column(modifier = Modifier.navigationBarsPadding()) {
            if (recordingElapsedMs != null) {
                RecordingBar(
                    elapsedMs = recordingElapsedMs,
                    onCancel = onCancelRecording,
                    onSend = onSendRecording
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    // WhatsApp's input pill: emoji on the left, the field, then the
                    // sticker and camera shortcuts on the right. When replying, the
                    // quote preview sits inside the same rounded container above the
                    // input row, exactly like WhatsApp's unified reply bar. The green
                    // mic/send circle sits outside the container.
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(containerColor)
                    ) {
                        if (editing) {
                            EditComposerBanner(
                                preview = editPreview!!,
                                onCancel = onCancelEdit
                            )
                        } else if (replyPreview != null) {
                            ReplyComposerBanner(
                                preview = replyPreview,
                                onCancel = onCancelReply,
                                onClick = onReplyPreviewClick
                            )
                        }
                        if (linkUrl != null && !linkPreviewDismissed) {
                            ComposerLinkPreview(
                                url = linkUrl,
                                preview = linkPreview,
                                loading = linkPreviewLoading,
                                onDismiss = { linkPreviewDismissed = true }
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = onToggleEmoji,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Icon(
                                    imageVector = if (emojiActive) {
                                        Icons.Filled.Keyboard
                                    } else {
                                        Icons.Filled.EmojiEmotions
                                    },
                                    contentDescription = if (emojiActive) "Keyboard" else "Emoji",
                                    tint = MistMuted,
                                    modifier = Modifier.size(24.dp)
                                )
                            }

                            BasicTextField(
                                value = value,
                                onValueChange = { newValue ->
                                    onValueChange(newValue)
                                    if (newValue.text.isNotBlank()) {
                                        // Refresh the typing state on every keystroke;
                                        // the view model debounces the stop frame.
                                        hasTyped = true
                                        onTypingStart()
                                    } else if (hasTyped) {
                                        hasTyped = false
                                        onTypingStop()
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .onFocusChanged { focusState ->
                                        onTextFieldFocus(focusState.isFocused)
                                    },
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(Mint),
                                maxLines = 5,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.None),
                                decorationBox = { innerTextField ->
                                    // Keep the vertical padding inside the
                                    // decoration box so the whole 48dp pill is a
                                    // tap target, like WhatsApp's composer.
                                    Box(
                                        modifier = Modifier.padding(top = 13.dp, bottom = 13.dp),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        if (value.text.isEmpty()) {
                                            Text(
                                                text = if (editing) "Edit message" else "Message",
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = MistMuted
                                            )
                                        }
                                        innerTextField()
                                    }
                                }
                            )

                            IconButton(
                                onClick = onAttach,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AttachFile,
                                    contentDescription = "Attach",
                                    tint = MistMuted,
                                    modifier = Modifier.size(23.dp)
                                )
                            }

                            IconButton(
                                onClick = onCamera,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PhotoCamera,
                                    contentDescription = "Camera",
                                    tint = MistMuted,
                                    modifier = Modifier.size(23.dp)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.width(8.dp))

                    // WhatsApp's round action: voice note when the field is empty,
                    // send arrow as soon as there is something to send. Its fill
                    // tracks the active chat theme.
                    FilledIconButton(
                        onClick = { if (hasText) onSend() else onMic() },
                        modifier = Modifier.size(48.dp),
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = actionColor,
                            contentColor = when {
                                // Dark WhatsApp mic: bright green fill, near-black glyph.
                                darkPalette && chatTheme == ChatTheme.Default -> Color(0xFF0A1014)
                                actionColor.luminance() > 0.62f -> Color.Black
                                else -> Color.White
                            }
                        )
                    ) {
                        Icon(
                            imageVector = if (hasText) {
                                Icons.AutoMirrored.Filled.Send
                            } else {
                                Icons.Filled.Mic
                            },
                            contentDescription = if (hasText) "Send" else "Voice message",
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * WhatsApp-style live link preview shown in the composer while a URL is typed
 * or pasted. The domain appears immediately with a loading thumbnail; once the
 * OpenGraph lookup finishes the title, description and image fill in. The X
 * dismisses it for this URL only (editing the link brings it back).
 */
@Composable
private fun ComposerLinkPreview(
    url: String,
    preview: LinkMetadata.Preview?,
    loading: Boolean,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val dark = LocalNanuPalette.current.isDark
    val domain = preview?.domain?.takeIf { it.isNotBlank() }
        ?: runCatching { Uri.parse(url).host?.removePrefix("www.") }.getOrNull()
            .orEmpty()
            .ifBlank { url }
    val surface = if (dark) Color(0xFF1D2429) else Color.White
    val titleColor = MaterialTheme.colorScheme.onSurface
    val mutedColor = if (dark) Color(0xFF8D9599) else Color(0xFF667781)
    val accent = if (dark) Color(0xFF25D366) else Color(0xFF128C7E)
    val open: () -> Unit = {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(LinkMetadata.normalizeUrl(url)))
            )
        }
    }
    Row(
        modifier = Modifier
            .padding(start = 6.dp, end = 6.dp, top = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(surface)
            .clickable(onClick = open)
            .padding(start = 10.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = domain.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val heading = preview?.title?.takeIf { it.isNotBlank() }
                ?: preview?.siteName?.takeIf { it.isNotBlank() }
            when {
                heading != null -> {
                    Spacer(Modifier.height(1.dp))
                    Text(
                        text = heading,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = titleColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                loading -> {
                    Spacer(Modifier.height(1.dp))
                    Text(
                        text = "Loading preview\u2026",
                        style = MaterialTheme.typography.bodySmall,
                        color = mutedColor,
                        maxLines = 1
                    )
                }
            }
            preview?.description?.takeIf { it.isNotBlank() }?.let { description ->
                Spacer(Modifier.height(1.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = mutedColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        val imageUrl = preview?.imageUrl
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (dark) Color(0xFF2A3238) else Color(0xFFF0F2F5)),
            contentAlignment = Alignment.Center
        ) {
            when {
                !imageUrl.isNullOrBlank() -> coil.compose.AsyncImage(
                    model = imageUrl,
                    contentDescription = "Link thumbnail",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                loading -> androidx.compose.material3.CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = accent
                )
                else -> Icon(
                    imageVector = Icons.Filled.Link,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        IconButton(
            onClick = onDismiss,
            modifier = Modifier.size(32.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "Dismiss link preview",
                tint = mutedColor,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

/** Composer replacement shown while a voice note is being captured. */
@Composable
private fun RecordingBar(
    elapsedMs: Long,
    onCancel: () -> Unit,
    onSend: () -> Unit
) {
    val infinite = rememberInfiniteTransition(label = "recordPulse")
    val pulse by infinite.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "recordDot"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(Color.Red.copy(alpha = pulse))
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = formatElapsed(elapsedMs),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = "Recording…",
            style = MaterialTheme.typography.bodyMedium,
            color = MistMuted,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onCancel) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "Cancel recording",
                tint = MistMuted
            )
        }
        FilledIconButton(
            onClick = onSend,
            modifier = Modifier.size(48.dp),
            shape = CircleShape,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = LocalChatTheme.current.buttonColor(
                    dark = LocalNanuPalette.current.isDark
                ),
                contentColor = if (LocalNanuPalette.current.isDark &&
                    LocalChatTheme.current == ChatTheme.Default
                ) {
                    Color(0xFF0A1014)
                } else if (LocalChatTheme.current.buttonColor().luminance() > 0.62f) {
                    Color.Black
                } else {
                    Color.White
                }
            )
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Send,
                contentDescription = "Send voice message",
                modifier = Modifier.size(21.dp)
            )
        }
    }
}

/** "0:07" style timer for the recording bar. */
private fun formatElapsed(millis: Long): String {
    val totalSeconds = (millis / 1000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "%d:%02d".format(minutes, seconds)
}

/** Signal-style pinned banner at the top of the chat — no cross to dismiss,
 *  just a pin icon and the message preview. Tapping jumps to the message. */
@Composable
private fun PinnedBanner(
    text: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable { onClick() }
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Filled.PushPin,
            contentDescription = "Pinned message",
            tint = Mint,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Pinned message",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = Mint
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = Mist,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ReplyComposerBanner(
    preview: QuotePreview,
    onCancel: () -> Unit,
    onClick: () -> Unit = {}
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val imageLoader = remember(context) { com.nanu.chat.signalpoc.ui.util.NanuImageLoader.get(context) }
    val dark = LocalNanuPalette.current.isDark
    val outer = MaterialTheme.colorScheme.surfaceContainer
    val panel = if (dark) {
        Color(0xFF1D2429)
    } else {
        Color(
            red = (outer.red * 0.94f).coerceIn(0f, 1f),
            green = (outer.green * 0.95f).coerceIn(0f, 1f),
            blue = (outer.blue * 0.96f).coerceIn(0f, 1f)
        )
    }
    val authorColor = if (dark) Color(0xFFA6E5C0) else Color(0xFF128C7E)
    val quoteTextColor = if (dark) Color(0xFF8D9599) else Color(0xFF667781)

    Box(modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 6.dp)) {
        // WhatsApp lets you tap the reply bar to jump back to the quoted bubble.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .clip(RoundedCornerShape(10.dp))
                .background(panel)
                .clickable(onClick = onClick),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .padding(vertical = 5.dp)
                    .width(4.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(2.dp))
                    .background(Mint)
            )
            Spacer(Modifier.width(9.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(top = 6.dp, bottom = 7.dp)
            ) {
                Text(
                    text = preview.author,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 13.5.sp,
                        lineHeight = 17.sp
                    ),
                    fontWeight = FontWeight.SemiBold,
                    color = authorColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(1.dp))
                Text(
                    text = preview.text,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 15.5.sp,
                        lineHeight = 20.sp
                    ),
                    color = quoteTextColor,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            // Media quote thumbnail, as shown by WhatsApp for photos, GIFs and
            // stickers. Text quotes have no thumbnail.
            preview.thumbPath?.let { path ->
                Spacer(Modifier.width(8.dp))
                coil.compose.AsyncImage(
                    model = coil.request.ImageRequest.Builder(context)
                        .data(java.io.File(path))
                        .build(),
                    imageLoader = imageLoader,
                    contentDescription = "Quoted media",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .padding(end = 4.dp)
                        .size(44.dp)
                        .clip(RoundedCornerShape(6.dp))
                )
            }
            IconButton(
                onClick = onCancel,
                modifier = Modifier
                    .align(Alignment.Top)
                    .padding(top = 3.dp, end = 1.dp)
                    .size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Cancel reply",
                    tint = quoteTextColor,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

/** Banner shown above the composer while editing an outgoing message. */
@Composable
private fun EditComposerBanner(
    preview: QuotePreview,
    onCancel: () -> Unit
) {
    val dark = LocalNanuPalette.current.isDark
    val outer = MaterialTheme.colorScheme.surfaceContainer
    val panel = if (dark) {
        Color(0xFF1D2429)
    } else {
        Color(
            red = (outer.red * 0.94f).coerceIn(0f, 1f),
            green = (outer.green * 0.95f).coerceIn(0f, 1f),
            blue = (outer.blue * 0.96f).coerceIn(0f, 1f)
        )
    }
    val authorColor = if (dark) Color(0xFFA6E5C0) else Color(0xFF128C7E)
    val quoteTextColor = if (dark) Color(0xFF8D9599) else Color(0xFF667781)
    Box(modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 6.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .clip(RoundedCornerShape(10.dp))
                .background(panel),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .padding(vertical = 5.dp)
                    .width(4.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(2.dp))
                    .background(Mint)
            )
            Spacer(Modifier.width(9.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(top = 6.dp, bottom = 7.dp)
            ) {
                Text(
                    text = "Editing message",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 13.5.sp,
                        lineHeight = 17.sp
                    ),
                    fontWeight = FontWeight.SemiBold,
                    color = authorColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(1.dp))
                Text(
                    text = preview.text,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 15.5.sp,
                        lineHeight = 20.sp
                    ),
                    color = quoteTextColor,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onCancel,
                modifier = Modifier
                    .align(Alignment.Top)
                    .padding(top = 3.dp, end = 1.dp)
                    .size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Cancel edit",
                    tint = quoteTextColor,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

/**
 * Full-conversation search results. Because messages are end-to-end encrypted,
 * the query runs only against this device's decrypted Room cache. Tapping a hit
 * closes search and scrolls the conversation to that message.
 */
@Composable
private fun SearchResultsOverlay(
    query: String,
    results: List<ChatMessageEntity>,
    peerName: String,
    onSelect: (ChatMessageEntity) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface
    ) {
        when {
            query.isBlank() -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Search this conversation",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MistMuted
                )
            }

            results.isEmpty() -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No messages found",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MistMuted
                )
            }

            else -> Column(modifier = Modifier.fillMaxSize()) {
                Text(
                    text = when (results.size) {
                        1 -> "1 message"
                        else -> "${results.size} messages"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MistMuted,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                )
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(results, key = { it.id }) { result ->
                        SearchResultRow(
                            result = result,
                            peerName = peerName,
                            query = query,
                            onClick = { onSelect(result) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultRow(
    result: ChatMessageEntity,
    peerName: String,
    query: String,
    onClick: () -> Unit
) {
    val author = if (result.outgoing) "You" else peerName
    val text = when {
        result.deletedForEveryone -> DELETED_TEXT
        else -> AttachmentEnvelope.preview(result.body)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = author,
                style = MaterialTheme.typography.labelMedium,
                color = if (result.outgoing) Mint else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = formatDayHeader(result.timestamp) + " · " + formatClock(result.timestamp),
                style = MaterialTheme.typography.labelSmall,
                color = MistMuted
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = highlightQuery(text, query),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Bolds the matched substring so hits are scannable in a dense result list. */
@Composable
private fun highlightQuery(text: String, query: String): AnnotatedString {
    if (query.isBlank()) return AnnotatedString(text)
    // Read the token in composition; `remember`'s calculation is not composable.
    val highlight = Mint
    return remember(text, query, highlight) {
        val start = text.indexOf(query, ignoreCase = true)
        if (start < 0) {
            AnnotatedString(text)
        } else {
            buildAnnotatedString {
                append(text.substring(0, start))
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = highlight)) {
                    append(text.substring(start, start + query.length))
                }
                append(text.substring(start + query.length))
            }
        }
    }
}

package com.nanu.chat.signalpoc.ui.signal.profile

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.items as lazyItems
import androidx.compose.foundation.lazy.itemsIndexed as lazyItemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nanu.chat.signalpoc.data.AttachmentEnvelope
import com.nanu.chat.signalpoc.data.AvatarStore
import com.nanu.chat.signalpoc.data.ChatMessageEntity
import com.nanu.chat.signalpoc.ui.component.FullScreenAvatar
import com.nanu.chat.signalpoc.ui.component.UserAvatar
import com.nanu.chat.signalpoc.ui.theme.Coral
import com.nanu.chat.signalpoc.ui.theme.Mint
import com.nanu.chat.signalpoc.ui.theme.MintInk
import com.nanu.chat.signalpoc.ui.theme.Mist
import com.nanu.chat.signalpoc.ui.theme.MistMuted
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The chat profile Signal opens when you tap the conversation header.
 *
 * It is intentionally built from what this app can actually do: shared photos,
 * pinned and starred messages, in-chat search and the two privacy switches.
 * Signal-only rows (disappearing messages, chat lock, media visibility) are
 * omitted rather than shown as dead ends.
 */
@Composable
fun ChatProfileScreen(
    peerName: String,
    peerId: Long,
    avatars: AvatarStore,
    status: String,
    messages: List<ChatMessageEntity>,
    readReceiptsEnabled: Boolean,
    presenceVisible: Boolean,
    onToggleReadReceipts: () -> Unit,
    onTogglePresence: () -> Unit,
    loadAttachment: suspend (ChatMessageEntity) -> String?,
    onJumpToMessage: (ChatMessageEntity) -> Unit,
    onClearChat: () -> Unit,
    onDismiss: () -> Unit
) {
    val visible = remember(messages) {
        messages.filter { !it.deletedForEveryone && !it.deletedLocally }
    }
    val photos = remember(visible) { visible.filter { AttachmentEnvelope.isAttachment(it.body) } }
    val mediaImages = remember(photos) {
        photos.filter {
            val meta = AttachmentEnvelope.decode(it.body)
            meta != null && meta.mime.startsWith("image/") && !meta.sticker
        }
    }
    val pinned = remember(visible) { visible.filter { it.pinned } }
    val starred = remember(visible) { visible.filter { it.starred } }

    var menuOpen by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var showPinned by remember { mutableStateOf(false) }
    var showStarred by remember { mutableStateOf(false) }
    var showMedia by remember { mutableStateOf(false) }
    var viewerIndex by remember { mutableIntStateOf(-1) }
    var showAvatar by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(Modifier.fillMaxSize()) {
                // WhatsApp's contact-info app bar carries only the back arrow and
                // the overflow; the name lives in the header below it.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Mist
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = "Chat options",
                                tint = Mist
                            )
                        }
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Clear chat") },
                                onClick = {
                                    menuOpen = false
                                    confirmClear = true
                                }
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                ) {
                    ProfileHeader(
                        peerName = peerName,
                        peerId = peerId,
                        avatars = avatars,
                        status = status,
                        mediaCount = photos.size,
                        onOpenAvatar = { showAvatar = true },
                        onOpenMedia = { showMedia = true }
                    )
                    if (photos.isNotEmpty()) {
                        MediaStrip(
                            photos = photos,
                            loadAttachment = loadAttachment,
                            onOpen = { index -> viewerIndex = index }
                        )
                    }

                    Spacer(Modifier.height(10.dp))

                    // WhatsApp groups the rows into white cards separated by a
                    // grey gap, instead of one long list with dividers.
                    ProfileGroup {
                        ProfileRow(
                            icon = Icons.Filled.Search,
                            label = "Search messages",
                            onClick = { showSearch = true }
                        )
                        ProfileDivider()
                        ProfileRow(
                            icon = Icons.Filled.PushPin,
                            label = "Pinned messages",
                            detail = if (pinned.isEmpty()) null else pinned.size.toString(),
                            onClick = { if (pinned.isNotEmpty()) showPinned = true }
                        )
                        ProfileDivider()
                        ProfileRow(
                            icon = Icons.Filled.Star,
                            label = "Starred messages",
                            detail = if (starred.isEmpty()) null else starred.size.toString(),
                            onClick = { if (starred.isNotEmpty()) showStarred = true }
                        )
                    }

                    Spacer(Modifier.height(10.dp))

                    ProfileGroup {
                        SwitchRow(
                            label = "Read receipts",
                            detail = "If turned off, neither you nor $peerName will see read receipts",
                            checked = readReceiptsEnabled,
                            onCheckedChange = { onToggleReadReceipts() }
                        )
                        ProfileDivider()
                        SwitchRow(
                            label = "Show online status",
                            detail = "If turned off, neither you nor $peerName will see online status",
                            checked = presenceVisible,
                            onCheckedChange = { onTogglePresence() }
                        )
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }

        if (showSearch) {
            MessageSearchDialog(
                messages = visible,
                onDismiss = { showSearch = false },
                onPick = { message ->
                    showSearch = false
                    onJumpToMessage(message)
                    onDismiss()
                }
            )
        }

        if (showPinned) {
            MessageListDialog(
                title = "Pinned messages",
                messages = pinned.reversed(),
                onDismiss = { showPinned = false },
                onPick = { message ->
                    showPinned = false
                    onJumpToMessage(message)
                    onDismiss()
                }
            )
        }

        if (showStarred) {
            MessageListDialog(
                title = "Starred messages",
                messages = starred.reversed(),
                onDismiss = { showStarred = false },
                onPick = { message ->
                    showStarred = false
                    onJumpToMessage(message)
                    onDismiss()
                }
            )
        }

        if (showMedia) {
            AllMediaDialog(
                all = visible,
                loadAttachment = loadAttachment,
                onDismiss = { showMedia = false },
                onOpenImage = { message ->
                    val index = mediaImages.indexOfFirst { it.id == message.id }
                    if (index >= 0) {
                        showMedia = false
                        viewerIndex = index
                    }
                }
            )
        }

        if (viewerIndex in mediaImages.indices) {
            PhotoPagerDialog(
                photos = mediaImages,
                startIndex = viewerIndex,
                loadAttachment = loadAttachment,
                onDismiss = { viewerIndex = -1 }
            )
        }

        if (confirmClear) {
            AlertDialog(
                onDismissRequest = { confirmClear = false },
                title = { Text("Clear chat?") },
                text = {
                    Text(
                        "This removes the messages from this device only. " +
                            "$peerName keeps their copy.",
                        color = MistMuted
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        confirmClear = false
                        onClearChat()
                        onDismiss()
                    }) { Text("Clear", color = Coral) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmClear = false }) { Text("Cancel") }
                }
            )
        }
    }

    if (showAvatar) {
        FullScreenAvatar(
            name = peerName,
            userId = peerId,
            store = avatars,
            onDismiss = { showAvatar = false }
        )
    }
}

/** Avatar, name and presence line, plus the media entry point. */
@Composable
private fun ProfileHeader(
    peerName: String,
    peerId: Long,
    avatars: AvatarStore,
    status: String,
    mediaCount: Int,
    onOpenAvatar: () -> Unit,
    onOpenMedia: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // WhatsApp leads contact info with a large centred avatar; tapping it
        // opens the full-screen picture.
        UserAvatar(
            name = peerName,
            userId = peerId,
            store = avatars,
            size = 160.dp,
            modifier = Modifier.clickable(onClick = onOpenAvatar)
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = peerName,
            style = MaterialTheme.typography.headlineSmall.copy(fontSize = 22.sp),
            color = Mist,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = status,
            style = MaterialTheme.typography.bodyMedium,
            color = MistMuted
        )
        Spacer(Modifier.height(20.dp))
        ProfileGroup {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenMedia() }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Media, links, and docs",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Mist,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = mediaCount.toString(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MistMuted
                )
                Spacer(Modifier.width(10.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MistMuted,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

/** Recently shared photos; tapping one opens the full-screen pager. */
@Composable
private fun MediaStrip(
    photos: List<ChatMessageEntity>,
    loadAttachment: suspend (ChatMessageEntity) -> String?,
    onOpen: (Int) -> Unit
) {
    val recent = remember(photos) { photos.takeLast(12) }
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        lazyItemsIndexed(recent) { index, message ->
            val absoluteIndex = photos.indexOf(message)
            PhotoThumb(
                message = message,
                loadAttachment = loadAttachment,
                onClick = { onOpen(if (absoluteIndex >= 0) absoluteIndex else index) }
            )
        }
    }
}

/**
 * Decodes a downsampled bitmap so a strip of full-size photos cannot exhaust
 * the heap. [target] is the on-screen edge in pixels.
 */
@Composable
private fun rememberThumbnail(
    message: ChatMessageEntity,
    loadAttachment: suspend (ChatMessageEntity) -> String?,
    target: Int
): Bitmap? {
    val bitmap by produceState<Bitmap?>(null, message.id, message.attachmentPath) {
        val path = message.attachmentPath ?: loadAttachment(message)
        value = withContext(Dispatchers.IO) {
            path?.let { decodeSampled(it, target) }
        }
    }
    return bitmap
}

private fun decodeSampled(path: String, target: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= target && bounds.outHeight / (sample * 2) >= target) {
        sample *= 2
    }
    return runCatching {
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()
}

@Composable
private fun PhotoThumb(
    message: ChatMessageEntity,
    loadAttachment: suspend (ChatMessageEntity) -> String?,
    onClick: () -> Unit
) {
    val bitmap = rememberThumbnail(message, loadAttachment, target = 320)
    Box(
        modifier = Modifier
            .size(92.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable { onClick() }
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "Photo",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/** A full-screen, swipeable media browser over every photo in the chat. */
@Composable
private fun PhotoPagerDialog(
    photos: List<ChatMessageEntity>,
    startIndex: Int,
    loadAttachment: suspend (ChatMessageEntity) -> String?,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val pager = rememberPagerState(
            initialPage = startIndex.coerceIn(0, (photos.size - 1).coerceAtLeast(0)),
            pageCount = { photos.size }
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
                val message = photos[page]
                val bitmap = rememberThumbnail(
                    message = message,
                    loadAttachment = loadAttachment,
                    target = 1080
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable { onDismiss() },
                    contentAlignment = Alignment.Center
                ) {
                    bitmap?.let {
                        Image(
                            bitmap = it.asImageBitmap(),
                            contentDescription = "Photo",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Close photo",
                    tint = Color.White
                )
            }
        }
    }
}

/** Sections shown inside the "All media" screen. */
private enum class MediaFilter(val label: String) {
    Photos("Photos"),
    Videos("Videos"),
    Docs("Docs"),
    Links("Links"),
    Sticker("Sticker")
}

/** Period bucket used by the "All media" sections, like WhatsApp. */
private fun mediaPeriodLabel(seconds: Long): String {
    val now = System.currentTimeMillis() / 1000L
    val age = now - seconds
    return when {
        age < 7L * 86_400 -> "RECENT"
        age < 45L * 86_400 -> "LAST MONTH"
        else -> java.text.SimpleDateFormat("MMMM", java.util.Locale.getDefault())
            .format(java.util.Date(seconds * 1000L))
            .uppercase()
    }
}

@Composable
private fun AllMediaDialog(
    all: List<ChatMessageEntity>,
    loadAttachment: suspend (ChatMessageEntity) -> String?,
    onDismiss: () -> Unit,
    onOpenImage: (ChatMessageEntity) -> Unit
) {
    var filter by remember { mutableStateOf(MediaFilter.Photos) }
    val metas = remember(all) {
        all.associate { it.id to AttachmentEnvelope.decode(it.body) }
    }
    val images = remember(all, metas) {
        all.filter { metas[it.id]?.let { m -> m.mime.startsWith("image/") && !m.sticker } == true }
    }
    val videos = remember(all, metas) {
        all.filter { metas[it.id]?.mime?.startsWith("video/") == true }
    }
    val docs = remember(all, metas) {
        all.filter { AttachmentEnvelope.isDocument(metas[it.id]) }
    }
    val stickers = remember(all, metas) {
        all.filter { AttachmentEnvelope.isSticker(metas[it.id]) }
    }
    val linkRegex = remember { Regex("https?://[^\\s]+") }
    val links = remember(all) {
        all.filter { !AttachmentEnvelope.isAttachment(it.body) && linkRegex.containsMatchIn(it.body) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Mist
                        )
                    }
                    Text(
                        text = "All media",
                        style = MaterialTheme.typography.titleLarge,
                        color = Mist
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MediaFilter.entries.forEach { option ->
                        val selected = option == filter
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (selected) Mint else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.clickable { filter = option }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = when (option) {
                                        MediaFilter.Photos -> Icons.Filled.Star
                                        MediaFilter.Videos -> Icons.Filled.PlayArrow
                                        MediaFilter.Docs -> Icons.Filled.Description
                                        MediaFilter.Links -> Icons.Filled.Link
                                        MediaFilter.Sticker -> Icons.Filled.Star
                                    },
                                    contentDescription = null,
                                    tint = if (selected) MintInk else MistMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = option.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) MintInk else Mist
                                )
                            }
                        }
                    }
                }
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (filter) {
                        MediaFilter.Photos -> GroupedMediaGrid(
                            items = images,
                            loadAttachment = loadAttachment,
                            playIcon = false,
                            onTap = onOpenImage
                        )
                        MediaFilter.Videos -> GroupedMediaGrid(
                            items = videos,
                            loadAttachment = loadAttachment,
                            playIcon = true,
                            onTap = {}
                        )
                        MediaFilter.Sticker -> GroupedMediaGrid(
                            items = stickers,
                            loadAttachment = loadAttachment,
                            playIcon = false,
                            sticker = true,
                            onTap = {}
                        )
                        MediaFilter.Docs -> GroupedMessageList(items = docs) { message ->
                            DocumentInfoRow(message, metas[message.id], loadAttachment)
                        }
                        MediaFilter.Links -> GroupedMessageList(items = links) { message ->
                            LinkInfoRow(linkRegex.find(message.body)?.value.orEmpty())
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupedMediaGrid(
    items: List<ChatMessageEntity>,
    loadAttachment: suspend (ChatMessageEntity) -> String?,
    playIcon: Boolean,
    sticker: Boolean = false,
    onTap: (ChatMessageEntity) -> Unit
) {
    val grouped = remember(items) { items.asReversed().groupBy { mediaPeriodLabel(it.timestamp) } }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        grouped.forEach { (label, list) ->
            item { MediaHeader(label) }
            list.chunked(3).forEach { row ->
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        row.forEach { message ->
                            val bitmap = rememberThumbnail(message, loadAttachment, target = 360)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        if (sticker) Color.Transparent
                                        else MaterialTheme.colorScheme.surfaceVariant
                                    )
                                    .clickable { onTap(message) },
                                contentAlignment = Alignment.Center
                            ) {
                                bitmap?.let {
                                    Image(
                                        bitmap = it.asImageBitmap(),
                                        contentDescription = if (sticker) "Sticker" else "Photo",
                                        contentScale = if (sticker) ContentScale.Fit else ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize().padding(if (sticker) 10.dp else 0.dp)
                                    )
                                }
                                if (playIcon) {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = "Video",
                                        tint = Color.White,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupedMessageList(
    items: List<ChatMessageEntity>,
    row: @Composable (ChatMessageEntity) -> Unit
) {
    val grouped = remember(items) { items.asReversed().groupBy { mediaPeriodLabel(it.timestamp) } }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        grouped.forEach { (label, list) ->
            item { MediaHeader(label) }
            list.forEach { message ->
                item { row(message) }
            }
        }
    }
}

@Composable
private fun MediaHeader(label: String) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = MistMuted,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 6.dp)
    )
}

@Composable
private fun DocumentInfoRow(
    message: ChatMessageEntity,
    meta: AttachmentEnvelope.Meta?,
    loadAttachment: suspend (ChatMessageEntity) -> String?
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                scope.launch {
                    val path = com.nanu.chat.signalpoc.data.AttachmentFiles
                        .pathIfExists(message.attachmentPath) ?: loadAttachment(message)
                    if (path != null) {
                        runCatching {
                            val uri = androidx.core.content.FileProvider.getUriForFile(
                                context,
                                "${context.packageName}.fileprovider",
                                java.io.File(path)
                            )
                            context.startActivity(
                                android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                                    setDataAndType(uri, meta?.mime ?: "*/*")
                                    addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                            )
                        }
                    }
                }
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Filled.Description,
            contentDescription = null,
            tint = Color(0xFF9C8BFF)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = meta?.name ?: "Document",
                style = MaterialTheme.typography.bodyLarge,
                color = Mist,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = meta?.size?.let { "$it bytes" }.orEmpty(),
                style = MaterialTheme.typography.labelSmall,
                color = MistMuted
            )
        }
    }
}

@Composable
private fun LinkInfoRow(url: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Filled.Link,
            contentDescription = null,
            tint = MistMuted
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = url,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Filter the conversation by text, then jump to the match. */
@Composable
private fun MessageSearchDialog(
    messages: List<ChatMessageEntity>,
    onDismiss: () -> Unit,
    onPick: (ChatMessageEntity) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val results = remember(query, messages) {
        if (query.isBlank()) {
            emptyList()
        } else {
            messages
                .filter { it.previewText().contains(query.trim(), ignoreCase = true) }
                .takeLast(40)
                .reversed()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Mist
                        )
                    }
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search messages", color = MistMuted) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp)
                    )
                }
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    lazyItems(results) { message ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPick(message) }
                                .padding(horizontal = 20.dp, vertical = 12.dp)
                        ) {
                            Text(
                                text = message.previewText(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = Mist,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Shared list UI for pinned and starred messages. */
@Composable
private fun MessageListDialog(
    title: String,
    messages: List<ChatMessageEntity>,
    onDismiss: () -> Unit,
    onPick: (ChatMessageEntity) -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = true)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .padding(vertical = 12.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Mist,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
                LazyColumn {
                    lazyItems(messages) { message ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPick(message) }
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = message.previewText(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = Mist,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** A white rounded card holding a group of rows, as WhatsApp stacks them. */
@Composable
private fun ProfileGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface),
        content = content
    )
}

/** Hairline between two rows inside a [ProfileGroup]. */
@Composable
private fun ProfileDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 16.dp),
        color = MaterialTheme.colorScheme.outline
    )
}

@Composable
private fun ProfileRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    detail: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MistMuted,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = Mist,
            modifier = Modifier.weight(1f)
        )
        if (detail != null) {
            Text(
                text = detail,
                style = MaterialTheme.typography.bodyMedium,
                color = MistMuted,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun SwitchRow(
    label: String,
    detail: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = Mist
            )
            if (detail != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MistMuted
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/** Plain-text preview used by search and the pinned/starred lists. */
private fun ChatMessageEntity.previewText(): String = when {
    deletedForEveryone -> "This message was deleted"
    AttachmentEnvelope.isAttachment(body) -> AttachmentEnvelope.PLACEHOLDER
    body.isBlank() -> "(empty message)"
    else -> body
}

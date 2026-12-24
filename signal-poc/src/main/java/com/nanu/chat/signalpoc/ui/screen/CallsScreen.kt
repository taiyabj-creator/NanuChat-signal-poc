package com.nanu.chat.signalpoc.ui.screen

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddIcCall
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallMade
import androidx.compose.material.icons.filled.CallReceived
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nanu.chat.signalpoc.AppContainer
import com.nanu.chat.signalpoc.NanuChatApp
import com.nanu.chat.signalpoc.call.CallLogEntry
import com.nanu.chat.signalpoc.net.Peer
import com.nanu.chat.signalpoc.ui.component.BottomTab
import com.nanu.chat.signalpoc.ui.component.EmptyState
import com.nanu.chat.signalpoc.ui.component.NanuBottomBar
import com.nanu.chat.signalpoc.ui.component.UserAvatar
import com.nanu.chat.signalpoc.ui.theme.LocalNanuPalette
import com.nanu.chat.signalpoc.ui.theme.MistMuted
import com.nanu.chat.signalpoc.ui.util.formatClock
import java.util.Calendar
import kotlin.math.abs

private data class CallRowUi(
    val entry: CallLogEntry,
    val count: Int,
    val name: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallsScreen(
    container: AppContainer,
    onOpenChat: (peerId: Long, name: String) -> Unit,
    onOpenChats: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val logEntries by container.callLogStore.entries.collectAsStateWithLifecycle()
    val peers by container.chatRepository.peers.collectAsStateWithLifecycle()
    val dark = LocalNanuPalette.current.isDark
    val missedColor = if (dark) Color(0xFFF15C6D) else Color(0xFFEA0038)
    var showPicker by remember { mutableStateOf(false) }
    var pendingPeerId by remember { mutableStateOf(0L) }
    var pendingVideo by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        container.chatRepository.start()
        container.chatRepository.refresh()
    }

    val callPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result.values.all { it }) {
            val app = context.applicationContext as? NanuChatApp
            app?.container?.callManager?.startOutgoing(pendingPeerId, pendingVideo)
        } else {
            Toast.makeText(
                context,
                if (pendingVideo) "Camera and microphone permissions are required"
                else "Microphone permission is required",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun startCall(peerId: Long, video: Boolean) {
        if (peerId <= 0L) return
        pendingPeerId = peerId
        pendingVideo = video
        val missing = buildList {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
                PackageManager.PERMISSION_GRANTED
            ) add(Manifest.permission.RECORD_AUDIO)
            if (video && ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) !=
                PackageManager.PERMISSION_GRANTED
            ) add(Manifest.permission.CAMERA)
        }
        if (missing.isEmpty()) {
            val app = context.applicationContext as? NanuChatApp
            app?.container?.callManager?.startOutgoing(peerId, video)
        } else {
            callPermissionLauncher.launch(missing.toTypedArray())
        }
    }

    val peerNames = remember(peers) { peers.associate { it.id to it.username } }
    val rows = remember(logEntries, peerNames) {
        buildCallRows(logEntries, peerNames)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            NanuBottomBar(
                selected = BottomTab.CALLS,
                onSelect = { tab ->
                    when (tab) {
                        BottomTab.CHATS -> onOpenChats()
                        BottomTab.SETTINGS -> onOpenSettings()
                        BottomTab.CALLS -> Unit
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
            Column(modifier = Modifier.fillMaxSize()) {
                Text(
                    text = "Recent",
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .statusBarsPadding()
                        .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 10.dp)
                )
                if (rows.isEmpty()) {
                    EmptyState(
                        icon = Icons.Filled.Call,
                        title = "No recent calls",
                        message = "Your voice and video calls will appear here.",
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 72.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 96.dp)
                    ) {
                        items(rows, key = { it.entry.id }) { row ->
                            CallLogRow(
                                row = row,
                                avatars = container.avatars,
                                missedColor = missedColor,
                                onOpenChat = {
                                    onOpenChat(row.entry.peerId, row.name)
                                },
                                onCallBack = { startCall(row.entry.peerId, row.entry.video) }
                            )
                        }
                    }
                }
            }

            FloatingActionButton(
                onClick = { showPicker = true },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = 20.dp)
                    .size(56.dp),
                shape = RoundedCornerShape(16.dp),
                containerColor = Color(0xFF21C063),
                contentColor = Color(0xFF0B141A)
            ) {
                Icon(
                    imageVector = Icons.Filled.AddIcCall,
                    contentDescription = "New call"
                )
            }
        }
    }

    if (showPicker) {
        ModalBottomSheet(
            onDismissRequest = { showPicker = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 20.dp)
            ) {
                Text(
                    text = "New call",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 20.dp, top = 8.dp, bottom = 10.dp)
                )
                if (peers.isEmpty()) {
                    Text(
                        text = "No contacts yet",
                        color = MistMuted,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(20.dp)
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth()) {
                        items(peers, key = { it.id }) { peer ->
                            CallPickerRow(
                                peer = peer,
                                avatars = container.avatars,
                                onVoice = {
                                    showPicker = false
                                    startCall(peer.id, false)
                                },
                                onVideo = {
                                    showPicker = false
                                    startCall(peer.id, true)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun buildCallRows(
    entries: List<CallLogEntry>,
    names: Map<Long, String>
): List<CallRowUi> {
    val sorted = entries.sortedByDescending { it.timestamp }
    val result = ArrayList<CallRowUi>()
    for (entry in sorted) {
        val previous = result.lastOrNull()
        val canGroup = previous != null &&
            previous.entry.peerId == entry.peerId &&
            previous.entry.video == entry.video &&
            previous.entry.outgoing == entry.outgoing &&
            previous.entry.missed == entry.missed &&
            previous.entry.answeredElsewhere == entry.answeredElsewhere &&
            previous.entry.answered == entry.answered &&
            abs(previous.entry.timestamp - entry.timestamp) <= 30 * 60_000L
        if (canGroup && previous != null) {
            result[result.lastIndex] = previous.copy(count = previous.count + 1)
        } else {
            result += CallRowUi(
                entry = entry,
                count = 1,
                name = names[entry.peerId] ?: entry.peerName
            )
        }
    }
    return result
}

@Composable
private fun CallLogRow(
    row: CallRowUi,
    avatars: com.nanu.chat.signalpoc.data.AvatarStore,
    missedColor: Color,
    onOpenChat: () -> Unit,
    onCallBack: () -> Unit
) {
    val entry = row.entry
    val nameColor = if (entry.missed) missedColor else MaterialTheme.colorScheme.onBackground
    val arrowTint = if (entry.missed) missedColor else MistMuted
    val arrow = if (entry.outgoing) Icons.Filled.CallMade else Icons.Filled.CallReceived
    val typeIcon = if (entry.video) Icons.Filled.Videocam else Icons.Filled.Call
    val displayName = if (row.count > 1) "${row.name} (${row.count})" else row.name

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenChat)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        UserAvatar(
            name = row.name,
            userId = entry.peerId,
            store = avatars,
            size = 52.dp
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = displayName,
                color = nameColor,
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = arrow,
                    contentDescription = null,
                    tint = arrowTint,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = formatCallTime(entry.timestamp),
                    color = MistMuted,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        IconButton(onClick = onCallBack) {
            Icon(
                imageVector = typeIcon,
                contentDescription = if (entry.video) "Video call" else "Voice call",
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

@Composable
private fun CallPickerRow(
    peer: Peer,
    avatars: com.nanu.chat.signalpoc.data.AvatarStore,
    onVoice: () -> Unit,
    onVideo: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        UserAvatar(
            name = peer.username,
            userId = peer.id,
            store = avatars,
            size = 46.dp
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = peer.username,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onVoice) {
            Icon(
                imageVector = Icons.Filled.Call,
                contentDescription = "Voice call",
                tint = MaterialTheme.colorScheme.onSurface
            )
        }
        IconButton(onClick = onVideo) {
            Icon(
                imageVector = Icons.Filled.Videocam,
                contentDescription = "Video call",
                tint = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

private fun formatCallTime(timestamp: Long): String {
    val now = System.currentTimeMillis()
    val diff = (now - timestamp).coerceAtLeast(0L)
    if (diff < 60_000L) return "Just now"
    if (diff < 3_600_000L) {
        val minutes = (diff / 60_000L).coerceAtLeast(1L)
        return if (minutes == 1L) "1 minute ago" else "$minutes minutes ago"
    }
    val nowCal = Calendar.getInstance().apply { timeInMillis = now }
    val thenCal = Calendar.getInstance().apply { timeInMillis = timestamp }
    val sameYear = nowCal.get(Calendar.YEAR) == thenCal.get(Calendar.YEAR)
    val sameDay = sameYear && nowCal.get(Calendar.DAY_OF_YEAR) == thenCal.get(Calendar.DAY_OF_YEAR)
    if (sameDay) return "Today, ${formatClock(timestamp)}"
    val yesterday = (nowCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
    val isYesterday = yesterday.get(Calendar.YEAR) == thenCal.get(Calendar.YEAR) &&
        yesterday.get(Calendar.DAY_OF_YEAR) == thenCal.get(Calendar.DAY_OF_YEAR)
    if (isYesterday) return "Yesterday, ${formatClock(timestamp)}"
    val months = arrayOf(
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December"
    )
    val day = thenCal.get(Calendar.DAY_OF_MONTH)
    val month = months[thenCal.get(Calendar.MONTH)]
    val date = if (sameYear) "$day $month" else "$day $month ${thenCal.get(Calendar.YEAR)}"
    return "$date, ${formatClock(timestamp)}"
}

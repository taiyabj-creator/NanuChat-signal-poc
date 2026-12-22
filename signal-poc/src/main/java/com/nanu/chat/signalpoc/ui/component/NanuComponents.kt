package com.nanu.chat.signalpoc.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nanu.chat.signalpoc.ui.theme.Mint
import com.nanu.chat.signalpoc.ui.theme.MistMuted
import com.nanu.chat.signalpoc.ui.theme.WaPillBackground
import com.nanu.chat.signalpoc.ui.theme.WaPillText
import kotlin.math.abs

private val avatarGradients = listOf(
    listOf(Color(0xFF37D6A8), Color(0xFF157A63)),
    listOf(Color(0xFF7C9CFF), Color(0xFF3550C4)),
    listOf(Color(0xFFFFB86B), Color(0xFFCC4E0B)),
    listOf(Color(0xFFC084FC), Color(0xFF6B21A8)),
    listOf(Color(0xFF67E8F9), Color(0xFF0E7490))
)

/** Initials in a gradient disc — the app has no avatar upload in this release. */
@Composable
fun Avatar(name: String, size: Dp = 48.dp, modifier: Modifier = Modifier) {
    val gradient = remember(name) {
        avatarGradients[abs(name.hashCode()) % avatarGradients.size]
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.linearGradient(gradient)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initialsOf(name),
            color = Color.White,
            fontSize = (size.value * 0.36f).sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

fun initialsOf(name: String): String {
    val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return when {
        parts.isEmpty() -> "?"
        parts.size == 1 -> parts[0].take(1).uppercase()
        else -> (parts[0].take(1) + parts[1].take(1)).uppercase()
    }
}

/** Small live indicator used in both app bars. */
@Composable
fun ConnectionBadge(connected: Boolean, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (connected) Mint else MistMuted.copy(alpha = 0.45f))
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = if (connected) "Connected" else "Reconnecting…",
            style = MaterialTheme.typography.labelSmall,
            color = if (connected) Mint else MistMuted
        )
    }
}

@Composable
fun LoadingWheel(modifier: Modifier = Modifier) {
    CircularProgressIndicator(
        modifier = modifier.size(30.dp),
        color = MaterialTheme.colorScheme.primary,
        strokeWidth = 2.5.dp
    )
}

/** Centred placeholder for empty lists and hard failures. */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    Column(
        modifier = modifier.padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.material3.Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MistMuted,
            textAlign = TextAlign.Center
        )
        if (action != null) {
            Spacer(Modifier.height(20.dp))
            action()
        }
    }
}

/** Centred day separator inside the message list (WhatsApp's dark pill). */
@Composable
fun DayChip(label: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(WaPillBackground)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = WaPillText
        )
    }
}

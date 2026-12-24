package com.nanu.chat.signalpoc.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.nanu.chat.signalpoc.ui.theme.LocalNanuPalette
import com.nanu.chat.signalpoc.ui.theme.Mint
import com.nanu.chat.signalpoc.ui.theme.MistMuted

/** The top-level destinations reachable from the bottom bar. */
enum class BottomTab(val label: String, val icon: ImageVector) {
    CHATS("Chats", Icons.Filled.Email),
    CALLS("Calls", Icons.Filled.Call),
    SETTINGS("Settings", Icons.Filled.Settings)
}

/**
 * WhatsApp-style bottom navigation. It lives on the two top-level screens
 * only; the one-to-one conversation is a full-screen destination above them.
 */
@Composable
fun NanuBottomBar(
    selected: BottomTab,
    onSelect: (BottomTab) -> Unit,
    glass: Boolean = false
) {
    val items: @Composable RowScope.() -> Unit = {
        BottomTab.entries.forEach { tab ->
            NavigationBarItem(
                selected = tab == selected,
                onClick = { if (tab != selected) onSelect(tab) },
                icon = { Icon(tab.icon, contentDescription = tab.label) },
                label = { Text(tab.label) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = Mint,
                    selectedTextColor = Mint,
                    indicatorColor = Mint.copy(alpha = 0.14f),
                    unselectedIconColor = MistMuted,
                    unselectedTextColor = MistMuted
                )
            )
        }
    }
    if (!glass) {
        NavigationBar(
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp
        ) { items() }
        return
    }
    val dark = LocalNanuPalette.current.isDark
    val fill = if (dark) {
        Brush.verticalGradient(
            listOf(
                Color(0xFF111A21).copy(alpha = 0.72f),
                Color(0xFF070C10).copy(alpha = 0.86f)
            )
        )
    } else {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.82f),
                Color.White.copy(alpha = 0.68f)
            )
        )
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(fill)
            .drawBehind {
                drawLine(
                    color = if (dark) Color.White.copy(alpha = 0.16f)
                    else Color.White.copy(alpha = 0.90f),
                    start = Offset(0f, 0f),
                    end = Offset(size.width, 0f),
                    strokeWidth = 1.dp.toPx()
                )
            }
    ) {
        NavigationBar(
            containerColor = Color.Transparent,
            tonalElevation = 0.dp
        ) { items() }
    }
}

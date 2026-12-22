package com.nanu.chat.signalpoc.ui.signal.emoji

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StickyNote2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.nanu.chat.signalpoc.data.Sticker
import com.nanu.chat.signalpoc.data.StickerPack
import com.nanu.chat.signalpoc.data.buildStickerPacks
import com.nanu.chat.signalpoc.ui.theme.Mint
import com.nanu.chat.signalpoc.ui.theme.MistMuted
import com.nanu.chat.signalpoc.ui.util.NanuImageLoader
import org.json.JSONArray

/**
 * Most-recently-sent stickers, newest first, persisted across launches.
 *
 * WhatsApp keeps a "Recents" tab at the front of the sticker rail; this is the
 * same idea. Only the sticker id (file name) is stored so the list stays tiny
 * and never keeps a deleted file alive.
 */
object StickerRecents {
    private const val PREFS = "nanuchat_stickers"
    private const val KEY = "recents"
    private const val MAX = 30

    fun load(context: android.content.Context): List<String> {
        val raw = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
            .getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).map { array.getString(it) }
        }.getOrDefault(emptyList())
    }

    /** Records [id] as most recent and returns the updated list. */
    fun record(context: android.content.Context, id: String): List<String> {
        if (id.isBlank()) return load(context)
        val updated = (listOf(id) + load(context).filter { it != id }).take(MAX)
        runCatching {
            val array = JSONArray()
            updated.forEach { array.put(it) }
            context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
                .edit()
                .putString(KEY, array.toString())
                .apply()
        }
        return updated
    }

    /** Drops [id] after the sticker was removed from the library. */
    fun remove(context: android.content.Context, id: String): List<String> {
        val updated = load(context).filter { it != id }
        runCatching {
            val array = JSONArray()
            updated.forEach { array.put(it) }
            context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
                .edit()
                .putString(KEY, array.toString())
                .apply()
        }
        return updated
    }
}

/**
 * WhatsApp's sticker bar: a "Recents" entry, then one tray icon per pack, the
 * add-stickers entry, and the same fixed backspace the emoji rail uses.
 */
@Composable
fun StickerPackRail(
    stickers: List<Sticker>,
    importing: Boolean,
    onImport: () -> Unit,
    onBackspace: () -> Unit,
    recents: List<Sticker> = emptyList(),
    recentsSelected: Boolean = false,
    selectedPackId: String? = null,
    onSelectRecents: () -> Unit = {},
    onSelectPack: (String) -> Unit = {},
    favorites: List<Sticker> = emptyList(),
    favoritesSelected: Boolean = false,
    onSelectFavorites: () -> Unit = {}
) {
    val context = LocalContext.current
    val loader = remember(context) { NanuImageLoader.get(context) }
    val packs = remember(stickers) { buildStickerPacks(stickers) }
    // A null selection means the "All stickers" view, which is the default so
    // the panel never hides most of the library behind one pack.
    val allSelected = !recentsSelected && !favoritesSelected && selectedPackId == null

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(MaterialTheme.colorScheme.surface),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // WhatsApp leads the rail with "My stickers" — the user's own set.
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (favoritesSelected) Mint.copy(alpha = 0.18f)
                        else Color.Transparent
                    )
                    .clickable { onSelectFavorites() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = "My stickers",
                    tint = if (favoritesSelected) Mint else MistMuted,
                    modifier = Modifier.size(20.dp)
                )
            }

            // Then "Recents", then the packs, exactly like WhatsApp's order.
            if (recents.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (recentsSelected) Mint.copy(alpha = 0.18f)
                            else Color.Transparent
                        )
                        .clickable { onSelectRecents() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.History,
                        contentDescription = "Recent stickers",
                        tint = if (recentsSelected) Mint else MistMuted,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // "All stickers" is the default view: one grid with the whole
            // library, so imported stickers are never hidden behind a pack.
            if (stickers.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (allSelected) Mint.copy(alpha = 0.18f)
                            else Color.Transparent
                        )
                        .clickable { onSelectPack("") },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Apps,
                        contentDescription = "All stickers",
                        tint = if (allSelected) Mint else MistMuted,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            // Only Recents, Favourites and All remain in the rail; individual
            // packs are no longer listed here.

            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .clickable(enabled = !importing) { onImport() },
                contentAlignment = Alignment.Center
            ) {
                if (importing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = Mint,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.AddCircleOutline,
                        contentDescription = "Add stickers",
                        tint = MistMuted,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        }

        IconButton(onClick = onBackspace, modifier = Modifier.size(48.dp)) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Backspace,
                contentDescription = "Delete",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

/**
 * The sticker tab: the imported WhatsApp sticker library, rendered animated.
 *
 * Importing copies WhatsApp's on-device sticker folder into app storage once;
 * the picker then works without any storage permission and offline.
 */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun StickerPanel(
    stickers: List<Sticker>,
    importing: Boolean,
    onImportFromWhatsApp: () -> Unit,
    onPickFiles: () -> Unit,
    onPick: (Sticker) -> Unit,
    modifier: Modifier = Modifier,
    query: String = "",
    recents: List<Sticker> = emptyList(),
    recentsOnly: Boolean = false,
    selectedPackId: String? = null,
    favorites: List<Sticker> = emptyList(),
    favoritesOnly: Boolean = false,
    onRemove: (Sticker) -> Unit = {}
) {
    val context = LocalContext.current
    // Long-press opens WhatsApp's "Remove sticker" confirmation instead of
    // deleting on the spot, so a mis-tap cannot wipe the library entry.
    var confirmRemove by remember { mutableStateOf<Sticker?>(null) }
    val loader = remember(context) { NanuImageLoader.get(context) }
    val packs = remember(stickers) { buildStickerPacks(stickers) }
    val activePack: StickerPack? =
        packs.firstOrNull { it.id == selectedPackId }
    val filtered = remember(stickers, query) {
        if (query.isBlank()) stickers
        else stickers.filter { it.id.contains(query.trim(), ignoreCase = true) }
    }
    // Recents are resolved against the library, so a deleted sticker drops out
    // instead of showing a broken tile.
    val recentFiltered = remember(recents, query) {
        if (query.isBlank()) recents
        else recents.filter { it.id.contains(query.trim(), ignoreCase = true) }
    }
    // "My stickers" is also resolved against the library for the same reason.
    val favoriteFiltered = remember(favorites, query) {
        if (query.isBlank()) favorites
        else favorites.filter { it.id.contains(query.trim(), ignoreCase = true) }
    }
    val shown = when {
        query.isNotBlank() -> filtered
        favoritesOnly -> favoriteFiltered
        recentsOnly -> recentFiltered
        // No pack selected -> the whole library ("All stickers").
        selectedPackId == null -> filtered
        else -> activePack?.stickers ?: emptyList()
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = when {
                    query.isNotBlank() -> "${shown.size} results"
                    favoritesOnly -> "My stickers"
                    recentsOnly -> "Recents"
                    stickers.isEmpty() -> "Stickers"
                    activePack != null -> activePack.name
                    else -> "${stickers.size} stickers"
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            if (importing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    color = Mint,
                    strokeWidth = 2.dp
                )
                Spacer(Modifier.size(8.dp))
            }
            TextButton(onClick = onImportFromWhatsApp, enabled = !importing) {
                Text("WhatsApp", color = Mint, style = MaterialTheme.typography.labelMedium)
            }
            TextButton(onClick = onPickFiles, enabled = !importing) {
                Text("Files", color = Mint, style = MaterialTheme.typography.labelMedium)
            }
        }

        if (favoritesOnly && shown.isEmpty()) {
            EmptyPanel("Tap and hold a sticker, then add it to My stickers")
        } else if (recentsOnly && shown.isEmpty()) {
            EmptyPanel("Stickers you send appear here")
        } else if (stickers.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Filled.StickyNote2,
                        contentDescription = null,
                        tint = MistMuted,
                        modifier = Modifier.size(34.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = if (importing) {
                            "Importing your WhatsApp stickers…"
                        } else {
                            "Import the stickers already on this device. " +
                                "They stay in the app, no permission needed afterwards."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MistMuted,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = onImportFromWhatsApp, enabled = !importing) {
                            Text("Import from WhatsApp", color = Mint)
                        }
                        TextButton(onClick = onPickFiles, enabled = !importing) {
                            Icon(
                                imageVector = Icons.Filled.AddPhotoAlternate,
                                contentDescription = null,
                                tint = Mint,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        } else if (shown.isEmpty()) {
            EmptyPanel("No stickers found")
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                contentPadding = PaddingValues(6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(shown, key = { it.id }) { sticker ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .combinedClickable(
                                onClick = { onPick(sticker) },
                                onLongClick = { confirmRemove = sticker }
                            )
                            .padding(6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(sticker.file)
                                .crossfade(true)
                                .build(),
                            imageLoader = loader,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }

    confirmRemove?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text("Remove sticker?") },
            text = {
                Text("This sticker will be removed from your library and recents.")
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = null
                    onRemove(target)
                }) {
                    Text("Remove", color = Mint)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

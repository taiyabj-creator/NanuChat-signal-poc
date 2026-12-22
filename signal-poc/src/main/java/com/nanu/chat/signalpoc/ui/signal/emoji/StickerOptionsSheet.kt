package com.nanu.chat.signalpoc.ui.signal.emoji

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.nanu.chat.signalpoc.ui.theme.MistMuted
import com.nanu.chat.signalpoc.ui.util.NanuImageLoader
import kotlinx.coroutines.launch
import java.io.File

/**
 * WhatsApp's sticker options sheet, opened by long-pressing a sticker.
 *
 * The layout mirrors WhatsApp: drag handle, a large preview with a close button,
 * the pack attribution, a divider, then icon rows. Actions are the ones WhatsApp
 * exposes for a sticker in a chat: save it into the library, add it to or remove
 * it from "My stickers" (favourites), and remove it from the library.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StickerOptionsSheet(
    previewPath: String?,
    loadPreview: suspend () -> String?,
    initialSavedId: String?,
    initialFavorite: Boolean,
    packLabel: String,
    onSave: suspend () -> String?,
    onAddFavorite: suspend (String) -> Boolean,
    onRemoveFavorite: suspend (String) -> Boolean,
    onRemove: suspend (String) -> Boolean,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val loader = remember(context) { NanuImageLoader.get(context) }

    var path by remember(previewPath) { mutableStateOf(previewPath) }
    var savedId by remember { mutableStateOf(initialSavedId) }
    var favorite by remember { mutableStateOf(initialFavorite) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(previewPath) {
        if (path == null) path = runCatching { loadPreview() }.getOrNull()
    }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    // Saves first when needed, so favouriting a sticker that is not in the
    // library behaves like WhatsApp's "Add to favourites" (it lands in My
    // stickers and the library together).
    fun saveThenAddFavorite() {
        if (busy) return
        busy = true
        scope.launch {
            val id = savedId ?: runCatching { onSave() }.getOrNull()
            if (id == null) {
                busy = false
                toast("Could not save this sticker")
                return@launch
            }
            savedId = id
            val ok = runCatching { onAddFavorite(id) }.getOrDefault(false)
            busy = false
            if (ok) {
                favorite = true
                toast("Added to My stickers")
            } else {
                toast("Could not update My stickers")
            }
        }
    }

    fun removeFavorite() {
        val id = savedId ?: return
        if (busy) return
        busy = true
        scope.launch {
            val ok = runCatching { onRemoveFavorite(id) }.getOrDefault(false)
            busy = false
            if (ok) {
                favorite = false
                toast("Removed from My stickers")
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 20.dp)
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(168.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val shown = path
                    if (shown != null) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(File(shown))
                                .crossfade(true)
                                .build(),
                            imageLoader = loader,
                            contentDescription = "Sticker preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            color = MistMuted,
                            strokeWidth = 2.dp
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Text(
                text = packLabel,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(Modifier.height(18.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

            // "Save sticker" only while the sticker is not in the library yet.
            if (savedId == null) {
                StickerOptionRow(
                    icon = Icons.Filled.Download,
                    label = "Save sticker",
                    enabled = !busy,
                    onClick = {
                        if (busy) return@StickerOptionRow
                        busy = true
                        scope.launch {
                            val id = runCatching { onSave() }.getOrNull()
                            busy = false
                            if (id != null) {
                                savedId = id
                                toast("Sticker saved")
                            } else {
                                toast("Could not save this sticker")
                            }
                        }
                    }
                )
            }

            // Favourite toggle — WhatsApp's "Add to favourites" / "Remove favourite".
            StickerOptionRow(
                icon = if (favorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                label = if (favorite) "Remove from favourites" else "Add to favourites",
                enabled = !busy,
                onClick = {
                    if (favorite) removeFavorite() else saveThenAddFavorite()
                }
            )

            // "Remove sticker" is only meaningful for a sticker in the library.
            if (savedId != null) {
                StickerOptionRow(
                    icon = Icons.Filled.DeleteOutline,
                    label = "Remove sticker",
                    enabled = !busy,
                    onClick = {
                        val id = savedId ?: return@StickerOptionRow
                        if (busy) return@StickerOptionRow
                        busy = true
                        scope.launch {
                            val ok = runCatching { onRemove(id) }.getOrDefault(false)
                            busy = false
                            if (ok) {
                                savedId = null
                                favorite = false
                                toast("Sticker removed")
                                onDismiss()
                            } else {
                                toast("Could not remove this sticker")
                            }
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun StickerOptionRow(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp)
        )
        Spacer(Modifier.width(32.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

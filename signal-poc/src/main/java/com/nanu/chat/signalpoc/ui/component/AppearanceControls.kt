package com.nanu.chat.signalpoc.ui.component

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.nanu.chat.signalpoc.ui.signal.bubble.AmoledWallpaperFilter
import com.nanu.chat.signalpoc.ui.signal.bubble.ChatWallpaper
import com.nanu.chat.signalpoc.ui.theme.LocalNanuPalette
import com.nanu.chat.signalpoc.ui.theme.LocalWallpaperImage
import com.nanu.chat.signalpoc.ui.theme.LocalWallpaperPreset
import com.nanu.chat.signalpoc.ui.theme.ThemeMode
import com.nanu.chat.signalpoc.ui.theme.WallpaperPreset

/**
 * Three-way theme picker (System / Light / Dark).
 *
 * Uses chips rather than a segmented control so it fits beside the section
 * subtitle on narrow screens without an experimental Material API.
 */
@Composable
fun ThemeModeSelector(
    current: ThemeMode,
    onSelect: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ThemeMode.entries.forEach { mode ->
            FilterChip(
                selected = mode == current,
                onClick = { onSelect(mode) },
                label = { Text(mode.label) }
            )
        }
    }
}

/**
 * WhatsApp's wallpaper sheet: the preset grid, an AMOLED tile, and a gallery
 * entry that opens the cropper. A picked photo is previewed with the same
 * AMOLED grade the chat will use, so the choice is not a surprise.
 */
@Composable
fun WallpaperPickerDialog(
    current: WallpaperPreset,
    customImage: java.io.File?,
    amoled: Boolean,
    onSelect: (WallpaperPreset) -> Unit,
    onCustomWallpaper: (java.io.File, Boolean) -> Unit,
    onRemoveCustom: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalNanuPalette.current
    var cropUri by remember { mutableStateOf<android.net.Uri?>(null) }
    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) cropUri = uri
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "Chat wallpaper",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (customImage != null) {
                        if (amoled) "Photo • AMOLED black" else "Photo"
                    } else {
                        "Also follows your theme."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary
                )
                Spacer(Modifier.height(16.dp))

                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.heightIn(max = 460.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item(key = "gallery") {
                        WallpaperTile(
                            label = "Gallery",
                            selected = false,
                            onClick = {
                                photoPicker.launch(
                                    PickVisualMediaRequest(
                                        ActivityResultContracts.PickVisualMedia.ImageOnly
                                    )
                                )
                            }
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(palette.chatBackground),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AddPhotoAlternate,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }
                    }

                    if (customImage != null) {
                        item(key = "photo") {
                            WallpaperTile(
                                label = "Photo",
                                selected = true,
                                onClick = {
                                    photoPicker.launch(
                                        PickVisualMediaRequest(
                                            ActivityResultContracts.PickVisualMedia.ImageOnly
                                        )
                                    )
                                }
                            ) {
                                AsyncImage(
                                    model = customImage,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    colorFilter = if (amoled) AmoledWallpaperFilter else null,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }

                    items(WallpaperPreset.entries) { preset ->
                        WallpaperTile(
                            label = preset.label,
                            selected = customImage == null && preset == current,
                            onClick = {
                                onSelect(preset)
                                onDismiss()
                            }
                        ) {
                            CompositionLocalProvider(
                                LocalWallpaperPreset provides preset,
                                // The preset tiles must show their own colour,
                                // not the photo that currently wins in the chat.
                                LocalWallpaperImage provides null
                            ) {
                                ChatWallpaper(Modifier.fillMaxSize())
                            }
                        }
                    }

                    if (customImage != null) {
                        item(key = "remove") {
                            WallpaperTile(
                                label = "Remove photo",
                                selected = false,
                                onClick = {
                                    onRemoveCustom()
                                    onDismiss()
                                }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(palette.chatBackground),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = null,
                                        tint = palette.textSecondary,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    cropUri?.let { uri ->
        WallpaperCropDialog(
            uri = uri,
            initialAmoled = amoled,
            onCancel = { cropUri = null },
            onDone = { file, grade ->
                cropUri = null
                onCustomWallpaper(file, grade)
                onDismiss()
            }
        )
    }
}

@Composable
private fun WallpaperTile(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit
) {
    val palette = LocalNanuPalette.current
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .clip(shape)
            .then(
                if (selected) {
                    Modifier.border(2.dp, palette.accent, shape)
                } else {
                    Modifier.border(1.dp, palette.divider, shape)
                }
            )
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(78.dp)
                .clip(RoundedCornerShape(topStart = 13.dp, topEnd = 13.dp))
                .background(palette.chatBackground)
        ) {
            content()
            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(24.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.accent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = palette.onAccent,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(vertical = 6.dp)
        )
    }
}

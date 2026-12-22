package com.nanu.chat.signalpoc.ui.screen

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items as listItems
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.nanu.chat.signalpoc.ui.theme.LocalNanuPalette
import com.nanu.chat.signalpoc.ui.theme.WaBrandGreen
import com.nanu.chat.signalpoc.ui.util.NanuImageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/** One row from the device's combined photo + video MediaStore gallery. */
data class GalleryMedia(
    val id: Long,
    val uri: Uri,
    val isVideo: Boolean,
    val durationMs: Long,
    val dateAdded: Long,
    val bucketId: String = "",
    val bucketName: String = ""
)

/** Max items selectable in one gallery send, matching WhatsApp's picker cap. */
const val MAX_GALLERY_PICKS = 10

/** True when the app may read the full photo + video collections. */
fun hasFullVisualMediaAccess(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) ==
            PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) ==
            PackageManager.PERMISSION_GRANTED
    }
    return ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) ==
        PackageManager.PERMISSION_GRANTED
}

/** True when the app may read at least one visual media collection. */
fun hasVisualMediaAccess(context: Context): Boolean {
    val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        buildList {
            add(Manifest.permission.READ_MEDIA_IMAGES)
            add(Manifest.permission.READ_MEDIA_VIDEO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
            }
        }
    } else {
        listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
    return permissions.any {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }
}

/** Permissions to request for the combined gallery, matched to the OS release. */
fun visualMediaPermissions(): Array<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO
        )
    } else {
        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

/**
 * Permissions the user has not granted yet. On Android 13+ this returns just
 * the missing half when only photos (or only videos) are allowed, so the app
 * can upgrade partial access instead of silently hiding every video.
 */
fun missingVisualMediaPermissions(context: Context): Array<String> {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val missing = buildList {
            if (ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_MEDIA_IMAGES
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.READ_MEDIA_IMAGES)
            }
            if (ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_MEDIA_VIDEO
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.READ_MEDIA_VIDEO)
            }
        }
        return missing.toTypedArray()
    }
    return if (ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
    ) {
        emptyArray()
    } else {
        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
}

/**
 * Newest photos AND videos on the device, ordered newest first. Missing
 * storage permission is not fatal: the caller shows an "allow access" prompt.
 */
fun loadGalleryMedia(context: Context, limit: Int = Int.MAX_VALUE): List<GalleryMedia> {
    val result = ArrayList<GalleryMedia>()

    fun query(
        collection: Uri,
        isVideo: Boolean,
        durationColumn: String?
    ) {
        val projection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DATE_ADDED)
            add(MediaStore.Images.ImageColumns.BUCKET_ID)
            add(MediaStore.Images.ImageColumns.BUCKET_DISPLAY_NAME)
            if (durationColumn != null) add(durationColumn)
        }.toTypedArray()
        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                null,
                null,
                "${MediaStore.MediaColumns.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val dateColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                val bucketIdIndex = cursor.getColumnIndex(MediaStore.Images.ImageColumns.BUCKET_ID)
                val bucketNameIndex =
                    cursor.getColumnIndex(MediaStore.Images.ImageColumns.BUCKET_DISPLAY_NAME)
                val durationIndex = durationColumn
                    ?.let { cursor.getColumnIndex(it) }
                    ?: -1
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idColumn)
                    val uri = ContentUris.withAppendedId(collection, id)
                    val bucketId = if (bucketIdIndex >= 0) {
                        cursor.getString(bucketIdIndex).orEmpty()
                    } else {
                        ""
                    }
                    val bucketName = if (bucketNameIndex >= 0) {
                        cursor.getString(bucketNameIndex).orEmpty()
                    } else {
                        ""
                    }
                    result += GalleryMedia(
                        id = id,
                        uri = uri,
                        isVideo = isVideo,
                        durationMs = if (durationIndex >= 0) {
                            cursor.getLong(durationIndex).coerceAtLeast(0L)
                        } else {
                            0L
                        },
                        dateAdded = cursor.getLong(dateColumn),
                        bucketId = bucketId.ifBlank { bucketName.ifBlank { "other" } },
                        bucketName = bucketName.ifBlank { "Other" }
                    )
                }
            }
        }
    }

    val imagesCollection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    } else {
        MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    }
    val videosCollection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    } else {
        MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    }

    query(imagesCollection, isVideo = false, durationColumn = null)
    query(
        videosCollection,
        isVideo = true,
        durationColumn = MediaStore.Video.Media.DURATION
    )

    val sorted = result.sortedWith(
        compareByDescending<GalleryMedia> { it.dateAdded }
            .thenByDescending { it.id }
    )
    return if (limit == Int.MAX_VALUE) sorted else sorted.take(limit)
}

/** Resolves an item returned by Android's system photo picker into a gallery row. */
fun galleryMediaFromUri(context: Context, uri: Uri): GalleryMedia {
    val resolver = context.contentResolver
    val mime = runCatching { resolver.getType(uri) }.getOrNull().orEmpty()
    val isVideo = mime.startsWith("video/")
    var durationMs = 0L
    if (isVideo) {
        runCatching {
            val retriever = android.media.MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                durationMs = retriever
                    .extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()
                    ?.coerceAtLeast(0L)
                    ?: 0L
            } finally {
                runCatching { retriever.release() }
            }
        }
    }
    var bucketName = "More apps"
    runCatching {
        resolver.query(
            uri,
            arrayOf(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                cursor.getString(0)?.takeIf { it.isNotBlank() }?.let { bucketName = it }
            }
        }
    }
    return GalleryMedia(
        id = uri.hashCode().toLong(),
        uri = uri,
        isVideo = isVideo,
        durationMs = durationMs,
        dateAdded = System.currentTimeMillis() / 1000L,
        bucketId = "more_apps",
        bucketName = bucketName
    )
}

/** "0:08", "1:42" for a gallery video's duration pill. */
fun formatGalleryDuration(durationMs: Long): String {
    val totalSeconds = (durationMs.coerceAtLeast(0L) / 1000L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return String.format(Locale.US, "%d:%02d", minutes, seconds)
}

/**
 * Square media thumbnail: Coil for photos, a cached extracted frame for
 * videos. Used by the chat gallery picker, attach sheet and camera filmstrip.
 */
@Composable
fun GalleryThumb(
    media: GalleryMedia,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop
) {
    val context = LocalContext.current
    if (!media.isVideo) {
        val loader = remember(context) { NanuImageLoader.get(context) }
        AsyncImage(
            model = ImageRequest.Builder(context).data(media.uri).build(),
            imageLoader = loader,
            contentDescription = "Photo",
            contentScale = contentScale,
            modifier = modifier
        )
        return
    }
    val frame by produceState<Bitmap?>(null, media.uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    context.contentResolver.loadThumbnail(
                        media.uri,
                        android.util.Size(320, 320),
                        null
                    )
                } else {
                    val mediaStoreFrame = if (media.bucketId != "more_apps" && media.id > 0) {
                        @Suppress("DEPRECATION")
                        MediaStore.Video.Thumbnails.getThumbnail(
                            context.contentResolver,
                            media.id,
                            MediaStore.Video.Thumbnails.MINI_KIND,
                            null
                        )
                    } else {
                        null
                    }
                    mediaStoreFrame ?: run {
                        val retriever = android.media.MediaMetadataRetriever()
                        try {
                            retriever.setDataSource(context, media.uri)
                            retriever.getFrameAtTime(0L)
                        } finally {
                            runCatching { retriever.release() }
                        }
                    }
                }
            }.getOrNull()
        }
    }
    Box(
        modifier = modifier.background(Color(0xFF111B21)),
        contentAlignment = Alignment.Center
    ) {
        val bitmap = frame
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "Video",
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = "Video",
                tint = Color.White.copy(alpha = 0.75f),
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

/** WhatsApp's camcorder + duration badge over a video thumbnail. */
@Composable
fun GalleryVideoBadge(
    durationMs: Long,
    modifier: Modifier = Modifier,
    fontSize: Int = 10
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(Color.Black.copy(alpha = 0.55f))
            .padding(horizontal = 5.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Filled.Videocam,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(fontSize.dp + 3.dp)
        )
        if (durationMs > 0L) {
            Spacer(Modifier.width(2.dp))
            Text(
                text = formatGalleryDuration(durationMs),
                color = Color.White,
                fontSize = fontSize.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

private enum class GalleryFolderIcon { None, MoreApps, SeeMore }

/** One row in WhatsApp's folder sheet. */
private data class GalleryFolder(
    val id: String,
    val name: String,
    val subtitle: String,
    val thumb: GalleryMedia?,
    val items: List<GalleryMedia>,
    val isSystemPicker: Boolean = false,
    val icon: GalleryFolderIcon = GalleryFolderIcon.None
)

private fun buildGalleryFolders(media: List<GalleryMedia>): List<GalleryFolder> {
    if (media.isEmpty()) return emptyList()
    val folders = ArrayList<GalleryFolder>()
    fun add(id: String, name: String, items: List<GalleryMedia>) {
        if (items.isEmpty()) return
        val count = items.size
        folders += GalleryFolder(
            id = id,
            name = name,
            subtitle = if (count == 1) "1 item" else "$count items",
            thumb = items.firstOrNull(),
            items = items
        )
    }

    add("recents", "Recents", media)
    // WhatsApp's Favourites view mirrors the full recent set on this build.
    add("favourites", "Favourites", media)

    val matchedBuckets = mutableSetOf<String>()
    fun category(vararg keys: String): List<GalleryMedia> {
        val items = media.filter { item ->
            val bucket = item.bucketName.lowercase(Locale.ROOT)
            keys.any { bucket.contains(it) }
        }
        items.forEach { matchedBuckets.add(it.bucketId) }
        return items
    }

    val camera = category("camera")
    val screenshots = category("screenshot")
    val downloads = category("download")
    val whatsapp = category("whatsapp")
    val videos = media.filter { it.isVideo }

    add("camera", "Camera", camera)
    add("videos", "Videos", videos)
    add("screenshots", "Screenshots", screenshots)
    add("downloads", "Downloads", downloads)
    add("whatsapp", "WhatsApp", whatsapp)

    val otherBuckets = media
        .filter { it.bucketId !in matchedBuckets }
        .groupBy { it.bucketId to it.bucketName }
        .entries
        .sortedWith(
            compareByDescending<Map.Entry<Pair<String, String>, List<GalleryMedia>>> { it.value.size }
                .thenBy { it.key.second.lowercase(Locale.ROOT) }
        )
    otherBuckets.forEach { (key, items) ->
        add("bucket:${key.first}", key.second.ifBlank { "Other" }, items)
    }

    val otherNames = otherBuckets.map { it.key.second }.filter { it.isNotBlank() }
    val moreAppsSubtitle = when {
        otherNames.isEmpty() -> "Other apps"
        otherNames.size == 1 -> otherNames.first()
        else -> "${otherNames.first()}, +${otherNames.size - 1}"
    }
    folders += GalleryFolder(
        id = "more_apps",
        name = "More apps",
        subtitle = moreAppsSubtitle,
        thumb = null,
        items = emptyList(),
        isSystemPicker = true,
        icon = GalleryFolderIcon.MoreApps
    )
    folders += GalleryFolder(
        id = "see_more",
        name = "See more",
        subtitle = "",
        thumb = null,
        items = emptyList(),
        isSystemPicker = true,
        icon = GalleryFolderIcon.SeeMore
    )
    return folders
}

@Composable
private fun GalleryHdChip(
    hd: Boolean,
    textColor: Color,
    onToggle: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(width = 52.dp, height = 44.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onToggle)
            .semantics {
                contentDescription = if (hd) {
                    "HD media upload quality, currently HD"
                } else {
                    "HD media upload quality, currently Original"
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(width = 36.dp, height = 28.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(if (hd) WaBrandGreen else Color.Transparent)
                .border(
                    width = 1.5.dp,
                    color = if (hd) Color.Transparent else textColor.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(6.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "HD",
                color = if (hd) Color(0xFF0B141A) else textColor.copy(alpha = 0.75f),
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
        if (hd) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = Color(0xFF0B141A),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 5.dp, bottom = 4.dp)
                    .size(16.dp)
                    .background(WaBrandGreen, CircleShape)
            )
        }
    }
}

/**
 * WhatsApp-style in-app media picker: full-screen recent photos and videos in
 * a 4-column edge-to-edge grid, camcorder duration badges on videos, numbered
 * multi-select (up to 10), centre "Recents" folder title, HD quality toggle,
 * and the bottom edit / caption / circular send bar.
 */
@Composable
fun MediaGalleryPickerDialog(
    initialHd: Boolean,
    onDismiss: () -> Unit,
    onEdit: (List<GalleryMedia>, String, Boolean) -> Unit = { _, _, _ -> },
    onSend: (List<GalleryMedia>, String, Boolean) -> Unit
) {
    val context = LocalContext.current
    val palette = LocalNanuPalette.current
    val dark = palette.isDark
    val background = if (dark) Color(0xFF0B141A) else Color.White
    val textColor = if (dark) Color.White else palette.textPrimary
    val fieldColor = if (dark) Color(0xFF1F2C33) else palette.field
    val placeholderColor = textColor.copy(alpha = 0.55f)

    var granted by remember { mutableStateOf(hasVisualMediaAccess(context)) }
    var fullAccess by remember { mutableStateOf(hasFullVisualMediaAccess(context)) }
    var media by remember { mutableStateOf<List<GalleryMedia>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var selectedFolderId by remember { mutableStateOf("recents") }
    var folderMenuOpen by remember { mutableStateOf(false) }
    var hd by remember { mutableStateOf(initialHd) }
    var caption by remember { mutableStateOf("") }
    val selected = remember { mutableStateListOf<GalleryMedia>() }
    val scope = rememberCoroutineScope()

    val folders = remember(media) { buildGalleryFolders(media) }
    val currentFolder = folders.firstOrNull { it.id == selectedFolderId } ?: folders.firstOrNull()
    val visibleMedia = currentFolder?.items.orEmpty()

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        granted = hasVisualMediaAccess(context)
        fullAccess = hasFullVisualMediaAccess(context)
    }

    val systemPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(MAX_GALLERY_PICKS)
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val mapped = withContext(Dispatchers.IO) {
                    uris.map { galleryMediaFromUri(context, it) }
                }
                val existingUris = media.map { it.uri }.toSet()
                val fresh = mapped.filter { it.uri !in existingUris }
                if (fresh.isNotEmpty()) {
                    media = fresh + media
                }
                var limitHit = false
                mapped.forEach { item ->
                    if (selected.none { it.uri == item.uri }) {
                        if (selected.size < MAX_GALLERY_PICKS) {
                            selected.add(item)
                        } else {
                            limitHit = true
                        }
                    }
                }
                if (limitHit) {
                    Toast.makeText(
                        context,
                        "Can't select more than $MAX_GALLERY_PICKS items.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                selectedFolderId = "recents"
                folderMenuOpen = false
            }
        }
    }

    fun absorbPickedUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch {
            val mapped = withContext(Dispatchers.IO) {
                uris.map { galleryMediaFromUri(context, it) }
            }
            val existingUris = media.map { it.uri }.toSet()
            val fresh = mapped.filter { it.uri !in existingUris }
            if (fresh.isNotEmpty()) {
                media = fresh + media
            }
            var limitHit = false
            mapped.forEach { item ->
                if (selected.none { it.uri == item.uri }) {
                    if (selected.size < MAX_GALLERY_PICKS) {
                        selected.add(item)
                    } else {
                        limitHit = true
                    }
                }
            }
            if (limitHit) {
                Toast.makeText(
                    context,
                    "Can't select more than $MAX_GALLERY_PICKS items.",
                    Toast.LENGTH_SHORT
                ).show()
            }
            selectedFolderId = "recents"
            folderMenuOpen = false
        }
    }

    val fallbackPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        absorbPickedUris(uris)
    }

    val openSystemPicker: () -> Unit = {
        folderMenuOpen = false
        runCatching {
            systemPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
            )
        }.onFailure {
            runCatching {
                fallbackPickerLauncher.launch(arrayOf("image/*", "video/*"))
            }.onFailure {
                Toast.makeText(context, "No system photo picker available", Toast.LENGTH_SHORT).show()
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!fullAccess) {
            val missing = missingVisualMediaPermissions(context)
            if (missing.isNotEmpty()) permissionLauncher.launch(missing)
        }
    }

    LaunchedEffect(granted) {
        if (granted) {
            loading = true
            media = withContext(Dispatchers.IO) { loadGalleryMedia(context) }
            loading = false
        } else {
            media = emptyList()
            loading = false
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(background)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
            ) {
                // WhatsApp top bar: X left, centred "Recents ▾", green HD chip right.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .height(96.dp)
                        .padding(horizontal = 4.dp)
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.align(Alignment.CenterStart)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close",
                            tint = textColor
                        )
                    }

                    Box(modifier = Modifier.align(Alignment.Center)) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { folderMenuOpen = true }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = currentFolder?.name ?: "Recents",
                                color = textColor,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.width(2.dp))
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowDown,
                                contentDescription = "Select folder",
                                tint = textColor,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    // HD quality chip with WhatsApp's check mark.
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 8.dp)
                    ) {
                        GalleryHdChip(
                            hd = hd,
                            textColor = textColor,
                            onToggle = { hd = !hd }
                        )
                    }
                }

                // Android 13+ can grant photos without videos (or the reverse).
                // Keep the grid usable and offer a one-tap upgrade so videos
                // never stay silently hidden.
                if (granted && !fullAccess) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (dark) Color(0xFF1F2C33) else Color(0xFFE9EDEF))
                            .clickable {
                                permissionLauncher.launch(visualMediaPermissions())
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Allow access to all photos and videos",
                            color = textColor,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "Allow",
                            color = WaBrandGreen,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                when {
                    !granted -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "Allow access to your photos and videos",
                                    color = textColor,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "NanuChat needs gallery access to show photos and videos you can send in this chat.",
                                    color = textColor.copy(alpha = 0.65f),
                                    fontSize = 13.sp
                                )
                                Spacer(Modifier.height(16.dp))
                                Text(
                                    text = "Allow gallery access",
                                    color = WaBrandGreen,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(22.dp))
                                        .clickable {
                                            permissionLauncher.launch(
                                                missingVisualMediaPermissions(context)
                                                    .ifEmpty { visualMediaPermissions() }
                                            )
                                        }
                                        .padding(horizontal = 18.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }

                    loading -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            androidx.compose.material3.CircularProgressIndicator(
                                color = WaBrandGreen,
                                strokeWidth = 2.dp
                            )
                        }
                    }

                    visibleMedia.isEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = "No photos or videos found",
                                color = textColor.copy(alpha = 0.7f)
                            )
                        }
                    }

                    else -> {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(4),
                            contentPadding = PaddingValues(0.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            items(visibleMedia, key = { it.uri.toString() }) { item ->
                                val index = selected.indexOfFirst { it.uri == item.uri }
                                Box(
                                    modifier = Modifier
                                        .aspectRatio(1f)
                                        .clickable {
                                            if (index >= 0) {
                                                selected.removeAt(index)
                                            } else if (selected.size < MAX_GALLERY_PICKS) {
                                                selected.add(item)
                                            } else {
                                                Toast.makeText(
                                                    context,
                                                    "Can't select more than $MAX_GALLERY_PICKS items.",
                                                    Toast.LENGTH_SHORT
                                                ).show()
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
                                    if (index >= 0) {
                                        Box(
                                            modifier = Modifier
                                                .matchParentSize()
                                                .background(Color.Black.copy(alpha = 0.38f))
                                        )
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(5.dp)
                                                .size(26.dp)
                                                .clip(CircleShape)
                                                .background(WaBrandGreen),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = (index + 1).toString(),
                                                color = Color(0xFF0B141A),
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (selected.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (dark) Color(0xFF0B141A) else Color.White)
                            .navigationBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Selected-item thumbnail with the white pencil edit action.
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onEdit(selected.toList(), caption.trim(), hd)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            GalleryThumb(
                                media = selected.first(),
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .background(Color.Black.copy(alpha = 0.28f))
                            )
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = "Edit",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }

                        Spacer(Modifier.width(8.dp))

                        // WhatsApp's rounded "Add a caption…" pill.
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(fieldColor)
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            BasicTextField(
                                value = caption,
                                onValueChange = { caption = it },
                                textStyle = TextStyle(
                                    color = textColor,
                                    fontSize = 16.sp,
                                    lineHeight = 21.sp
                                ),
                                cursorBrush = SolidColor(WaBrandGreen),
                                maxLines = 3,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                                decorationBox = { innerTextField ->
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        if (caption.isEmpty()) {
                                            Text(
                                                text = "Add a caption…",
                                                color = placeholderColor,
                                                fontSize = 16.sp,
                                                maxLines = 1
                                            )
                                        }
                                        innerTextField()
                                    }
                                }
                            )
                        }

                        Spacer(Modifier.width(8.dp))

                        // Green circular send button with the selection-count badge.
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .semantics {
                                    contentDescription = if (selected.size == 1) {
                                        "Send 1 media item"
                                    } else {
                                        "Send ${selected.size} media items"
                                    }
                                }
                        ) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(WaBrandGreen)
                                    .clickable {
                                        val picks = selected.toList()
                                        val cap = caption.trim()
                                        val useHd = hd
                                        selected.clear()
                                        onSend(picks, cap, useHd)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Send,
                                    contentDescription = null,
                                    tint = Color(0xFF0B141A),
                                    modifier = Modifier.size(25.dp)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(23.dp)
                                    .clip(CircleShape)
                                    .background(Color.White),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = selected.size.toString(),
                                    color = Color(0xFF0B141A),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            // WhatsApp's folder sheet: a rounded bottom sheet over the dimmed
            // gallery with every MediaStore bucket, an active green check,
            // "More apps" and a "See more" system photo-picker escape hatch.
            if (folderMenuOpen) {
                val sheetColor = if (dark) Color(0xFF1F272B) else Color.White
                val sheetScrim = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.45f))
                        .clickable(
                            interactionSource = sheetScrim,
                            indication = null,
                            onClick = { folderMenuOpen = false }
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .fillMaxHeight(0.72f)
                            .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                            .background(sheetColor)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {}
                            )
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 38.dp, height = 4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(textColor.copy(alpha = 0.35f))
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(64.dp)
                                .padding(horizontal = 4.dp)
                        ) {
                            IconButton(
                                onClick = { folderMenuOpen = false },
                                modifier = Modifier.align(Alignment.CenterStart)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Close folders",
                                    tint = textColor
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = currentFolder?.name ?: "Recents",
                                    color = textColor,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.width(2.dp))
                                Icon(
                                    imageVector = Icons.Filled.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = textColor,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .padding(end = 8.dp)
                            ) {
                                GalleryHdChip(
                                    hd = hd,
                                    textColor = textColor,
                                    onToggle = { hd = !hd }
                                )
                            }
                        }
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .navigationBarsPadding(),
                            contentPadding = PaddingValues(bottom = 12.dp)
                        ) {
                            listItems(folders, key = { it.id }) { folder ->
                                val active = !folder.isSystemPicker && folder.id == (currentFolder?.id ?: "recents")
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (folder.isSystemPicker) {
                                                openSystemPicker()
                                            } else {
                                                selectedFolderId = folder.id
                                                folderMenuOpen = false
                                            }
                                        }
                                        .padding(horizontal = 20.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(52.dp)
                                            .clip(RoundedCornerShape(12.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        when (folder.icon) {
                                            GalleryFolderIcon.MoreApps -> Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(Color(0xFF4C9AFF)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Folder,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(28.dp)
                                                )
                                            }
                                            GalleryFolderIcon.SeeMore -> Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(if (dark) Color(0xFF2A3338) else Color(0xFFE9EDEF)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.PhotoLibrary,
                                                    contentDescription = null,
                                                    tint = if (dark) Color.White else Color(0xFF54656F),
                                                    modifier = Modifier.size(27.dp)
                                                )
                                            }
                                            GalleryFolderIcon.None -> {
                                                val thumb = folder.thumb
                                                if (thumb != null) {
                                                    GalleryThumb(
                                                        media = thumb,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                    if (thumb.isVideo) {
                                                        GalleryVideoBadge(
                                                            durationMs = thumb.durationMs,
                                                            fontSize = 8,
                                                            modifier = Modifier
                                                                .align(Alignment.BottomStart)
                                                                .padding(3.dp)
                                                        )
                                                    }
                                                } else {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .background(fieldColor),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Filled.Folder,
                                                            contentDescription = null,
                                                            tint = textColor.copy(alpha = 0.6f),
                                                            modifier = Modifier.size(26.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    Spacer(Modifier.width(18.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = folder.name,
                                            color = textColor,
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                        )
                                        if (folder.subtitle.isNotBlank()) {
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = folder.subtitle,
                                                color = textColor.copy(alpha = 0.62f),
                                                fontSize = 14.sp,
                                                maxLines = 1,
                                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    if (active) {
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = "Selected folder",
                                            tint = WaBrandGreen,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    } else if (folder.id == "more_apps") {
                                        Icon(
                                            imageVector = Icons.Filled.KeyboardArrowRight,
                                            contentDescription = null,
                                            tint = textColor.copy(alpha = 0.55f),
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
    }
}

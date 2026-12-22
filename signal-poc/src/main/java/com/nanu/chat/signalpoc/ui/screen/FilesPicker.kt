package com.nanu.chat.signalpoc.ui.screen

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.nanu.chat.signalpoc.ui.theme.LocalNanuPalette
import com.nanu.chat.signalpoc.ui.theme.WaBrandGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One shared-storage file shown in the WhatsApp-style Files recents list. */
data class DeviceFile(
    val id: Long,
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val dateAdded: Long,
    val mime: String
)

/** True when the app may read non-media files from shared storage. */
private fun canReadSharedFiles(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return true
    return ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.READ_EXTERNAL_STORAGE
    ) == PackageManager.PERMISSION_GRANTED
}

/** Reads every file MediaStore exposes, newest first. */
fun loadRecentFiles(context: Context, limit: Int = 500): List<DeviceFile> {
    val result = ArrayList<DeviceFile>()
    val collection = MediaStore.Files.getContentUri("external")
    val projection = arrayOf(
        MediaStore.Files.FileColumns._ID,
        MediaStore.Files.FileColumns.DISPLAY_NAME,
        MediaStore.Files.FileColumns.SIZE,
        MediaStore.Files.FileColumns.DATE_ADDED,
        MediaStore.Files.FileColumns.MIME_TYPE
    )
    runCatching {
        context.contentResolver.query(
            collection,
            projection,
            "${MediaStore.Files.FileColumns.SIZE} > 0",
            null,
            "${MediaStore.Files.FileColumns.DATE_ADDED} DESC"
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
            val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
            val sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
            val dateColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_ADDED)
            val mimeColumn = cursor.getColumnIndex(MediaStore.Files.FileColumns.MIME_TYPE)
            while (cursor.moveToNext() && result.size < limit) {
                val name = cursor.getString(nameColumn)?.takeIf { it.isNotBlank() } ?: continue
                if (name.startsWith(".")) continue
                val id = cursor.getLong(idColumn)
                result += DeviceFile(
                    id = id,
                    uri = ContentUris.withAppendedId(collection, id),
                    name = name,
                    sizeBytes = cursor.getLong(sizeColumn).coerceAtLeast(0L),
                    dateAdded = cursor.getLong(dateColumn),
                    mime = if (mimeColumn >= 0) cursor.getString(mimeColumn).orEmpty() else ""
                )
            }
        }
    }
    return result
}

private fun formatFileSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.0f kB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) {
        return if (mb < 10.0) String.format(Locale.US, "%.1f MB", mb)
        else String.format(Locale.US, "%.0f MB", mb)
    }
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f GB", gb)
}

private fun formatFileDate(epochSeconds: Long): String {
    if (epochSeconds <= 0L) return ""
    val date = Date(epochSeconds * 1000L)
    val now = Date()
    val dayFormat = SimpleDateFormat("yyyyMMdd", Locale.US)
    val today = dayFormat.format(now)
    val day = dayFormat.format(date)
    val calendar = java.util.Calendar.getInstance()
    calendar.time = now
    calendar.add(java.util.Calendar.DAY_OF_YEAR, -1)
    val yesterday = dayFormat.format(calendar.time)
    return when (day) {
        today -> "Today"
        yesterday -> "Yesterday"
        else -> SimpleDateFormat("dd/MM/yyyy", Locale.US).format(date)
    }
}

private fun fileExtension(name: String, mime: String): String {
    val ext = name.substringAfterLast('.', "").uppercase(Locale.US)
    if (ext.isNotEmpty() && ext.length <= 4 && ext.all { it.isLetterOrDigit() }) return ext
    return when {
        mime.startsWith("image/") -> "IMG"
        mime.startsWith("video/") -> "VID"
        mime.startsWith("audio/") -> "AUD"
        mime == "application/pdf" -> "PDF"
        else -> "FILE"
    }
}

/** Grey WhatsApp-style folded document glyph with the file extension. */
@Composable
private fun FileTypeIcon(
    extension: String,
    modifier: Modifier = Modifier
) {
    val fill = Color(0xFF8696A0)
    Box(modifier = modifier.size(width = 38.dp, height = 46.dp)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val fold = w * 0.32f
            val path = Path().apply {
                moveTo(w * 0.10f, 0f)
                lineTo(w * 0.68f, 0f)
                lineTo(w, fold)
                lineTo(w, h)
                lineTo(w * 0.10f, h)
                close()
            }
            drawPath(path, color = fill)
            val foldPath = Path().apply {
                moveTo(w * 0.68f, 0f)
                lineTo(w * 0.68f, fold)
                lineTo(w, fold)
                close()
            }
            drawPath(foldPath, color = Color.White.copy(alpha = 0.35f))
        }
        Text(
            text = extension.take(4),
            color = Color.White,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 7.dp)
        )
    }
}

/**
 * WhatsApp's Files screen: quick actions for documents, gallery, document
 * scanning and audio, followed by the whole device file list. "Browse
 * documents" opens Android's system file browser for every folder/root.
 */
@Composable
fun FilesPickerDialog(
    onDismiss: () -> Unit,
    onSendDocument: (Uri) -> Unit,
    onChooseGallery: () -> Unit,
    onScanDocument: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalNanuPalette.current
    val dark = palette.isDark
    val background = if (dark) Color(0xFF0B141A) else Color.White
    val textColor = if (dark) Color.White else palette.textPrimary
    val muted = if (dark) Color(0xFF8696A0) else Color(0xFF667781)
    val divider = if (dark) Color(0xFF1F2C33) else Color(0xFFE9EDEF)
    val actionGreen = if (dark) Color(0xFF21C063) else WaBrandGreen

    var files by remember { mutableStateOf<List<DeviceFile>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var searchOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var newestFirst by remember { mutableStateOf(true) }
    var granted by remember { mutableStateOf(canReadSharedFiles(context)) }
    var permissionTick by remember { mutableStateOf(0) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        granted = canReadSharedFiles(context)
        permissionTick += 1
    }

    val documentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onSendDocument(uri)
    }

    val audioLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onSendDocument(uri)
    }

    LaunchedEffect(Unit) {
        // Android 13+ MediaStore hides videos from Files unless READ_MEDIA_VIDEO
        // is granted, and partial photo-only access still hides them.
        val missing = missingVisualMediaPermissions(context)
        if (missing.isNotEmpty()) permissionLauncher.launch(missing)
    }

    LaunchedEffect(granted, permissionTick) {
        loading = true
        files = withContext(Dispatchers.IO) { loadRecentFiles(context) }
        loading = false
    }

    val visibleFiles = remember(files, query, newestFirst) {
        val filtered = if (query.isBlank()) {
            files
        } else {
            files.filter { it.name.contains(query.trim(), ignoreCase = true) }
        }
        if (newestFirst) filtered else filtered.sortedBy { it.name.lowercase(Locale.ROOT) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(background)
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(64.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = textColor
                    )
                }
                if (searchOpen) {
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = textColor,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        cursorBrush = SolidColor(actionGreen),
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp),
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (query.isEmpty()) {
                                    Text(
                                        text = "Search files",
                                        color = muted,
                                        fontSize = 18.sp
                                    )
                                }
                                inner()
                            }
                        }
                    )
                    IconButton(onClick = {
                        if (query.isNotEmpty()) query = "" else searchOpen = false
                    }) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close search",
                            tint = textColor
                        )
                    }
                } else {
                    Text(
                        text = "Files",
                        color = textColor,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 8.dp)
                    )
                    IconButton(onClick = { searchOpen = true }) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = "Search files",
                            tint = textColor
                        )
                    }
                }
                IconButton(onClick = { newestFirst = !newestFirst }) {
                    Icon(
                        imageVector = Icons.Filled.SwapVert,
                        contentDescription = if (newestFirst) "Sort by date" else "Sort by name",
                        tint = textColor
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 20.dp)
            ) {
                item(key = "browse_documents") {
                    FileActionRow(
                        icon = Icons.Filled.Description,
                        tint = actionGreen,
                        title = "Browse documents",
                        subtitle = "Select files up to 5 GB in size",
                        textColor = textColor,
                        subtitleColor = muted,
                        onClick = { documentLauncher.launch(arrayOf("*/*")) }
                    )
                }
                item(key = "choose_gallery") {
                    FileActionRow(
                        icon = Icons.Filled.PhotoLibrary,
                        tint = actionGreen,
                        title = "Choose from gallery",
                        subtitle = "Select original quality photos or videos",
                        textColor = textColor,
                        subtitleColor = muted,
                        onClick = onChooseGallery
                    )
                }
                item(key = "scan_document") {
                    FileActionRow(
                        icon = Icons.Filled.DocumentScanner,
                        tint = actionGreen,
                        title = "Scan document",
                        subtitle = "Take photos of a document",
                        textColor = textColor,
                        subtitleColor = muted,
                        onClick = onScanDocument
                    )
                }
                item(key = "browse_audio") {
                    FileActionRow(
                        icon = Icons.Filled.AudioFile,
                        tint = actionGreen,
                        title = "Browse audio",
                        subtitle = "Select audio or music files",
                        textColor = textColor,
                        subtitleColor = muted,
                        onClick = { audioLauncher.launch(arrayOf("audio/*")) }
                    )
                }
                item(key = "recents_header") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                                .height(1.dp)
                                .background(divider)
                        )
                        Text(
                            text = "Recents",
                            color = muted,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 8.dp)
                        )
                    }
                }
                if (loading) {
                    item(key = "loading") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            androidx.compose.material3.CircularProgressIndicator(
                                color = actionGreen,
                                strokeWidth = 2.dp
                            )
                        }
                    }
                } else if (visibleFiles.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            text = if (query.isBlank()) {
                                "No files found. Use Browse documents to open all folders."
                            } else {
                                "No matching files"
                            },
                            color = muted,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp)
                        )
                    }
                } else {
                    items(visibleFiles, key = { "${it.id}:${it.name}" }) { file ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSendDocument(file.uri) }
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FileTypeIcon(extension = fileExtension(file.name, file.mime))
                            Spacer(Modifier.width(16.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = file.name,
                                    color = textColor,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(3.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = formatFileSize(file.sizeBytes),
                                        color = muted,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        text = formatFileDate(file.dateAdded),
                                        color = muted,
                                        fontSize = 14.sp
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

@Composable
private fun FileActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    textColor: Color,
    subtitleColor: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(28.dp)
        )
        Spacer(Modifier.width(22.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = textColor,
                fontSize = 18.sp,
                fontWeight = FontWeight.Normal
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = subtitleColor,
                fontSize = 14.sp,
                lineHeight = 19.sp
            )
        }
    }
}

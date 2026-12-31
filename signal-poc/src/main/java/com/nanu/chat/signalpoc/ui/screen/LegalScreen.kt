package com.nanu.chat.signalpoc.ui.screen

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nanu.chat.signalpoc.BuildConfig
import com.nanu.chat.signalpoc.ui.theme.LocalNanuPalette
import com.nanu.chat.signalpoc.ui.theme.MistMuted
import com.nanu.chat.signalpoc.ui.theme.WaLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Repository URL exposed as the AGPL Corresponding Source location. */
private const val SOURCE_URL = "https://github.com/taiyabj-creator/NanuChat-signal-poc"
private const val SOURCE_LABEL = "github.com/taiyabj-creator/NanuChat-signal-poc"

private data class LegalDocument(
    val title: String,
    val subtitle: String,
    val assetPath: String
)

private val LEGAL_DOCUMENTS = listOf(
    LegalDocument(
        title = "GNU AGPL v3 license",
        subtitle = "Complete license text for this application (AGPL-3.0-only)",
        assetPath = "legal/LICENSE.txt"
    ),
    LegalDocument(
        title = "Third-party notices",
        subtitle = "All bundled libraries, license texts and component attributions",
        assetPath = "legal/THIRD_PARTY_NOTICES.md"
    ),
    LegalDocument(
        title = "libsignal acknowledgments",
        subtitle = "Complete original acknowledgments bundled from libsignal-android 0.86.5",
        assetPath = "acknowledgments/libsignal.md"
    ),
    LegalDocument(
        title = "Terms of use",
        subtitle = "AGPL-compatible AS-IS disclaimer and user responsibility",
        assetPath = "legal/TERMS.md"
    ),
    LegalDocument(
        title = "Copyright and modification notice",
        subtitle = "NanuChat copyright, modification statement and source link",
        assetPath = "legal/NOTICE.txt"
    )
)

/**
 * Settings -> About -> Open-source licenses.
 *
 * Shows the AGPL-3.0-only notice, copyright and modification statement, public
 * source link, SQLCipher Community Edition attribution and rows that open the
 * complete bundled legal documents (including the original libsignal
 * acknowledgments packaged from the AAR).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LegalScreen(onBack: () -> Unit) {
    var selected by remember { mutableStateOf<LegalDocument?>(null) }
    val document = selected
    BackHandler(enabled = true) {
        if (document != null) selected = null else onBack()
    }

    val title = document?.title ?: "Open-source licenses"
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 2.dp)
            ) {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = { if (document != null) selected = null else onBack() }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = MistMuted
                            )
                        }
                    },
                    title = {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge.copy(fontSize = 21.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface,
                        navigationIconContentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier.padding(top = 0.dp)
                )
            }
        }
    ) { padding ->
        if (document != null) {
            DocumentViewer(
                document = document,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            )
        } else {
            LegalOverview(
                onOpenDocument = { selected = it },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            )
        }
    }
}

@Composable
private fun LegalOverview(
    onOpenDocument: (LegalDocument) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val dark = LocalNanuPalette.current.isDark
    val linkColor = WaLink
    val openSource: () -> Unit = {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SOURCE_URL)))
        }
    }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        LegalCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Text(
                    text = "NanuChat Android Client",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Copyright (c) 2026 AHM Taiyab Jamal",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MistMuted
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "This program is free software licensed under the GNU Affero " +
                        "General Public License, version 3 only (AGPL-3.0-only). It is a " +
                        "modified application developed by AHM Taiyab Jamal (last modified " +
                        "31 December 2026); version ${BuildConfig.VERSION_NAME} " +
                        "(${BuildConfig.FLAVOR}).",
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 19.sp),
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Corresponding Source for this release is available at:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MistMuted
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = SOURCE_LABEL,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Medium
                    ),
                    color = linkColor,
                    modifier = Modifier.clickable(onClick = openSource)
                )
            }
        }

        LegalCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Text(
                    text = "Third-party components",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "libsignal-android / libsignal-client 0.86.5 — Copyright Signal " +
                        "Messenger, LLC, licensed under AGPL-3.0-only. Signal Android emoji " +
                        "artwork is also AGPL-3.0-only. NanuChat claims no ownership over " +
                        "Signal components and preserves their notices.",
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 19.sp),
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "SQLCipher Community Edition — net.zetetic:android-database-sqlcipher " +
                        "4.5.4, Copyright (c) Zetetic LLC, licensed under the BSD 3-Clause " +
                        "License. SQLite is in the public domain.",
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 19.sp),
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        }

        Text(
            text = "Legal documents",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
            color = if (dark) Color.White.copy(alpha = 0.72f) else Color(0xFF33424C).copy(alpha = 0.88f),
            modifier = Modifier.padding(start = 12.dp, top = 4.dp)
        )

        LegalCard {
            Column(modifier = Modifier.fillMaxWidth()) {
                LEGAL_DOCUMENTS.forEachIndexed { index, doc ->
                    LegalDocRow(doc = doc, onClick = { onOpenDocument(doc) })
                    if (index != LEGAL_DOCUMENTS.lastIndex) LegalRowDivider()
                }
            }
        }

        Text(
            text = "The complete third-party notices, license texts and libsignal " +
                "acknowledgments are bundled in the app and available offline above.",
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
            color = MistMuted,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
        )
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun LegalCard(content: @Composable () -> Unit) {
    val dark = LocalNanuPalette.current.isDark
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 0.dp)
    ) {
        androidx.compose.material3.Surface(
            shape = shape,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(
                1.dp,
                if (dark) Color.White.copy(alpha = 0.10f) else Color(0xFF0B1A22).copy(alpha = 0.08f)
            ),
            tonalElevation = if (dark) 1.dp else 0.dp
        ) {
            content()
        }
    }
}

@Composable
private fun LegalDocRow(doc: LegalDocument, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = when {
                doc.assetPath.contains("LICENSE") -> Icons.Filled.Lock
                else -> Icons.Filled.Description
            },
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = doc.title,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium
                ),
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = doc.subtitle,
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                color = MistMuted
            )
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MistMuted,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun LegalRowDivider() {
    val dark = LocalNanuPalette.current.isDark
    HorizontalDivider(
        modifier = Modifier.padding(start = 50.dp, end = 14.dp),
        color = if (dark) Color.White.copy(alpha = 0.10f) else Color(0xFF0B1A22).copy(alpha = 0.08f)
    )
}

@Composable
private fun DocumentViewer(document: LegalDocument, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var text by remember(document.assetPath) { mutableStateOf<String?>(null) }
    var error by remember(document.assetPath) { mutableStateOf<String?>(null) }

    LaunchedEffect(document.assetPath) {
        runCatching {
            withContext(Dispatchers.IO) {
                context.assets.open(document.assetPath).bufferedReader().use { it.readText() }
            }
        }.onSuccess { loaded ->
            text = loaded
        }.onFailure { failure ->
            error = failure.message ?: "Unable to read ${document.assetPath}"
        }
    }

    when {
        error != null -> {
            Box(modifier = modifier.padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = "Unable to load this document.\n${error}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MistMuted
                )
            }
        }
        text == null -> {
            Box(modifier = modifier, contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        else -> {
            val lines = remember(text) { text.orEmpty().split('\n') }
            LazyColumn(
                modifier = modifier,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
            ) {
                item(key = "__doc_header") {
                    Text(
                        text = document.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MistMuted,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                }
                itemsIndexed(lines) { _, line ->
                    Text(
                        text = if (line.isEmpty()) " " else line,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        ),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                item(key = "__doc_footer") { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

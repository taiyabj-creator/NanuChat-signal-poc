package com.nanu.chat.signalpoc.ui.signal.emoji

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.nanu.chat.signalpoc.BuildConfig
import com.nanu.chat.signalpoc.ui.theme.Mint
import com.nanu.chat.signalpoc.ui.theme.MistMuted
import com.nanu.chat.signalpoc.ui.util.NanuImageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** One GIF returned by the provider. */
data class GifItem(
    val id: String,
    val title: String,
    /** Small animated image used in the picker grid. */
    val previewUrl: String,
    /** The bytes actually sent to the chat. */
    val sendUrl: String,
    val width: Int,
    val height: Int
)

/**
 * Minimal Giphy client. Uses the public REST API directly (no SDK) so the
 * picker stays dependency-light: trending for an empty query, search otherwise.
 */
object GiphyClient {

    private const val BASE = "https://api.giphy.com/v1/gifs"
    private const val RATING = "pg-13"

    /**
     * Uploads are capped by the reverse proxy in front of the server (1 MiB by
     * default), so the picker only offers renditions that fit comfortably.
     * Giphy reports the byte size of every rendition, which lets us choose the
     * best-looking one that still uploads.
     */
    private const val MAX_SEND_BYTES = 700_000L

    /** Preferred renditions, best quality first. */
    private val SEND_ORDER = listOf(
        "downsized",
        "fixed_height",
        "downsized_medium",
        "fixed_width",
        "downsized_small",
        "fixed_height_small",
        "fixed_width_small"
    )

    suspend fun trending(apiKey: String, limit: Int = 30): List<GifItem> =
        fetch("$BASE/trending?api_key=$apiKey&limit=$limit&rating=$RATING")

    suspend fun search(apiKey: String, query: String, limit: Int = 30): List<GifItem> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        return fetch("$BASE/search?api_key=$apiKey&q=$encoded&limit=$limit&rating=$RATING")
    }

    private suspend fun fetch(url: String): List<GifItem> = withContext(Dispatchers.IO) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            requestMethod = "GET"
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("Giphy returned HTTP $code")
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            parse(body)
        } finally {
            connection.disconnect()
        }
    }

    private fun parse(body: String): List<GifItem> {
        val data = JSONObject(body).optJSONArray("data") ?: return emptyList()
        return buildList {
            for (index in 0 until data.length()) {
                val item = data.optJSONObject(index) ?: continue
                val images = item.optJSONObject("images") ?: continue

                // Prefer a small animated WebP for the grid: it decodes fast and
                // keeps the picker smooth while scrolling.
                val preview = sequenceOf(
                    images.optJSONObject("fixed_width_downsampled")?.optString("webp"),
                    images.optJSONObject("preview_webp")?.optString("webp"),
                    images.optJSONObject("fixed_width")?.optString("webp"),
                    images.optJSONObject("fixed_width_downsampled")?.optString("url")
                ).firstOrNull { !it.isNullOrBlank() } ?: continue

                // Pick the best rendition that still fits under the upload cap.
                val send = pickSendRendition(images) ?: continue

                add(
                    GifItem(
                        id = item.optString("id"),
                        title = item.optString("title"),
                        previewUrl = preview,
                        sendUrl = send.url,
                        width = send.width,
                        height = send.height
                    )
                )
            }
        }
    }

    /** A concrete Giphy rendition with its reported size. */
    private data class Rendition(val url: String, val bytes: Long, val width: Int, val height: Int)

    /**
     * Returns the best rendition that fits the upload cap, falling back to the
     * smallest one available when every rendition is oversized.
     */
    private fun pickSendRendition(images: JSONObject): Rendition? {
        val candidates = SEND_ORDER.mapNotNull { key ->
            val obj = images.optJSONObject(key) ?: return@mapNotNull null
            val url = obj.optString("url")
            if (url.isBlank()) return@mapNotNull null
            Rendition(
                url = url,
                bytes = obj.optLong("size", 0L),
                width = obj.optInt("width", 0),
                height = obj.optInt("height", 0)
            )
        }
        if (candidates.isEmpty()) return null
        return candidates.firstOrNull { it.bytes in 1..MAX_SEND_BYTES }
            ?: candidates.minByOrNull { if (it.bytes > 0) it.bytes else Long.MAX_VALUE }
    }
}

/**
 * The GIF tab: a two-column grid of animated previews driven by [query], which
 * the emoji tray's own search field owns (WhatsApp reuses the same field for
 * GIPHY search, so there is no second search bar here). Tapping a GIF hands the
 * send URL back to the chat screen, which downloads and uploads it through the
 * normal encrypted attachment path.
 */
@Composable
fun GifPanel(
    query: String,
    onSend: (GifItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val apiKey = BuildConfig.GIPHY_API_KEY
    if (apiKey.isBlank()) {
        EmptyPanel("Add a Giphy API key to enable GIF search")
        return
    }

    val context = LocalContext.current
    val loader = remember(context) { NanuImageLoader.get(context) }

    var items by remember { mutableStateOf<List<GifItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(query, attempt) {
        loading = true
        error = null
        if (query.isNotBlank()) delay(350) // debounce while typing
        runCatching {
            if (query.isBlank()) GiphyClient.trending(apiKey) else GiphyClient.search(apiKey, query)
        }.onSuccess {
            items = it
            loading = false
        }.onFailure {
            error = it.message ?: "Could not reach Giphy"
            loading = false
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                loading -> CircularProgressIndicator(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(26.dp),
                    color = Mint,
                    strokeWidth = 2.dp
                )

                error != null -> Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = error.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MistMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                    TextButton(onClick = { attempt++ }) {
                        Text("Try again", color = Mint)
                    }
                }

                items.isEmpty() -> EmptyPanel("No GIFs found")

                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(items, key = { it.id }) { item ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(112.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { onSend(item) }
                        ) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(item.previewUrl)
                                    .crossfade(true)
                                    .build(),
                                imageLoader = loader,
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(6.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.55f))
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = "GIF",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = androidx.compose.ui.graphics.Color.White
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

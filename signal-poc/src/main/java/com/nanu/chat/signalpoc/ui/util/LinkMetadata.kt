package com.nanu.chat.signalpoc.ui.util

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/**
 * OpenGraph lookup for link previews.
 *
 * The client fetches the page directly (the server never sees the URL, which
 * would leak message content). Only the first ~200 KB are read, redirects are
 * followed, and every failure degrades to plain text: a preview is a nicety,
 * never a reason for a message to look broken.
 */
object LinkMetadata {

    data class Preview(
        val url: String,
        val title: String?,
        val description: String?,
        val siteName: String?,
        val imageUrl: String?
    ) {
        /** Shown above the title, like WhatsApp's uppercase domain line. */
        val domain: String
            get() = runCatching { Uri.parse(url).host?.removePrefix("www.") }.getOrNull()
                .orEmpty()
                .ifBlank { url }
    }

    private const val CACHE_TTL_MS = 15 * 60 * 1000L
    private const val MAX_HTML_CHARS = 200_000
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/120.0 Mobile Safari/537.36"

    private data class Entry(val preview: Preview?, val fetchedAt: Long)

    private val cache = ConcurrentHashMap<String, Entry>()

    private val URL_REGEX = Regex(
        """https?://[^\s<>"'"]+""",
        RegexOption.IGNORE_CASE
    )

    /** First http(s) URL in a message body, trimmed of trailing punctuation. */
    fun firstUrl(text: String): String? {
        val raw = URL_REGEX.find(text)?.value ?: return null
        val cleaned = raw.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '}', '"', '\'')
        return cleaned.takeIf { it.length > "https://".length }
    }

    /** Cached metadata, fetched on first use. */
    suspend fun fetch(url: String): Preview? {
        val now = System.currentTimeMillis()
        cache[url]?.let { entry ->
            if (now - entry.fetchedAt < CACHE_TTL_MS) return entry.preview
        }
        val preview = withContext(Dispatchers.IO) { download(url) }
        cache[url] = Entry(preview, now)
        return preview
    }

    private fun download(url: String): Preview? = runCatching {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6_000
            readTimeout = 6_000
            instanceFollowRedirects = true
            requestMethod = "GET"
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "text/html,application/xhtml+xml")
        }
        connection.inputStream.use { stream ->
            val builder = StringBuilder()
            stream.bufferedReader().use { reader ->
                val buffer = CharArray(8 * 1024)
                var read = reader.read(buffer)
                while (read > 0 && builder.length < MAX_HTML_CHARS) {
                    builder.append(buffer, 0, read)
                    read = reader.read(buffer)
                }
            }
            parse(url, builder.toString())
        }
    }.getOrNull()

    private fun parse(url: String, html: String): Preview? {
        val meta = mutableMapOf<String, String>()
        META_TAG.findAll(html).forEach { match ->
            val attrs = attributeMap(match.value)
            val key = attrs["property"] ?: attrs["name"] ?: return@forEach
            val content = attrs["content"] ?: return@forEach
            meta.putIfAbsent(key.lowercase(), content)
        }
        val title = meta["og:title"]
            ?: meta["twitter:title"]
            ?: TITLE_TAG.find(html)?.groupValues?.getOrNull(1)?.let(::decodeEntities)
        val description = meta["og:description"] ?: meta["twitter:description"]
        val image = meta["og:image"] ?: meta["og:image:url"] ?: meta["twitter:image"]
        val site = meta["og:site_name"]

        val cleanedTitle = title?.trim()?.takeIf { it.isNotEmpty() }
        val cleanedDescription = description?.trim()?.takeIf { it.isNotEmpty() }
        // Nothing worth a card: the URL stays as plain text.
        if (cleanedTitle == null && cleanedDescription == null && image == null) return null

        return Preview(
            url = url,
            title = cleanedTitle?.let(::decodeEntities),
            description = cleanedDescription?.let(::decodeEntities)?.take(240),
            siteName = site?.let(::decodeEntities),
            imageUrl = image?.let(::decodeEntities)?.let { absolute(url, it) }
        )
    }

    /** Absolute URL for a possibly relative og:image value. */
    private fun absolute(base: String, candidate: String): String? = runCatching {
        if (candidate.startsWith("http://") || candidate.startsWith("https://")) {
            candidate
        } else {
            val uri = Uri.parse(base)
            uri.buildUpon().path(candidate).build().toString()
        }
    }.getOrNull()

    private fun attributeMap(tag: String): Map<String, String> {
        val attrs = mutableMapOf<String, String>()
        ATTR_REGEX.findAll(tag).forEach { match ->
            val value = match.groupValues[2].ifEmpty { match.groupValues[3] }
            attrs[match.groupValues[1].lowercase()] = value
        }
        return attrs
    }

    private fun decodeEntities(value: String): String = value
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&#x27;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")

    private val META_TAG = Regex("""<meta\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val TITLE_TAG = Regex(
        """<title[^>]*>(.*?)</title>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val ATTR_REGEX = Regex(
        """([A-Za-z_:][-A-Za-z0-9_:.]*)\s*=\s*(?:"([^"]*)"|'([^']*)')"""
    )
}

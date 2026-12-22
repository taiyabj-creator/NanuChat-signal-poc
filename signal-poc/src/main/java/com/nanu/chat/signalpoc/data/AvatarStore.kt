package com.nanu.chat.signalpoc.data

import android.content.Context
import com.nanu.chat.signalpoc.net.ApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Disk cache for profile pictures.
 *
 * Avatars are small and change rarely, so each one is written to
 * `filesDir/avatars` and reused until the cache entry is a few hours old. The
 * screen reads the cached copy synchronously (no flash of initials on every
 * recomposition) and refreshes it in the background.
 */
class AvatarStore(
    context: Context,
    private val api: ApiClient,
    private val ownUserId: () -> Long
) {

    private val dir = File(context.filesDir, "avatars").apply { mkdirs() }

    /**
     * Incremented after the local user's picture changes so every visible
     * avatar reloads instead of showing the previous cached image.
     */
    val version = MutableStateFlow(0L)

    /** Synchronous cache read, safe to call from the composition. */
    fun cached(userId: Long): ByteArray? = readOrNull(fileFor(userId))

    /** Returns the cached image immediately and refreshes it when stale. */
    suspend fun load(userId: Long, force: Boolean = false): ByteArray? =
        withContext(Dispatchers.IO) {
            if (userId <= 0L) return@withContext null
            val file = fileFor(userId)
            val fresh = !force && file.exists() &&
                System.currentTimeMillis() - file.lastModified() < CACHE_TTL_MS
            if (fresh) return@withContext readOrNull(file)

            val downloaded = runCatching { api.fetchAvatar(userId) }.getOrNull()
            if (downloaded != null && downloaded.isNotEmpty()) {
                runCatching { file.writeBytes(downloaded) }
                downloaded
            } else {
                // Keep showing the last known picture when the refresh fails
                // (offline, server hiccup) instead of blanking the avatar.
                readOrNull(file)
            }
        }

    /** Uploads and caches the signed-in user's new picture. */
    suspend fun setOwn(bytes: ByteArray): Boolean = withContext(Dispatchers.IO) {
        val ok = runCatching {
            api.uploadAvatar(bytes)
            fileFor(ownUserId()).writeBytes(bytes)
        }.isSuccess
        if (ok) version.value += 1
        ok
    }

    /** Replaces the cached image after a restore without re-uploading it. */
    suspend fun cacheOwn(bytes: ByteArray) = withContext(Dispatchers.IO) {
        runCatching { fileFor(ownUserId()).writeBytes(bytes) }
        version.value += 1
    }

    private fun fileFor(userId: Long) = File(dir, "avatar_$userId.img")

    private fun readOrNull(file: File): ByteArray? =
        if (file.exists() && file.length() > 0) file.readBytes() else null

    private companion object {
        /** Six hours keeps a changed photo current without polling. */
        const val CACHE_TTL_MS = 6 * 60 * 60 * 1000L
    }
}

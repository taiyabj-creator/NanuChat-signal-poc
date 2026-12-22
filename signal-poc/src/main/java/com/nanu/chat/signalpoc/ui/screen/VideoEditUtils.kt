package com.nanu.chat.signalpoc.ui.screen

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Small, dependency-free MP4 editor used by the WhatsApp-style video preview.
 *
 * Trimming and muting are done by remuxing the original compressed tracks
 * through MediaExtractor + MediaMuxer, so they are fast, lossless and keep the
 * original codecs/quality. If a device rejects a clip, the caller leaves the
 * original untouched instead of corrupting the upload.
 */
internal object VideoFileEditor {
    private const val TAG = "VideoFileEditor"

    fun setRetrieverSource(retriever: MediaMetadataRetriever, context: Context, uri: Uri) {
        if (uri.scheme == "file" && uri.path != null) {
            retriever.setDataSource(uri.path)
        } else {
            retriever.setDataSource(context, uri)
        }
    }

    fun querySizeBytes(context: Context, uri: Uri): Long {
        if (uri.scheme == "file") {
            return uri.path?.let { File(it).length() }?.coerceAtLeast(0L) ?: 0L
        }
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (index >= 0 && !cursor.isNull(index)) {
                        return cursor.getLong(index).coerceAtLeast(0L)
                    }
                }
            }
        }
        return runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
        }.getOrNull()?.coerceAtLeast(0L) ?: 0L
    }

    /**
     * Returns a cache file with [startMs]..[endMs] trimmed and/or the audio
     * track removed, or null when the clip cannot be remuxed safely.
     */
    fun applyEdits(
        context: Context,
        input: Uri,
        startMs: Long,
        endMs: Long,
        muted: Boolean
    ): Uri? {
        val dir = File(context.cacheDir, "video_edits").apply { mkdirs() }
        val output = File(dir, "edited_${System.currentTimeMillis()}.mp4")
        val extractors = mutableListOf<MediaExtractor>()
        var muxer: MediaMuxer? = null
        try {
            val probe = MediaExtractor()
            probe.setDataSource(context, input, null)
            val tracks = mutableListOf<Triple<Int, MediaFormat, Boolean>>()
            var hasVideo = false
            for (index in 0 until probe.trackCount) {
                val format = probe.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/")) {
                    hasVideo = true
                    tracks += Triple(index, format, true)
                } else if (mime.startsWith("audio/") && !muted) {
                    tracks += Triple(index, format, false)
                }
            }
            probe.release()
            if (!hasVideo || tracks.isEmpty()) return null

            val startUs = startMs.coerceAtLeast(0L) * 1000L
            val endUs = if (endMs > 0L) endMs * 1000L else Long.MAX_VALUE
            val readers = tracks.map { (index, format, isVideo) ->
                val extractor = MediaExtractor()
                extractor.setDataSource(context, input, null)
                extractor.selectTrack(index)
                if (startUs > 0L) {
                    extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                }
                extractors += extractor
                TrackReader(extractor, format, isVideo)
            }
            readers.forEach { it.readNext() }
            val firstVideo = readers.firstOrNull { it.isVideo && it.hasSample } ?: return null
            // Start on the nearest keyframe WhatsApp-style; keep audio/video sync
            // by using that same timestamp for every track.
            val actualStartUs = firstVideo.sampleTimeUs.coerceAtLeast(0L)
            readers.forEach { reader ->
                if (actualStartUs > 0L) {
                    reader.extractor.seekTo(actualStartUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                }
                reader.readNext()
                while (reader.hasSample && !reader.isVideo && reader.sampleTimeUs < actualStartUs) {
                    reader.advance()
                }
            }
            val activeReaders = readers.filter { it.hasSample }
            if (activeReaders.none { it.isVideo }) return null

            val orientation = readRotation(context, input)
            muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            if (orientation != 0) muxer.setOrientationHint(orientation)
            val muxTrackIndices = activeReaders.map { muxer.addTrack(it.format) }
            muxer.start()

            val info = MediaCodec.BufferInfo()
            while (true) {
                var bestIndex = -1
                var bestTime = Long.MAX_VALUE
                for (i in activeReaders.indices) {
                    val reader = activeReaders[i]
                    if (!reader.hasSample) continue
                    if (reader.sampleTimeUs > endUs) continue
                    if (reader.sampleTimeUs < bestTime) {
                        bestTime = reader.sampleTimeUs
                        bestIndex = i
                    }
                }
                if (bestIndex < 0) break
                val reader = activeReaders[bestIndex]
                val ptsUs = (reader.sampleTimeUs - actualStartUs).coerceAtLeast(0L)
                info.set(0, reader.sampleSize, ptsUs, reader.sampleFlags)
                reader.buffer.position(0)
                reader.buffer.limit(reader.sampleSize)
                muxer.writeSampleData(muxTrackIndices[bestIndex], reader.buffer, info)
                reader.advance()
            }
            muxer.stop()
            muxer.release()
            muxer = null
            if (output.length() <= 0L) {
                output.delete()
                return null
            }
            return Uri.fromFile(output)
        } catch (t: Throwable) {
            Log.w(TAG, "Could not remux video", t)
            runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            output.delete()
            return null
        } finally {
            extractors.forEach { runCatching { it.release() } }
        }
    }

    /** Copies a clip into Movies/NanuChat using MediaStore (no permission on Q+). */
    fun saveToGallery(context: Context, uri: Uri): Boolean {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val name = "NanuChat_$stamp.mp4"
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, name)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/NanuChat")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val collection = MediaStore.Video.Media.getContentUri(
                    MediaStore.VOLUME_EXTERNAL_PRIMARY
                )
                val destination = resolver.insert(collection, values) ?: return false
                try {
                    resolver.openOutputStream(destination)?.use { out ->
                        resolver.openInputStream(uri)?.use { input ->
                            input.copyTo(out)
                        } ?: throw IOException("Cannot read video")
                    } ?: throw IOException("Cannot open gallery destination")
                    val done = ContentValues().apply {
                        put(MediaStore.Video.Media.IS_PENDING, 0)
                    }
                    resolver.update(destination, done, null, null)
                    true
                } catch (t: Throwable) {
                    runCatching { resolver.delete(destination, null, null) }
                    throw t
                }
            } else {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                    "NanuChat"
                ).apply { mkdirs() }
                val destination = File(dir, name)
                context.contentResolver.openInputStream(uri)?.use { input ->
                    destination.outputStream().use { out -> input.copyTo(out) }
                } ?: return false
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(destination.absolutePath),
                    arrayOf("video/mp4"),
                    null
                )
                true
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Could not save video to gallery", t)
            false
        }
    }

    private fun readRotation(context: Context, input: Uri): Int {
        val retriever = MediaMetadataRetriever()
        return try {
            setRetrieverSource(retriever, context, input)
            retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION
            )?.toIntOrNull() ?: 0
        } catch (_: Throwable) {
            0
        } finally {
            runCatching { retriever.release() }
        }
    }

    private class TrackReader(
        val extractor: MediaExtractor,
        val format: MediaFormat,
        val isVideo: Boolean
    ) {
        private val maxInput = runCatching {
            format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE)
        }.getOrDefault(0).coerceIn(0, 16 * 1024 * 1024)
        val buffer = java.nio.ByteBuffer.allocateDirect(
            maxOf(1024 * 1024, maxInput)
        )
        var hasSample = false
        var sampleSize = 0
        var sampleTimeUs = 0L
        var sampleFlags = 0

        fun readNext(): Boolean {
            buffer.clear()
            val size = extractor.readSampleData(buffer, 0)
            if (size < 0) {
                hasSample = false
                return false
            }
            sampleSize = size
            sampleTimeUs = extractor.sampleTime.coerceAtLeast(0L)
            sampleFlags = extractor.sampleFlags
            buffer.position(0)
            buffer.limit(size)
            hasSample = true
            return true
        }

        fun advance() {
            if (extractor.advance()) {
                readNext()
            } else {
                hasSample = false
            }
        }
    }
}

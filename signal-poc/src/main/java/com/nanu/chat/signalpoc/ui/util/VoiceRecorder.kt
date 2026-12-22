package com.nanu.chat.signalpoc.ui.util

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import java.io.File

/**
 * Captures a short voice note to a private cache file.
 *
 * The recorder writes AAC audio in an MP4 container, which every Android
 * MediaPlayer can play back and which is small enough to send as a regular
 * encrypted attachment. Nothing is uploaded from here: the caller reads the
 * finished file and hands the bytes to the repository, keeping all network and
 * crypto concerns in one place.
 */
class VoiceRecorder(private val context: Context) {

    private var recorder: MediaRecorder? = null
    private var target: File? = null
    private var startedAt = 0L

    val isRecording: Boolean get() = recorder != null

    /** @return true when capture started. */
    fun start(): Boolean {
        if (recorder != null) return false
        val file = File(context.cacheDir, "voice-${System.currentTimeMillis()}.m4a")
        val media = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        return try {
            media.setAudioSource(MediaRecorder.AudioSource.MIC)
            media.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            media.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            media.setAudioEncodingBitRate(64_000)
            media.setAudioSamplingRate(44_100)
            media.setOutputFile(file.absolutePath)
            media.prepare()
            media.start()
            recorder = media
            target = file
            startedAt = System.currentTimeMillis()
            true
        } catch (e: Exception) {
            Log.w(TAG, "voice start failed", e)
            runCatching { media.release() }
            file.delete()
            recorder = null
            target = null
            false
        }
    }

    data class Recording(val bytes: ByteArray, val durationMs: Long)

    /**
     * Stops capture and returns the finished audio, or null when the recorder
     * was not running or produced nothing usable (too short, device error).
     */
    fun stop(): Recording? {
        val media = recorder ?: return null
        val file = target
        recorder = null
        target = null
        val duration = System.currentTimeMillis() - startedAt

        try {
            media.stop()
        } catch (e: Exception) {
            // stop() throws when no frames were captured; treat as empty.
            Log.w(TAG, "voice stop failed", e)
            runCatching { media.release() }
            file?.delete()
            return null
        }
        runCatching { media.release() }

        if (file == null || !file.isFile) return null
        val bytes = runCatching { file.readBytes() }.getOrNull()
        file.delete()
        if (bytes == null || bytes.isEmpty() || duration < MIN_DURATION_MS) return null
        return Recording(bytes = bytes, durationMs = duration)
    }

    /** Aborts capture and deletes the partial file. */
    fun cancel() {
        val media = recorder ?: return
        recorder = null
        runCatching { media.stop() }
        runCatching { media.release() }
        target?.delete()
        target = null
    }

    private companion object {
        const val TAG = "VoiceRecorder"

        /** WhatsApp discards accidental taps shorter than this. */
        const val MIN_DURATION_MS = 800L
    }
}

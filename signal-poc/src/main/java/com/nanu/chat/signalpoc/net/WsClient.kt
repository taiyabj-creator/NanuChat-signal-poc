package com.nanu.chat.signalpoc.net

import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.min

/**
 * Reconnecting WebSocket client for real-time delivery.
 *
 * The server pushes `new_message`, `message_read`, `typing` and `error`
 * frames. Frames are delivered on OkHttp's reader thread, so callers must
 * hand work to their own executor.
 */
class WsClient(
    serverUrl: String,
    private val tokenProvider: () -> String?,
    private val listener: Listener,
    private val onUnauthorized: () -> Unit = {}
) {

    private companion object {
        const val TAG = "WsClient"
    }

    interface Listener {
        fun onOpen()
        fun onFrame(type: String, payload: JSONObject)
        fun onClosed()
    }

    private val url: String = buildUrl(serverUrl)
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var stopped = false

    @Volatile
    private var socket: WebSocket? = null

    @Volatile
    private var open = false

    /** True while the underlying socket is connected and usable. */
    fun isOpen(): Boolean = open

    private var attempts = 0

    fun start() {
        stopped = false
        connect()
    }

    fun stop() {
        stopped = true
        open = false
        socket?.close(1000, "client closing")
        socket = null
    }

    fun send(type: String, payload: JSONObject): Boolean {
        val frame = JSONObject()
            .put("type", type)
            .put("payload", payload)
            .put("message_id", java.util.UUID.randomUUID().toString())
        return socket?.send(frame.toString()) ?: false
    }

    private fun connect() {
        if (stopped) {
            return
        }
        // A production build starts with no server configured. Building a
        // relative URL would throw inside OkHttp on a background thread, so
        // bail out until the user sets one.
        if (!url.startsWith("ws://") && !url.startsWith("wss://")) {
            return
        }
        // Read the token on every attempt: the access token is rotated by the
        // REST client and a captured value goes stale after expiry.
        val token = tokenProvider() ?: return
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .build()

        socket = http.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                attempts = 0
                open = true
                listener.onOpen()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val frame = JSONObject(text)
                    val type = frame.optString("type")
                    val payload = frame.optJSONObject("payload") ?: JSONObject()
                    listener.onFrame(type, payload)
                } catch (ignored: Exception) {
                    // Malformed frames are dropped; the socket stays healthy.
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                open = false
                Log.w(TAG, "socket failure: ${t.message} (http=${response?.code})")
                listener.onClosed()
                if (response?.code == 401) {
                    onUnauthorized()
                }
                scheduleReconnect()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                open = false
                Log.i(TAG, "socket closed code=$code reason=$reason")
                listener.onClosed()
                scheduleReconnect()
            }
        })
    }

    private fun scheduleReconnect() {
        if (stopped) {
            return
        }
        attempts += 1
        val delayMs = min(15_000L, 1_000L * attempts)
        Thread {
            try {
                Thread.sleep(delayMs)
            } catch (interrupted: InterruptedException) {
                return@Thread
            }
            connect()
        }.start()
    }

    private fun buildUrl(serverUrl: String): String {
        val root = serverUrl
            .removeSuffix("/api/v1")
            .removeSuffix("/")
            .replaceFirst("https://", "wss://")
            .replaceFirst("http://", "ws://")
        return "$root/ws"
    }
}

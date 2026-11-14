package com.nanu.chat.signalpoc.net

import android.content.SharedPreferences
import android.util.Base64
import com.nanu.chat.signalpoc.BuildConfig
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

private fun JSONObject.toRequestBody(): okhttp3.RequestBody = this.toString().toRequestBody(JSON_MEDIA)

/** API failure carrying the server's machine-readable error code. */
class ApiException(val status: Int, val code: String, message: String) : IOException(message)

data class Me(val id: Long, val username: String)

data class Peer(
    val id: Long,
    val username: String,
    val online: Boolean = false,
    val lastSeenAt: Long? = null,
    val presenceVisible: Boolean = true
)

data class PublicKeyDto(
    val keyId: Int,
    val publicKey: String,
    val signature: String?
)

data class BundleDto(
    val registrationId: Int,
    val deviceId: Int,
    val identityKey: String,
    val signedPreKey: PublicKeyDto,
    val kyberPreKey: PublicKeyDto,
    val oneTimePreKey: PublicKeyDto?
)

data class SentMessage(val id: Long, val timestamp: Long)

data class MessageDto(
    val id: Long,
    val senderId: Long,
    val recipientId: Long,
    val ciphertext: String,
    val clientMessageId: String,
    val timestamp: Long,
    /** Non-null once the recipient acknowledged delivery. */
    val deliveredAt: Long? = null,
    /** Non-null once the reader has seen the message (recipient-side only). */
    val readAt: Long? = null,
    /** Server ID of the quoted message when this message is a reply. */
    val replyToId: Long? = null,
    /** Non-null once the sender deleted this message for everyone. */
    val deletedAt: Long? = null
)

data class MessagesPage(val messages: List<MessageDto>, val hasMore: Boolean)

data class MessageDeletion(val id: Long, val deletedAt: Long)

data class DeletionsPage(val deletions: List<MessageDeletion>, val now: Long)

/**
 * Thin JSON client for the NanuChat REST API.
 *
 * All calls are blocking and must run off the main thread. A 401 triggers one
 * refresh-token rotation and a single retry.
 */
class ApiClient(private val prefs: SharedPreferences) {

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .build()

    var baseUrl: String
        get() = prefs.getString(KEY_SERVER, DEFAULT_SERVER) ?: DEFAULT_SERVER
        set(value) {
            prefs.edit().putString(KEY_SERVER, normalize(value)).apply()
        }

    val accessToken: String?
        get() = prefs.getString(KEY_ACCESS_TOKEN, null)

    private val refreshToken: String?
        get() = prefs.getString(KEY_REFRESH_TOKEN, null)

    fun hasSession(): Boolean = !accessToken.isNullOrEmpty()

    // ---------------------------------------------------------------------
    // Auth
    // ---------------------------------------------------------------------

    fun login(username: String, password: String, deviceId: String, fcmToken: String = ""): Me {
        val body = JSONObject()
            .put("username", username)
            .put("password", password)
            .put("device_id", deviceId)
        if (fcmToken.isNotBlank()) {
            body.put("fcm_token", fcmToken)
        }

        val response = execute(
            Request.Builder().url(endpoint("/auth/login")).post(body.toRequestBody()),
            authenticated = false
        ) ?: throw ApiException(500, "SERVER_ERROR", "Empty login response")

        storeTokens(
            response.getString("access_token"),
            response.getString("refresh_token")
        )
        return me()
    }

    fun me(): Me {
        val json = execute(get("/users/me"), authenticated = true)
            ?: throw ApiException(500, "SERVER_ERROR", "Empty profile response")
        return Me(json.getLong("id"), json.getString("username"))
    }

    fun peers(): List<Peer> {
        val json = execute(get("/users"), authenticated = true) ?: return emptyList()
        val array = json.optJSONArray("users") ?: JSONArray()
        return (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            Peer(
                id = item.getLong("id"),
                username = item.getString("username"),
                online = item.optBoolean("online", false),
                lastSeenAt = if (item.isNull("last_seen_at")) null else item.optLong("last_seen_at").takeIf { it > 0L },
                presenceVisible = item.optBoolean("presence_visible", true)
            )
        }
    }

    fun updatePresenceVisibility(visible: Boolean) {
        val body = JSONObject().put("visible", visible)
        execute(patch("/users/me/presence-visibility", body), authenticated = true)
    }

    // ---------------------------------------------------------------------
    // Key publication
    // ---------------------------------------------------------------------

    fun uploadIdentityKey(publicKeyB64: String, registrationId: Int) {
        val body = JSONObject()
            .put("public_key", publicKeyB64)
            .put("registration_id", registrationId)
        execute(post("/keys/identity", body), authenticated = true)
    }

    fun uploadSignedPreKey(keyId: Int, publicKeyB64: String, signatureB64: String) {
        val body = JSONObject()
            .put("key_id", keyId)
            .put("public_key", publicKeyB64)
            .put("signature", signatureB64)
        execute(post("/keys/signed-prekey", body), authenticated = true)
    }

    fun uploadKyberPreKey(keyId: Int, publicKeyB64: String, signatureB64: String) {
        val body = JSONObject()
            .put("key_id", keyId)
            .put("public_key", publicKeyB64)
            .put("signature", signatureB64)
        execute(post("/keys/kyber-prekey", body), authenticated = true)
    }

    fun uploadPreKeys(keys: List<Pair<Int, String>>) {
        val array = JSONArray()
        keys.forEach { (id, key) ->
            array.put(JSONObject().put("key_id", id).put("public_key", key))
        }
        execute(post("/keys/prekeys", JSONObject().put("prekeys", array)), authenticated = true)
    }

    fun getBundle(userId: Long): BundleDto {
        val json = execute(get("/users/$userId/keys"), authenticated = true)
            ?: throw ApiException(500, "SERVER_ERROR", "Empty bundle response")

        val signed = json.getJSONObject("signed_prekey")
        val kyber = json.getJSONObject("kyber_prekey")
        val oneTime = json.optJSONObject("one_time_prekey")

        return BundleDto(
            registrationId = json.getInt("registration_id"),
            deviceId = json.optInt("device_id", 1),
            identityKey = json.getString("identity_key"),
            signedPreKey = PublicKeyDto(
                signed.getInt("key_id"),
                signed.getString("public_key"),
                signed.getString("signature")
            ),
            kyberPreKey = PublicKeyDto(
                kyber.getInt("key_id"),
                kyber.getString("public_key"),
                kyber.getString("signature")
            ),
            oneTimePreKey = oneTime?.let {
                PublicKeyDto(it.getInt("key_id"), it.getString("public_key"), null)
            }
        )
    }

    // ---------------------------------------------------------------------
    // Messages
    // ---------------------------------------------------------------------

    fun sendMessage(
        recipientId: Long,
        ciphertextB64: String,
        clientMessageId: String,
        replyToId: Long? = null
    ): SentMessage {
        val body = JSONObject()
            .put("recipient_id", recipientId)
            .put("ciphertext", ciphertextB64)
            .put("client_message_id", clientMessageId)
            .put("message_type", "text")
        if (replyToId != null) body.put("reply_to_id", replyToId)
        val json = execute(post("/messages", body), authenticated = true)
            ?: throw ApiException(500, "SERVER_ERROR", "Empty send response")
        return SentMessage(json.getLong("id"), json.getLong("timestamp"))
    }

    fun listMessages(afterId: Long, limit: Int = 100, latest: Boolean = false): MessagesPage {
        val path = if (latest) {
            "/messages?latest=true&limit=$limit"
        } else {
            "/messages?after_id=$afterId&limit=$limit"
        }
        val json = execute(get(path), authenticated = true)
            ?: return MessagesPage(emptyList(), false)

        val array = json.optJSONArray("messages") ?: JSONArray()
        val messages = (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            MessageDto(
                id = item.getLong("id"),
                senderId = item.getLong("sender_id"),
                recipientId = item.getLong("recipient_id"),
                ciphertext = item.getString("ciphertext"),
                clientMessageId = item.optString("client_message_id"),
                timestamp = item.getLong("timestamp"),
                deliveredAt = if (item.isNull("delivered_at")) null else item.optLong("delivered_at"),
                readAt = if (item.isNull("read_at")) null else item.optLong("read_at"),
                replyToId = if (item.isNull("reply_to_id")) null else item.optLong("reply_to_id"),
                deletedAt = if (item.isNull("deleted_at")) null else item.optLong("deleted_at")
            )
        }
        return MessagesPage(messages, json.optBoolean("has_more", false))
    }

    /**
     * Tombstones for messages the sender deleted for everyone at or after
     * [since]. Returns the server's `now`, which the caller stores as the next
     * cursor so deletions of older messages are repaired too.
     */
    fun listDeletions(since: Long): DeletionsPage {
        val json = execute(get("/messages/deletions?since=$since"), authenticated = true)
            ?: return DeletionsPage(emptyList(), since)

        val array = json.optJSONArray("deletions") ?: JSONArray()
        val deletions = (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            MessageDeletion(item.getLong("id"), item.getLong("deleted_at"))
        }
        return DeletionsPage(deletions, json.optLong("now", since))
    }

    /**
     * Deletes a message for everyone. Only the original sender is authorized;
     * the server is idempotent and returns the preserved tombstone timestamp.
     */
    fun deleteMessage(messageId: Long): Long {
        val json = execute(patch("/messages/$messageId/delete", JSONObject()), authenticated = true)
            ?: throw ApiException(500, "SERVER_ERROR", "Empty delete response")
        return json.getLong("deleted_at")
    }

    /**
     * Acknowledges that these messages were received, decrypted and stored
     * locally. Only valid for messages addressed to us; the server enforces
     * ownership and is idempotent, so replays are safe.
     */
    fun ackDelivered(messageIds: List<Long>) {
        if (messageIds.isEmpty()) return
        val array = JSONArray()
        messageIds.forEach { array.put(it) }
        execute(patch("/messages/delivered", JSONObject().put("message_ids", array)), authenticated = true)
    }

    fun ackRead(messageIds: List<Long>) {
        if (messageIds.isEmpty()) return
        val array = JSONArray()
        messageIds.forEach { array.put(it) }
        execute(patch("/messages/read", JSONObject().put("message_ids", array)), authenticated = true)
    }

    /**
     * Registers the FCM token with the backend so the server can send
     * data-only push notifications when the app is in the background.
     */
    fun registerDeviceToken(fcmToken: String) {
        val body = JSONObject().put("fcm_token", fcmToken)
        execute(post("/devices", body), authenticated = true)
    }

    // ---------------------------------------------------------------------
    // Transport internals
    // ---------------------------------------------------------------------

    private fun get(path: String) = Request.Builder().url(endpoint(path)).get()

    private fun post(path: String, body: JSONObject) =
        Request.Builder().url(endpoint(path)).post(body.toRequestBody())

    private fun patch(path: String, body: JSONObject) =
        Request.Builder().url(endpoint(path)).patch(body.toRequestBody())

    /**
     * Absolute URL for a path. The production flavour ships without a default
     * server, so this is also where "not configured yet" becomes a readable
     * error instead of OkHttp's "Expected URL scheme" crash.
     */
    private fun endpoint(path: String): String {
        val base = baseUrl
        if (base.isBlank()) {
            throw ApiException(0, "NO_SERVER", "Server address not configured. Open Server settings.")
        }
        return base + path
    }

    private fun execute(
        builder: Request.Builder,
        authenticated: Boolean,
        allowRefresh: Boolean = true
    ): JSONObject? {
        val token = if (authenticated) {
            accessToken ?: throw ApiException(401, "UNAUTHORIZED", "Not signed in")
        } else {
            null
        }
        if (token != null) {
            builder.header("Authorization", "Bearer $token")
        }

        http.newCall(builder.build()).execute().use { response ->
            val text = response.body?.string().orEmpty()

            if (response.code == 401 && authenticated && allowRefresh && refresh()) {
                return execute(builder, authenticated, allowRefresh = false)
            }
            if (!response.isSuccessful) {
                throw parseError(response.code, text)
            }
            if (text.isBlank()) {
                return null
            }
            return JSONObject(text)
        }
    }

    /** Rotates the access token using the stored refresh token. */
    fun refreshAccessToken(): Boolean = refresh()

    private fun refresh(): Boolean {
        val token = refreshToken ?: return false
        val body = JSONObject().put("refresh_token", token)
        val request = Request.Builder()
            .url(endpoint("/auth/refresh"))
            .post(body.toRequestBody())
            .build()

        return try {
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    clearTokens()
                    false
                } else {
                    val json = JSONObject(response.body?.string().orEmpty())
                    storeTokens(
                        json.getString("access_token"),
                        json.getString("refresh_token")
                    )
                    true
                }
            }
        } catch (e: Exception) {
            false
        }
    }

    private fun parseError(status: Int, body: String): ApiException {
        return try {
            val error = JSONObject(body).getJSONObject("error")
            ApiException(status, error.optString("code", "ERROR"), error.optString("message", "Request failed"))
        } catch (e: Exception) {
            ApiException(status, "ERROR", "HTTP $status")
        }
    }

    private fun storeTokens(access: String, refresh: String) {
        prefs.edit()
            .putString(KEY_ACCESS_TOKEN, access)
            .putString(KEY_REFRESH_TOKEN, refresh)
            .apply()
    }

    private fun clearTokens() {
        prefs.edit()
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_REFRESH_TOKEN)
            .apply()
    }

    private fun normalize(url: String): String {
        var value = url.trim().trimEnd('/')
        // An empty value means "not configured yet" (the release build ships
        // without a baked-in endpoint). Storing "" keeps that state instead of
        // turning it into a malformed "http:///api/v1".
        if (value.isEmpty()) {
            return ""
        }
        if (!value.startsWith("http://") && !value.startsWith("https://")) {
            value = "http://$value"
        }
        if (!value.endsWith("/api/v1")) {
            value += "/api/v1"
        }
        return value
    }

    companion object {
        const val KEY_SERVER = "server_url"
        const val KEY_ACCESS_TOKEN = "access_token"
        const val KEY_REFRESH_TOKEN = "refresh_token"

        // Flavour-specific: the dev flavours default to the adb-reverse
        // localhost server, the production flavour ships unset and requires the
        // real HTTPS base URL.
        private val DEFAULT_SERVER = BuildConfig.DEFAULT_SERVER_URL
        private val JSON = "application/json; charset=utf-8".toMediaType()
    }
}

/** Android's Base64 requires padding; the Go server emits raw (unpadded) values. */
object B64 {
    fun encode(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.NO_WRAP)

    fun decode(value: String): ByteArray {
        var text = value.trim()
        val padding = (4 - text.length % 4) % 4
        if (padding > 0) {
            text += "=".repeat(padding)
        }
        return Base64.decode(text, Base64.NO_WRAP)
    }
}

package com.nanu.chat.signalpoc.net

import android.content.SharedPreferences
import android.os.Build
import android.util.Base64
import com.nanu.chat.signalpoc.BuildConfig
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
private val OCTET_MEDIA = "application/octet-stream".toMediaType()

private fun JSONObject.toRequestBody(): okhttp3.RequestBody = this.toString().toRequestBody(JSON_MEDIA)

/** API failure carrying the server's machine-readable error code. */
class ApiException(val status: Int, val code: String, message: String) : IOException(message)

data class Me(
    val id: Long,
    val username: String,
    val presenceVisible: Boolean = true,
    val readReceipts: Boolean = true,
    val isPrimary: Boolean = true
)

data class Peer(
    val id: Long,
    val username: String,
    val online: Boolean = false,
    val lastSeenAt: Long? = null,
    val presenceVisible: Boolean = true,
    val readReceipts: Boolean = true
)

/** Short-lived pairing code generated on the primary device. */
data class PairingCode(
    val token: String,
    val payload: String,
    val expiresAt: Long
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

/** One active peer device returned by GET /users/{id}/devices. */
data class UserDeviceDto(
    val deviceId: String,
    val signalDeviceId: Int
)

/** One target device ciphertext in a multi-device send/edit. */
data class OutgoingEnvelope(
    val userId: Long,
    val deviceId: String,
    val signalDeviceId: Int,
    val ciphertextB64: String
)

/** One linked installation of the signed-in account from GET /devices. */
data class DeviceInfo(
    val deviceId: String,
    val signalDeviceId: Int,
    val deviceName: String,
    val current: Boolean,
    val online: Boolean,
    val createdAt: Long,
    val lastLoginAt: Long?,
    val lastSeenAt: Long?,
    val isPrimary: Boolean = false
)

/** Lightweight peer device identity used to detect reinstall per device. */
data class DeviceIdentityDto(
    val deviceId: String,
    val signalDeviceId: Int,
    val identityKey: String,
    val registrationId: Int
)

/** Lightweight peer identity used to detect a reinstall without claiming a prekey. */
data class IdentityDto(val identityKey: String, val registrationId: Int)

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
    val deletedAt: Long? = null,
    /** Server attachment row for an `attachment` message. */
    val attachmentId: Long? = null,
    /** Distinct emoji reactions returned by the server on sync. */
    val reactions: List<String> = emptyList(),
    /** Shared pin state, synced between both participants and every linked device. */
    val pinned: Boolean = false,
    /** Unix seconds when the message was pinned; 0 when unpinned. */
    val pinnedAt: Long = 0L,
    /** Account that pinned the message; 0 when unpinned. */
    val pinnedBy: Long = 0L,
    /** Installation that sent the returned ciphertext. */
    val senderDeviceId: String = "",
    /** libsignal device number of the sender, used for the session address. */
    val senderSignalDeviceId: Int = 1,
    /** True when this ciphertext was backfilled by another own device. */
    val isHistory: Boolean = false,
    /** True when `ciphertext` is an envelope addressed to this installation. */
    val hasEnvelope: Boolean = false
)

data class MessagesPage(val messages: List<MessageDto>, val hasMore: Boolean)

/** Message IDs still needing a history envelope for a linked device. */
data class HistoryNeededPage(val messageIds: List<Long>, val hasMore: Boolean)

/** One backfilled ciphertext for a linked device. */
data class HistoryEnvelope(val messageId: Long, val ciphertextB64: String)

data class MessageDeletion(val id: Long, val deletedAt: Long)

data class DeletionsPage(val deletions: List<MessageDeletion>, val now: Long)

data class Reaction(val emoji: String, val userId: Long, val timestamp: Long)

data class ReactionsPage(val reactions: List<Reaction>, val messageId: Long)

data class ReactionResponse(val messageId: Long, val reaction: Reaction)

/** Shared pin state returned by PATCH /messages/{id}/pin. */
data class PinResponse(val messageId: Long, val pinned: Boolean, val pinnedAt: Long)

/** One pinned message returned by GET /messages/pins. */
data class PinnedMessage(val messageId: Long, val pinnedAt: Long)

/** One server-side encrypted backup, as listed by GET /backup/list. */
data class BackupInfo(
    val backupId: String,
    val size: Long,
    val timestamp: Long,
    val deviceId: String,
    val version: Int,
    val encrypted: Boolean
)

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

    /**
     * Uploads and downloads can carry multi-gigabyte attachments, so socket
     * reads/writes get a generous per-operation timeout while regular JSON
     * calls stay on the tight 30s client above.
     */
    private val transferHttp = http.newBuilder()
        .readTimeout(1, TimeUnit.HOURS)
        .writeTimeout(1, TimeUnit.HOURS)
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
            .put("device_name", (Build.MODEL ?: "Android device").take(64))
        if (fcmToken.isNotBlank()) {
            body.put("fcm_token", fcmToken)
        }

        val response = execute(
            Request.Builder().url(endpoint("/auth/login")).post(body.toRequestBody()),
            authenticated = false
        ) ?: throw ApiException(500, "SERVER_ERROR", "Empty login response")

        storeLoginResponse(response)
        return me()
    }

    /** Persists token/device fields from a login or QR pairing response. */
    private fun storeLoginResponse(response: JSONObject) {
        val signalDeviceId = response.optInt("signal_device_id", 0)
        if (signalDeviceId > 0) {
            val previous = prefs.getInt(KEY_SIGNAL_DEVICE_ID, 0)
            prefs.edit()
                .putInt(KEY_SIGNAL_DEVICE_ID, signalDeviceId)
                .putBoolean(KEY_SIGNAL_DEVICE_RESET, previous != 0 && previous != signalDeviceId)
                .putBoolean(KEY_IS_PRIMARY_DEVICE, response.optBoolean("is_primary", false))
                .apply()
        } else {
            prefs.edit()
                .putBoolean(KEY_IS_PRIMARY_DEVICE, response.optBoolean("is_primary", false))
                .apply()
        }
        storeTokens(
            response.getString("access_token"),
            response.getString("refresh_token")
        )
    }

    /**
     * Asks the server for a short-lived pairing code. Only the primary
     * installation may call this; secondary devices receive 403.
     */
    fun startPairing(): PairingCode {
        val json = execute(post("/auth/pairing/start", JSONObject()), authenticated = true)
            ?: throw ApiException(500, "SERVER_ERROR", "Empty pairing response")
        return PairingCode(
            token = json.optString("token", ""),
            payload = json.optString("payload", ""),
            expiresAt = json.optLong("expires_at", 0L)
        )
    }

    /**
     * Links this installation as a secondary device using a code shown on the
     * primary device. Unauthenticated: the single-use token is the credential.
     */
    fun claimPairing(token: String, deviceId: String, fcmToken: String = ""): Me {
        val body = JSONObject()
            .put("token", token.trim())
            .put("device_id", deviceId)
            .put("device_name", (Build.MODEL ?: "Android device").take(64))
        if (fcmToken.isNotBlank()) body.put("fcm_token", fcmToken)
        val response = execute(
            Request.Builder().url(endpoint("/auth/pairing/claim")).post(body.toRequestBody()),
            authenticated = false
        ) ?: throw ApiException(500, "SERVER_ERROR", "Empty pairing response")
        storeLoginResponse(response)
        return me()
    }

    /** True once when this login changed this installation's libsignal id. */
    fun consumeSignalDeviceIdChange(): Boolean {
        val changed = prefs.getBoolean(KEY_SIGNAL_DEVICE_RESET, false)
        if (changed) prefs.edit().remove(KEY_SIGNAL_DEVICE_RESET).apply()
        return changed
    }

    /**
     * Best-effort server logout that unlinks this installation (freeing its
     * slot under the 3-device limit) and revokes its sessions. The network call
     * runs in the background so sign-out stays instant even when offline.
     */
    fun logout() {
        val token = accessToken
        val url = runCatching { endpoint("/auth/logout") }.getOrNull()
        if (!token.isNullOrBlank() && url != null) {
            Thread {
                runCatching {
                    val request = Request.Builder()
                        .url(url)
                        .header("Authorization", "Bearer $token")
                        .post(JSONObject().toRequestBody())
                        .build()
                    http.newCall(request).execute().close()
                }
            }.apply { isDaemon = true }.start()
        }
        clearTokens()
    }

    fun me(): Me {
        val json = execute(get("/users/me"), authenticated = true)
            ?: throw ApiException(500, "SERVER_ERROR", "Empty profile response")
        return Me(
            id = json.getLong("id"),
            username = json.getString("username"),
            presenceVisible = json.optBoolean("presence_visible", true),
            readReceipts = json.optBoolean("read_receipts", true),
            isPrimary = json.optBoolean("is_primary", false)
        )
    }

    /**
     * Verifies the current password and replaces it. Other linked devices are
     * signed out by the server; this installation stays signed in.
     */
    fun changePassword(currentPassword: String, newPassword: String) {
        val body = JSONObject()
            .put("current_password", currentPassword)
            .put("new_password", newPassword)
        execute(post("/auth/change-password", body), authenticated = true)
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
                presenceVisible = item.optBoolean("presence_visible", true),
                readReceipts = item.optBoolean("read_receipts", true)
            )
        }
    }

    fun updatePresenceVisibility(visible: Boolean) {
        val body = JSONObject().put("visible", visible)
        execute(patch("/users/me/presence-visibility", body), authenticated = true)
    }

    fun updateReadReceipts(enabled: Boolean) {
        val body = JSONObject().put("enabled", enabled)
        execute(patch("/users/me/read-receipts", body), authenticated = true)
    }

    // ---------------------------------------------------------------------
    // Key publication
    // ---------------------------------------------------------------------

    fun uploadIdentityKey(publicKeyB64: String, registrationId: Int, deviceId: String) {
        val body = JSONObject()
            .put("public_key", publicKeyB64)
            .put("registration_id", registrationId)
            .put("device_id", deviceId)
        execute(post("/keys/identity", body), authenticated = true)
    }

    fun uploadSignedPreKey(keyId: Int, publicKeyB64: String, signatureB64: String, deviceId: String = "") {
        val body = JSONObject()
            .put("key_id", keyId)
            .put("public_key", publicKeyB64)
            .put("signature", signatureB64)
        if (deviceId.isNotBlank()) body.put("device_id", deviceId)
        execute(post("/keys/signed-prekey", body), authenticated = true)
    }

    fun uploadKyberPreKey(keyId: Int, publicKeyB64: String, signatureB64: String, deviceId: String = "") {
        val body = JSONObject()
            .put("key_id", keyId)
            .put("public_key", publicKeyB64)
            .put("signature", signatureB64)
        if (deviceId.isNotBlank()) body.put("device_id", deviceId)
        execute(post("/keys/kyber-prekey", body), authenticated = true)
    }

    fun uploadPreKeys(keys: List<Pair<Int, String>>, deviceId: String = "") {
        val array = JSONArray()
        keys.forEach { (id, key) ->
            array.put(JSONObject().put("key_id", id).put("public_key", key))
        }
        val body = JSONObject().put("prekeys", array)
        if (deviceId.isNotBlank()) body.put("device_id", deviceId)
        execute(post("/keys/prekeys", body), authenticated = true)
    }

    /**
     * Reads a peer's current identity key without claiming a one-time prekey.
     *
     * Used to notice that a contact reinstalled: their identity changes and the
     * local session must be dropped so the next send re-establishes it.
     */
    fun fetchIdentity(userId: Long): IdentityDto? {
        val json = execute(get("/users/$userId/identity"), authenticated = true) ?: return null
        return IdentityDto(
            identityKey = json.getString("identity_key"),
            registrationId = json.getInt("registration_id")
        )
    }

    fun getBundle(userId: Long): BundleDto = parseBundle(
        execute(get("/users/$userId/keys"), authenticated = true)
            ?: throw ApiException(500, "SERVER_ERROR", "Empty bundle response")
    )

    /** Fetches one specific peer device bundle, claiming its one-time prekey. */
    fun getBundleForDevice(userId: Long, deviceIdString: String): BundleDto {
        val encoded = URLEncoder.encode(deviceIdString, "UTF-8")
        val json = execute(get("/users/$userId/keys?device_id=$encoded"), authenticated = true)
            ?: throw ApiException(500, "SERVER_ERROR", "Empty bundle response")
        return parseBundle(json)
    }

    private fun parseBundle(json: JSONObject): BundleDto {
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

    /** Active devices of a peer that have published identity keys. */
    fun getUserDevices(userId: Long): List<UserDeviceDto> {
        val json = execute(get("/users/$userId/devices"), authenticated = true) ?: return emptyList()
        val array = json.optJSONArray("devices") ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val deviceId = item.optString("device_id", "")
            val signalId = item.optInt("signal_device_id", 0)
            if (deviceId.isBlank() || signalId <= 0) return@mapNotNull null
            UserDeviceDto(deviceId, signalId)
        }
    }

    /** Per-device identity keys of a peer for reinstall detection. */
    fun fetchIdentities(userId: Long): List<DeviceIdentityDto> {
        val json = execute(get("/users/$userId/identity/all"), authenticated = true) ?: return emptyList()
        val array = json.optJSONArray("devices") ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val deviceId = item.optString("device_id", "")
            val signalId = item.optInt("signal_device_id", 0)
            val key = item.optString("identity_key", "")
            if (signalId <= 0 || key.isBlank()) return@mapNotNull null
            DeviceIdentityDto(
                deviceId = deviceId,
                signalDeviceId = signalId,
                identityKey = key,
                registrationId = item.optInt("registration_id", 0)
            )
        }
    }

    /** Refreshes this installation's display name (device model). */
    fun updateDeviceName(name: String = (Build.MODEL ?: "Android device").take(64)) {
        execute(
            patch("/devices/me", JSONObject().put("device_name", name)),
            authenticated = true
        )
    }

    /** Linked installations of the signed-in account. */
    fun listDevices(): List<DeviceInfo> {
        val json = execute(get("/devices"), authenticated = true) ?: return emptyList()
        val array = json.optJSONArray("devices") ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val deviceId = item.optString("device_id", "")
            if (deviceId.isBlank()) return@mapNotNull null
            DeviceInfo(
                deviceId = deviceId,
                signalDeviceId = item.optInt("signal_device_id", 0),
                deviceName = item.optString("device_name", "Android device"),
                current = item.optBoolean("current", false),
                online = item.optBoolean("online", false),
                createdAt = item.optLong("created_at", 0L),
                lastLoginAt = if (item.isNull("last_login_at")) null else item.optLong("last_login_at"),
                lastSeenAt = if (item.isNull("last_seen_at")) null else item.optLong("last_seen_at"),
                isPrimary = item.optBoolean("is_primary", false)
            )
        }
    }

    /** Unlinks one linked installation (revokes its sessions and keys). */
    fun removeDevice(deviceId: String) {
        execute(delete("/devices", JSONObject().put("device_id", deviceId)), authenticated = true)
    }

    // ---------------------------------------------------------------------
    // Messages
    // ---------------------------------------------------------------------

    fun sendMessage(
        recipientId: Long,
        ciphertextB64: String,
        clientMessageId: String,
        replyToId: Long? = null,
        messageType: String = "text",
        attachmentId: Long? = null,
        mediaKind: String? = null,
        envelopes: List<OutgoingEnvelope> = emptyList(),
        allowRekeyedRetry: Boolean = false
    ): SentMessage {
        val body = JSONObject()
            .put("recipient_id", recipientId)
            .put("ciphertext", ciphertextB64)
            .put("client_message_id", clientMessageId)
            .put("message_type", messageType)
        if (replyToId != null) body.put("reply_to_id", replyToId)
        if (attachmentId != null) body.put("attachment_id", attachmentId)
        // Coarse label ("photo", "voice", "sticker"…) so the recipient's push can
        // name the medium. Content stays inside the encrypted body.
        if (mediaKind != null) body.put("media_kind", mediaKind)
        if (envelopes.isNotEmpty()) body.put("envelopes", envelopesJson(envelopes))
        if (allowRekeyedRetry) body.put("allow_rekeyed_retry", true)
        val json = execute(post("/messages", body), authenticated = true)
            ?: throw ApiException(500, "SERVER_ERROR", "Empty send response")
        return SentMessage(json.getLong("id"), json.getLong("timestamp"))
    }

    private fun envelopesJson(envelopes: List<OutgoingEnvelope>): JSONArray {
        val array = JSONArray()
        envelopes.forEach { env ->
            array.put(
                JSONObject()
                    .put("user_id", env.userId)
                    .put("device_id", env.deviceId)
                    .put("ciphertext", env.ciphertextB64)
            )
        }
        return array
    }

    // ---------------------------------------------------------------------
    // Attachments
    // ---------------------------------------------------------------------

    /**
     * Uploads an already-encrypted attachment body.
     *
     * The server stores the bytes verbatim (it never sees plaintext) and
     * returns the row id that a later `attachment` message references.
     */
    fun uploadAttachment(payload: ByteArray): Long =
        uploadAttachment(payload.toRequestBody(OCTET_MEDIA))

    /** Streams a sealed payload file straight from disk, for large files. */
    fun uploadAttachment(file: File): Long =
        uploadAttachment(file.asRequestBody(OCTET_MEDIA))

    private fun uploadAttachment(body: RequestBody): Long {
        val request = Request.Builder()
            .url(endpoint("/attachments/upload"))
            .post(body)
        val json = execute(request, authenticated = true, transport = transferHttp)
            ?: throw ApiException(500, "SERVER_ERROR", "Empty upload response")
        return json.getLong("attachment_id")
    }

    /** Downloads the encrypted attachment body for [attachmentId]. */
    fun downloadAttachment(attachmentId: Long): ByteArray {
        repeat(2) { attempt ->
            val token = accessToken ?: throw ApiException(401, "UNAUTHORIZED", "Not signed in")
            val request = Request.Builder()
                .url(endpoint("/attachments/$attachmentId/download"))
                .header("Authorization", "Bearer $token")
                .get()
                .build()

            http.newCall(request).execute().use { response ->
                if (response.code == 401 && attempt == 0 && refresh(token)) {
                    return@repeat
                }
                if (!response.isSuccessful) {
                    throw parseError(response.code, response.body?.string().orEmpty())
                }
                return response.body?.bytes()
                    ?: throw ApiException(500, "SERVER_ERROR", "Empty attachment body")
            }
        }
        throw ApiException(401, "UNAUTHORIZED", "Not signed in")
    }

    /**
     * Streams an encrypted attachment into [destination] without buffering it
     * in memory, so multi-gigabyte downloads do not exhaust the app heap.
     */
    fun downloadAttachmentToFile(attachmentId: Long, destination: File): File {
        repeat(2) { attempt ->
            val token = accessToken ?: throw ApiException(401, "UNAUTHORIZED", "Not signed in")
            val request = Request.Builder()
                .url(endpoint("/attachments/$attachmentId/download"))
                .header("Authorization", "Bearer $token")
                .get()
                .build()

            destination.delete()
            try {
                transferHttp.newCall(request).execute().use { response ->
                    if (response.code == 401 && attempt == 0 && refresh(token)) {
                        return@repeat
                    }
                    if (!response.isSuccessful) {
                        throw parseError(response.code, response.body?.string().orEmpty())
                    }
                    val body = response.body
                        ?: throw ApiException(500, "SERVER_ERROR", "Empty attachment body")
                    destination.parentFile?.mkdirs()
                    body.byteStream().use { input ->
                        destination.outputStream().use { output ->
                            input.copyTo(output, 64 * 1024)
                        }
                    }
                    return destination
                }
            } catch (e: Exception) {
                destination.delete()
                throw e
            }
        }
        throw ApiException(401, "UNAUTHORIZED", "Not signed in")
    }

    fun listMessages(
        afterId: Long,
        limit: Int = 100,
        latest: Boolean = false,
        historyOnly: Boolean = false
    ): MessagesPage {
        val path = when {
            historyOnly -> "/messages?history_only=true&after_id=$afterId&limit=$limit"
            latest -> "/messages?latest=true&limit=$limit"
            else -> "/messages?after_id=$afterId&limit=$limit"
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
                deletedAt = if (item.isNull("deleted_at")) null else item.optLong("deleted_at"),
                attachmentId = if (item.isNull("attachment_id")) {
                    null
                } else {
                    item.optLong("attachment_id").takeIf { it > 0L }
                },
                reactions = item.optJSONArray("reactions")?.let { array ->
                    (0 until array.length()).mapNotNull { index ->
                        array.optString(index).takeIf { it.isNotBlank() }
                    }
                }.orEmpty(),
                pinned = item.optBoolean("pinned", false),
                pinnedAt = if (item.isNull("pinned_at")) 0L else item.optLong("pinned_at", 0L),
                pinnedBy = if (item.isNull("pinned_by")) 0L else item.optLong("pinned_by", 0L),
                senderDeviceId = item.optString("sender_device_id", ""),
                senderSignalDeviceId = item.optInt("sender_signal_device_id", 1).takeIf { it > 0 } ?: 1,
                isHistory = item.optBoolean("is_history", false),
                hasEnvelope = item.optBoolean("has_envelope", false)
            )
        }
        return MessagesPage(messages, json.optBoolean("has_more", false))
    }

    /**
     * Lists message IDs that still need a history envelope for the linked
     * device [targetDeviceId], starting after [afterId].
     */
    fun historyNeeded(targetDeviceId: String, afterId: Long, limit: Int = 200): HistoryNeededPage {
        val encoded = java.net.URLEncoder.encode(targetDeviceId, "UTF-8")
        val json = execute(
            get("/messages/history-needed?target_device_id=$encoded&after_id=$afterId&limit=$limit"),
            authenticated = true
        ) ?: return HistoryNeededPage(emptyList(), false)
        val array = json.optJSONArray("message_ids") ?: JSONArray()
        val ids = (0 until array.length()).mapNotNull { index ->
            array.optLong(index, 0L).takeIf { it > 0L }
        }
        return HistoryNeededPage(ids, json.optBoolean("has_more", false))
    }

    /** Uploads history ciphertexts encrypted for a newly linked own device. */
    fun uploadHistory(targetDeviceId: String, envelopes: List<HistoryEnvelope>): Int {
        val array = JSONArray()
        envelopes.forEach { env ->
            array.put(
                JSONObject()
                    .put("message_id", env.messageId)
                    .put("ciphertext", env.ciphertextB64)
            )
        }
        val body = JSONObject()
            .put("target_device_id", targetDeviceId)
            .put("envelopes", array)
        val json = execute(post("/messages/history", body), authenticated = true)
        return json?.optInt("stored", 0) ?: 0
    }

    /** Asks the account's other linked devices to backfill history for this one. */
    fun requestHistorySync() {
        execute(post("/messages/history/request", JSONObject()), authenticated = true)
    }

    /**
     * Reports message IDs whose envelope addressed to this installation could
     * not be decrypted. The server drops those envelopes and asks the
     * account's other installations to re-encrypt fresh history copies.
     */
    fun invalidateHistoryEnvelopes(messageIds: List<Long>): Int {
        if (messageIds.isEmpty()) return 0
        val array = JSONArray()
        messageIds.forEach { array.put(it) }
        val json = execute(
            post("/messages/history/invalidate", JSONObject().put("message_ids", array)),
            authenticated = true
        )
        return json?.optInt("invalidated", 0) ?: 0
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
     * Edits a message the caller sent, within the server's edit window.
     * Returns the edit timestamp; the ciphertext is re-encrypted for the peer.
     */
    fun editMessage(
        messageId: Long,
        ciphertextB64: String,
        envelopes: List<OutgoingEnvelope> = emptyList()
    ): Long {
        val body = JSONObject().put("body", ciphertextB64)
        if (envelopes.isNotEmpty()) body.put("envelopes", envelopesJson(envelopes))
        val json = execute(patch("/messages/$messageId/edit", body), authenticated = true)
            ?: throw ApiException(500, "SERVER_ERROR", "Empty edit response")
        return json.optLong("edited_at", 0L)
    }

    // ---------------------------------------------------------------------
    // Message Reactions
    // ---------------------------------------------------------------------

    /**
     * Adds a reaction to a message.
     */
    fun addReaction(messageId: Long, emoji: String): ReactionResponse {
        val body = JSONObject().put("emoji", emoji)
        val json = execute(post("/messages/$messageId/reactions", body), authenticated = true)
            ?: throw ApiException(500, "SERVER_ERROR", "Empty add reaction response")
        return ReactionResponse(
            messageId = json.getLong("message_id"),
            reaction = Reaction(
                emoji = json.getJSONObject("reaction").getString("emoji"),
                userId = json.getJSONObject("reaction").getLong("user_id"),
                timestamp = json.getJSONObject("reaction").getLong("timestamp")
            )
        )
    }

    /**
     * Removes a reaction from a message.
     */
    fun removeReaction(messageId: Long, emoji: String) {
        val body = JSONObject().put("emoji", emoji)
        execute(delete("/messages/$messageId/reactions", body), authenticated = true)
    }

    /**
     * Lists reactions on a message.
     */
    fun listReactions(messageId: Long): ReactionsPage {
        val json = execute(get("/messages/$messageId/reactions"), authenticated = true)
            ?: return ReactionsPage(emptyList(), messageId)
        val array = json.optJSONArray("reactions") ?: JSONArray()
        val reactions = (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            Reaction(
                emoji = item.getString("emoji"),
                userId = item.getLong("user_id"),
                timestamp = item.getLong("timestamp")
            )
        }
        return ReactionsPage(reactions, messageId)
    }

    // ---------------------------------------------------------------------
    // Message Pins
    // ---------------------------------------------------------------------

    /**
     * Pins or unpins a message. The server stores one shared pin state per
     * message and fans the change out to both participants and every linked
     * device, so any participant can toggle it from any installation.
     */
    fun setPinned(messageId: Long, pinned: Boolean): PinResponse {
        val body = JSONObject().put("pinned", pinned)
        val json = execute(patch("/messages/$messageId/pin", body), authenticated = true)
            ?: throw ApiException(500, "SERVER_ERROR", "Empty pin response")
        return PinResponse(
            messageId = json.optLong("message_id", messageId),
            pinned = json.optBoolean("pinned", pinned),
            pinnedAt = json.optLong("pinned_at", 0L)
        )
    }

    /** Lists every shared pin in the caller's conversations for repair on reconnect. */
    fun listPins(): List<PinnedMessage> {
        val json = execute(get("/messages/pins"), authenticated = true) ?: return emptyList()
        val array = json.optJSONArray("pins") ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val id = item.optLong("message_id", 0L)
            if (id <= 0L) return@mapNotNull null
            PinnedMessage(id, item.optLong("pinned_at", 0L))
        }
    }

    private fun delete(path: String, body: JSONObject) =
        Request.Builder().url(endpoint(path)).delete(body.toRequestBody())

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
     *
     * FCM calls `onNewToken` during first launch, before the user has entered
     * a server URL, so this must not throw: building the URL would raise
     * NO_SERVER and the token would never be registered. Returns false when
     * registration was deferred; [AppContainer.syncDeviceToken] retries after
     * sign-in and on every cold start.
     */
    fun registerDeviceToken(fcmToken: String): Boolean {
        if (baseUrl.isBlank() || !hasSession()) {
            return false
        }
        val body = JSONObject().put("fcm_token", fcmToken)
        execute(post("/devices", body), authenticated = true)
        return true
    }

    // ---------------------------------------------------------------------
    // Encrypted conversation backups
    // ---------------------------------------------------------------------

    /**
     * Uploads an already-encrypted backup file. The client encrypts before it
     * ever reaches the network, so the server only stores opaque bytes.
     */
    fun uploadBackup(
        file: File,
        backupId: String,
        deviceId: String,
        timestamp: Long,
        version: Int = 1
    ): String {
        val metadata = JSONObject()
            .put("backup_id", backupId)
            .put("device_id", deviceId)
            .put("timestamp", timestamp)
            .put("version", version)
            .put("encrypted", true)

        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("metadata", metadata.toString())
            .addFormDataPart(
                "backup",
                file.name,
                file.asRequestBody("application/octet-stream".toMediaType())
            )
            .build()

        val json = execute(
            Request.Builder().url(endpoint("/backup/upload")).post(body),
            authenticated = true
        ) ?: throw ApiException(500, "SERVER_ERROR", "Empty backup upload response")
        return json.optString("backup_id", backupId)
    }

    fun listBackups(): List<BackupInfo> {
        val json = execute(get("/backup/list"), authenticated = true) ?: return emptyList()
        val array = json.optJSONArray("backups") ?: JSONArray()
        return (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            BackupInfo(
                backupId = item.getString("backup_id"),
                size = item.optLong("size", 0L),
                timestamp = item.optLong("timestamp", 0L),
                deviceId = item.optString("device_id", ""),
                version = item.optInt("version", 1),
                encrypted = item.optBoolean("encrypted", true)
            )
        }
    }

    /** Downloads the raw (still encrypted) backup bytes. */
    fun downloadBackup(backupId: String): ByteArray {
        val request = Request.Builder()
            .url(endpoint("/backup/download?backup_id=$backupId"))
            .header("Authorization", "Bearer ${accessToken ?: throw ApiException(401, "UNAUTHORIZED", "Not signed in")}")
            .get()
            .build()

        http.newCall(request).execute().use { response ->
            val bytes = response.body?.bytes() ?: ByteArray(0)
            if (!response.isSuccessful) {
                throw parseError(response.code, String(bytes, Charsets.UTF_8))
            }
            return bytes
        }
    }

    fun deleteBackup(backupId: String) {
        execute(
            Request.Builder().url(endpoint("/backup/$backupId")).delete(),
            authenticated = true
        )
    }

    // ---------------------------------------------------------------------
    // Profile pictures
    // ---------------------------------------------------------------------

    /** Uploads an encoded JPEG/PNG/WebP profile picture for this account. */
    fun uploadAvatar(bytes: ByteArray) {
        val body = JSONObject().put("image_base64", B64.encode(bytes))
        execute(post("/users/me/avatar", body), authenticated = true)
    }

    /** Removes this account's profile picture. */
    fun deleteAvatar() {
        execute(
            Request.Builder().url(endpoint("/users/me/avatar")).delete(),
            authenticated = true
        )
    }

    /**
     * Downloads a user's profile picture, or null when they have not set one.
     *
     * Raw image bytes do not fit [execute]'s JSON contract, so the 401 token
     * refresh is handled explicitly here instead of reusing it.
     */
    fun fetchAvatar(userId: Long, allowRefresh: Boolean = true): ByteArray? {
        val token = accessToken ?: return null
        val request = Request.Builder()
            .url(endpoint("/users/$userId/avatar"))
            .header("Authorization", "Bearer $token")
            .get()
            .build()

        http.newCall(request).execute().use { response ->
            if (response.code == 401 && allowRefresh && refresh(token)) {
                return fetchAvatar(userId, allowRefresh = false)
            }
            if (response.code == 404) return null
            val bytes = response.body?.bytes() ?: ByteArray(0)
            if (!response.isSuccessful) {
                throw parseError(response.code, String(bytes, Charsets.UTF_8))
            }
            return bytes
        }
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
        allowRefresh: Boolean = true,
        transport: OkHttpClient = http
    ): JSONObject? {
        val token = if (authenticated) {
            accessToken ?: throw ApiException(401, "UNAUTHORIZED", "Not signed in")
        } else {
            null
        }
        if (token != null) {
            builder.header("Authorization", "Bearer $token")
        }

        transport.newCall(builder.build()).execute().use { response ->
            val text = response.body?.string().orEmpty()

            if (response.code == 401 && authenticated && allowRefresh && refresh(token)) {
                return execute(builder, authenticated, allowRefresh = false, transport = transport)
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
    fun refreshAccessToken(): Boolean = refresh(null)

    /**
     * Rotates the access token at most once across concurrent callers.
     *
     * The server rotates the refresh token on every use. Without this lock two
     * requests that both hit a 401 would race: the first rotation succeeds, the
     * second presents the now-stale refresh token, gets a 401 and clears a
     * perfectly good session. Every later call then fails with "Not signed in"
     * — which is what turns a send into a permanent "Not sent".
     *
     * [staleAccessToken] is the token the caller presented. If another thread
     * already replaced it while this request was in flight, the caller only
     * needs to retry with the current token.
     *
     * @return true when a usable access token is (now) stored.
     */
    private fun refresh(staleAccessToken: String?): Boolean = synchronized(refreshLock) {
        val current = accessToken
        if (staleAccessToken != null && current != null && current != staleAccessToken) {
            // Another request rotated the tokens while this one was in flight.
            return true
        }

        val token = refreshToken ?: return false
        val body = JSONObject().put("refresh_token", token)
        val request = Request.Builder()
            .url(endpoint("/auth/refresh"))
            .post(body.toRequestBody())
            .build()

        try {
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    // Only drop the session when this still is the token we
                    // tried to use; a concurrent rotation may already have
                    // installed a new pair.
                    if (refreshToken == token) {
                        clearTokens()
                    }
                    return false
                }
                val json = JSONObject(response.body?.string().orEmpty())
                storeTokens(
                    json.getString("access_token"),
                    json.getString("refresh_token")
                )
                return true
            }
        } catch (e: Exception) {
            return false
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
        /**
         * Serializes token rotation across every [ApiClient] instance in the
         * process. The foreground app and DailyBackupWorker each construct
         * their own client over the same SharedPreferences, so an instance
         * field would let both present the same refresh token concurrently.
         */
        private val refreshLock = Any()

        const val KEY_SERVER = "server_url"
        const val KEY_ACCESS_TOKEN = "access_token"
        const val KEY_REFRESH_TOKEN = "refresh_token"
        private const val KEY_SIGNAL_DEVICE_ID = "signal_device_id"
        const val KEY_IS_PRIMARY_DEVICE = "is_primary_device"
        private const val KEY_SIGNAL_DEVICE_RESET = "signal_device_reset"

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

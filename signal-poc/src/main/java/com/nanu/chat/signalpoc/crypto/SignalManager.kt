package com.nanu.chat.signalpoc.crypto

import android.content.Context
import android.util.Log
import com.nanu.chat.signalpoc.DeviceIdentity
import com.nanu.chat.signalpoc.net.ApiClient
import com.nanu.chat.signalpoc.net.B64
import com.nanu.chat.signalpoc.net.BundleDto
import com.nanu.chat.signalpoc.net.OutgoingEnvelope
import com.nanu.chat.signalpoc.store.IdentityMatch
import com.nanu.chat.signalpoc.store.IdentityMatchPolicy
import com.nanu.chat.signalpoc.store.KeystorePassphraseProvider
import com.nanu.chat.signalpoc.store.SignalProtocolDatabaseFactory
import com.nanu.chat.signalpoc.store.SignalProtocolStoreImpl
import org.signal.libsignal.protocol.DuplicateMessageException
import org.signal.libsignal.protocol.IdentityKey
import org.signal.libsignal.protocol.IdentityKeyPair
import org.signal.libsignal.protocol.SessionBuilder
import org.signal.libsignal.protocol.SessionCipher
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.UntrustedIdentityException
import org.signal.libsignal.protocol.ecc.ECKeyPair
import org.signal.libsignal.protocol.ecc.ECPublicKey
import org.signal.libsignal.protocol.kem.KEMKeyPair
import org.signal.libsignal.protocol.kem.KEMKeyType
import org.signal.libsignal.protocol.kem.KEMPublicKey
import org.signal.libsignal.protocol.message.PreKeySignalMessage
import org.signal.libsignal.protocol.message.SignalMessage
import org.signal.libsignal.protocol.state.KyberPreKeyRecord
import org.signal.libsignal.protocol.state.PreKeyBundle
import org.signal.libsignal.protocol.state.PreKeyRecord
import org.signal.libsignal.protocol.state.SignedPreKeyRecord
import org.signal.libsignal.protocol.util.KeyHelper

/**
 * Wraps the persistent [SignalProtocolStoreImpl] with the small set of
 * operations the chat UI needs: first-run key publication, session
 * establishment, encrypt and decrypt.
 *
 * All methods are synchronous and guarded by one lock; callers must run them on
 * a background thread.
 */
class SignalManager(context: Context) {

    private val appContext = context.applicationContext

    private val database by lazy {
        SignalProtocolDatabaseFactory.build(appContext, KeystorePassphraseProvider(appContext))
    }

    private val store by lazy { SignalProtocolStoreImpl(database) }

    private val lock = Any()

    /** Creates local keys on first run, then (re)publishes them to the server. */
    fun ensureRegistered(api: ApiClient) = synchronized(lock) {
        if (!store.isInitialized()) {
            generateLocalKeys()
        }
        // The server upserts the identity key for this device. A reinstall on
        // the same physical device therefore replaces the old key instead of
        // failing with "already registered to a different installation".
        publishKeys(api)
    }

    fun hasSession(peerId: Long, deviceId: Int = DEVICE_ID): Boolean = synchronized(lock) {
        store.containsSession(addressFor(peerId, deviceId))
    }

    /** Legacy single-device encrypt (used by the rollback ChatActivity path). */
    fun encrypt(peerId: Long, text: String, api: ApiClient): ByteArray = synchronized(lock) {
        val address = addressFor(peerId, DEVICE_ID)
        try {
            if (!store.containsSession(address)) {
                val bundle = api.getBundle(peerId)
                SessionBuilder(store, address).process(bundle.toPreKeyBundle(bundle.deviceId))
            }
            SessionCipher(store, address)
                .encrypt(text.toByteArray(Charsets.UTF_8))
                .serialize()
        } catch (e: Exception) {
            Log.w(TAG, "legacy encrypt failed for peer $peerId; rebuilding session", e)
            if (e is UntrustedIdentityException) {
                reconcileFromServerLocked(peerId, "", DEVICE_ID, api)
            }
            runCatching { store.deleteSession(address) }
            val bundle = api.getBundle(peerId)
            SessionBuilder(store, address).process(bundle.toPreKeyBundle(bundle.deviceId))
            SessionCipher(store, address)
                .encrypt(text.toByteArray(Charsets.UTF_8))
                .serialize()
        }
    }

    /**
     * Encrypts [text] separately for every active peer device and for this
     * account's other linked devices (own-device sync). Returns an empty list
     * when the peer has no registered devices or every recipient device failed,
     * in which case callers fall back to the legacy single-ciphertext path.
     */
    fun encryptForDevices(
        selfId: Long,
        peerId: Long,
        text: String,
        api: ApiClient
    ): List<OutgoingEnvelope> = synchronized(lock) {
        val peerDevices = try {
            api.getUserDevices(peerId)
        } catch (e: Exception) {
            Log.w(TAG, "device list fetch failed for peer $peerId", e)
            emptyList()
        }
        if (peerDevices.isEmpty()) return emptyList()

        val envelopes = ArrayList<OutgoingEnvelope>()
        var recipientEncrypted = false
        for (device in peerDevices) {
            try {
                val ciphertext = encryptForDeviceLocked(
                    peerId, device.deviceId, device.signalDeviceId, text, api
                )
                envelopes.add(
                    OutgoingEnvelope(
                        userId = peerId,
                        deviceId = device.deviceId,
                        signalDeviceId = device.signalDeviceId,
                        ciphertextB64 = B64.encode(ciphertext)
                    )
                )
                recipientEncrypted = true
            } catch (e: Exception) {
                Log.w(TAG, "encrypt failed for peer $peerId device ${device.deviceId}", e)
            }
        }
        if (!recipientEncrypted) return emptyList()

        // Own-device sync: encrypt a copy for every other linked installation.
        if (selfId > 0) {
            val ownDeviceId = DeviceIdentity.of(appContext)
            val ownDevices = try {
                api.listDevices()
            } catch (e: Exception) {
                Log.w(TAG, "own device list fetch failed", e)
                emptyList()
            }
            for (device in ownDevices) {
                if (device.current || device.deviceId == ownDeviceId) continue
                try {
                    val ciphertext = encryptForDeviceLocked(
                        selfId, device.deviceId, device.signalDeviceId, text, api
                    )
                    envelopes.add(
                        OutgoingEnvelope(
                            userId = selfId,
                            deviceId = device.deviceId,
                            signalDeviceId = device.signalDeviceId,
                            ciphertextB64 = B64.encode(ciphertext)
                        )
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "own-device sync encrypt failed for ${device.deviceId}", e)
                }
            }
        }
        envelopes
    }

    /**
     * Encrypts [text] for one linked installation of [userId] (used for
     * history backfill to a newly linked own device). Must be called off the
     * main thread.
     */
    fun encryptForDevice(
        userId: Long,
        deviceIdString: String,
        signalDeviceId: Int,
        text: String,
        api: ApiClient
    ): ByteArray = synchronized(lock) {
        encryptForDeviceLocked(userId, deviceIdString, signalDeviceId, text, api)
    }

    private fun encryptForDeviceLocked(
        userId: Long,
        deviceIdString: String,
        signalDeviceId: Int,
        text: String,
        api: ApiClient
    ): ByteArray {
        val address = addressFor(userId, signalDeviceId)
        return try {
            if (!store.containsSession(address)) {
                bootstrapSession(userId, deviceIdString, signalDeviceId, api)
            }
            SessionCipher(store, address).encrypt(text.toByteArray(Charsets.UTF_8)).serialize()
        } catch (e: Exception) {
            // A stale session after the peer reinstalled cannot encrypt to the
            // new installation; rebuild once and retry. A pinned identity
            // mismatch (including one thrown while processing a PreKey bundle)
            // is first reconciled against the authenticated server directory so
            // a legitimate reinstall can proceed.
            Log.w(TAG, "encrypt failed for user $userId device $signalDeviceId; rebuilding session", e)
            if (e is UntrustedIdentityException) {
                reconcileFromServerLocked(userId, deviceIdString, signalDeviceId, api)
            }
            runCatching { store.deleteSession(address) }
            bootstrapSession(userId, deviceIdString, signalDeviceId, api)
            SessionCipher(store, address).encrypt(text.toByteArray(Charsets.UTF_8)).serialize()
        }
    }

    private fun bootstrapSession(
        userId: Long,
        deviceIdString: String,
        signalDeviceId: Int,
        api: ApiClient
    ) {
        val bundle = if (deviceIdString.isNotBlank()) {
            api.getBundleForDevice(userId, deviceIdString)
        } else {
            api.getBundle(userId)
        }
        val address = addressFor(userId, signalDeviceId)
        val remoteDeviceId = bundle.deviceId.takeIf { it > 0 } ?: signalDeviceId
        SessionBuilder(store, address).process(bundle.toPreKeyBundle(remoteDeviceId))
    }

    /** Decrypts a legacy single-device message (implicit libsignal device 1). */
    fun decrypt(peerId: Long, data: ByteArray): String? = decrypt(peerId, DEVICE_ID, data)

    /**
     * Decrypts a peer message from [senderSignalDeviceId]. Returns null when
     * the message was already processed (duplicate delivery) instead of
     * failing the whole sync.
     */
    fun decrypt(peerId: Long, senderSignalDeviceId: Int, data: ByteArray): String? = synchronized(lock) {
        val cipher = SessionCipher(store, addressFor(peerId, senderSignalDeviceId))

        // A message is either a PreKeySignalMessage (session bootstrap) or a
        // SignalMessage (established session). Trying the wrong parser first is
        // normal, but the fallback's "protobuf encoding was invalid" hides the
        // real cause, so keep the first failure for the log.
        var preKeyFailure: Exception? = null
        try {
            return String(cipher.decrypt(PreKeySignalMessage(data)), Charsets.UTF_8)
        } catch (duplicate: DuplicateMessageException) {
            return null
        } catch (e: Exception) {
            preKeyFailure = e
        }

        try {
            return String(cipher.decrypt(SignalMessage(data)), Charsets.UTF_8)
        } catch (duplicate: DuplicateMessageException) {
            return null
        } catch (e: Exception) {
            Log.e(
                TAG,
                "decrypt failed for peer $peerId device $senderSignalDeviceId " +
                    "(prekey: ${preKeyFailure?.javaClass?.simpleName}: ${preKeyFailure?.message}; " +
                    "signal: ${e.javaClass.simpleName}: ${e.message})"
            )
            // Preserve an identity rejection from the PreKey attempt instead of
            // masking it with the fallback parser's "invalid message" error, so
            // the caller can explicitly reconcile the changed peer identity.
            throw if (preKeyFailure is UntrustedIdentityException) preKeyFailure else e
        }
    }

    /**
     * True when the peer's server identity matches the one pinned locally, or
     * when nothing is pinned yet (first contact is trusted on use).
     */
    fun identityMatches(peerId: Long, serverIdentityKeyB64: String): Boolean =
        identityMatches(peerId, DEVICE_ID, serverIdentityKeyB64)

    fun identityMatches(
        peerId: Long,
        deviceId: Int,
        serverIdentityKeyB64: String
    ): Boolean = synchronized(lock) {
        val stored = store.getIdentity(addressFor(peerId, deviceId))
        val server = parseIdentityKey(serverIdentityKeyB64)
        when (IdentityMatchPolicy.evaluate(stored?.serialize(), server?.serialize())) {
            IdentityMatch.FIRST_SEEN, IdentityMatch.MATCH -> true
            IdentityMatch.MISMATCH, IdentityMatch.INVALID_SERVER_KEY -> false
        }
    }

    /**
     * Reconciles a server-advertised identity with the locally pinned key.
     *
     * A legitimate peer reinstall or sibling re-link changes the identity key.
     * The authenticated server directory is the authority for that change, so
     * an already-pinned mismatching key is explicitly replaced and the stale
     * session dropped. Returns true only when the pin actually changed; a
     * malformed key or unchanged identity is a no-op, preventing reset loops.
     */
    fun reconcilePeerIdentity(
        peerId: Long,
        deviceId: Int,
        serverIdentityKeyB64: String
    ): Boolean = synchronized(lock) {
        val address = addressFor(peerId, deviceId)
        val stored = store.getIdentity(address)
        val server = parseIdentityKey(serverIdentityKeyB64)
        if (IdentityMatchPolicy.evaluate(stored?.serialize(), server?.serialize()) != IdentityMatch.MISMATCH) {
            return false
        }
        val changed = store.replaceIdentity(address, server!!)
        if (changed) {
            runCatching { store.deleteSession(address) }
        }
        changed
    }

    private fun parseIdentityKey(b64: String): IdentityKey? =
        runCatching { IdentityKey(B64.decode(b64)) }.getOrNull()

    private fun reconcileFromServerLocked(
        userId: Long,
        deviceIdString: String,
        signalDeviceId: Int,
        api: ApiClient
    ) {
        val identities = runCatching { api.fetchIdentities(userId) }.getOrNull() ?: return
        val match = identities.firstOrNull { identity ->
            identity.signalDeviceId == signalDeviceId &&
                (deviceIdString.isBlank() || identity.deviceId == deviceIdString)
        } ?: identities.firstOrNull { identity ->
            deviceIdString.isNotBlank() && identity.deviceId == deviceIdString
        } ?: return
        reconcilePeerIdentity(userId, signalDeviceId, match.identityKey)
    }

    /**
     * Drops the session with [peerId] (one device) so the next send builds a
     * fresh one.
     */
    fun resetSession(peerId: Long, deviceId: Int = DEVICE_ID) = synchronized(lock) {
        runCatching { store.deleteSession(addressFor(peerId, deviceId)) }
    }

    /** Drops every device session for a peer (full reinstall reset). */
    fun resetPeer(peerId: Long) = synchronized(lock) {
        runCatching { store.deleteAllSessions(peerId.toString()) }
    }

    /**
     * Clears all peer sessions so the next send emits fresh PreKey messages.
     * Called when this installation's libsignal device id changes after a
     * remote logout + re-login, so peers learn the new sender device id.
     */
    fun resetAllSessions() = synchronized(lock) {
        runCatching { store.clearAllSessions() }
    }

    /**
     * Releases the SQLCipher handle so a restore can replace the database files.
     * After this the instance must not be used again.
     */
    fun close() = synchronized(lock) {
        runCatching { database.close() }
    }

    /** Flushes the write-ahead log so a file copy captures every committed page. */
    fun checkpoint() = synchronized(lock) {
        runCatching {
            database.openHelper.writableDatabase
                .query("PRAGMA wal_checkpoint(FULL)")
                .close()
        }
    }

    // ---------------------------------------------------------------------
    // Internal helpers
    // ---------------------------------------------------------------------

    private fun generateLocalKeys() {
        val identity = IdentityKeyPair.generate()
        store.initializeLocalIdentity(identity, KeyHelper.generateRegistrationId(false))

        val signedKeyPair = ECKeyPair.generate()
        val signedSignature = identity.privateKey.calculateSignature(
            signedKeyPair.publicKey.serialize()
        )
        val signedRecord = SignedPreKeyRecord(
            SIGNED_PRE_KEY_ID,
            System.currentTimeMillis(),
            signedKeyPair,
            signedSignature
        )

        val kyberKeyPair = KEMKeyPair.generate(KEMKeyType.KYBER_1024)
        val kyberPubSerialized = kyberKeyPair.publicKey.serialize()
        Log.d("SignalManager", "Kyber1024 publicKey.serialize() length: " + kyberPubSerialized.size)
        val kyberSignature = identity.privateKey.calculateSignature(
            kyberPubSerialized
        )
        val kyberRecord = KyberPreKeyRecord(
            KYBER_PRE_KEY_ID,
            System.currentTimeMillis(),
            kyberKeyPair,
            kyberSignature
        )

        store.storeSignedAndKyberPreKeysAtomically(
            SIGNED_PRE_KEY_ID,
            signedRecord,
            KYBER_PRE_KEY_ID,
            kyberRecord
        )

        store.replacePreKeysAtomically(
            (1..PRE_KEY_COUNT).map { id -> PreKeyRecord(id, ECKeyPair.generate()) }
        )
    }

    private fun publishKeys(api: ApiClient) {
        val deviceId = DeviceIdentity.of(appContext)
        val identity = store.getIdentityKeyPair()
        api.uploadIdentityKey(
            B64.encode(identity.publicKey.serialize()),
            store.getLocalRegistrationId(),
            deviceId
        )

        val signed = store.loadSignedPreKey(SIGNED_PRE_KEY_ID)
        api.uploadSignedPreKey(
            SIGNED_PRE_KEY_ID,
            B64.encode(signed.keyPair.publicKey.publicKeyBytes),
            B64.encode(signed.signature),
            deviceId
        )

        val kyber = store.loadKyberPreKey(KYBER_PRE_KEY_ID)
        val kyberPubSerialized = kyber.keyPair.publicKey.serialize()
        Log.d("SignalManager", "Kyber1024 stored publicKey.serialize() length: " + kyberPubSerialized.size)
        api.uploadKyberPreKey(
            KYBER_PRE_KEY_ID,
            B64.encode(kyberPubSerialized),
            B64.encode(kyber.signature),
            deviceId
        )

        api.uploadPreKeys(
            store.loadAllPreKeys().map { record ->
                record.id to B64.encode(record.keyPair.publicKey.publicKeyBytes)
            },
            deviceId
        )
    }

    private fun addressFor(peerId: Long, deviceId: Int = DEVICE_ID) =
        SignalProtocolAddress(peerId.toString(), deviceId)

    private fun BundleDto.toPreKeyBundle(deviceIdOverride: Int = deviceId): PreKeyBundle {
        val oneTime = oneTimePreKey
        return PreKeyBundle(
            registrationId,
            deviceIdOverride,
            oneTime?.keyId ?: PreKeyBundle.NULL_PRE_KEY_ID,
            oneTime?.let { ECPublicKey.fromPublicKeyBytes(B64.decode(it.publicKey)) },
            signedPreKey.keyId,
            ECPublicKey.fromPublicKeyBytes(B64.decode(signedPreKey.publicKey)),
            B64.decode(signedPreKey.signature.orEmpty()),
            IdentityKey(B64.decode(identityKey)),
            kyberPreKey.keyId,
            KEMPublicKey(B64.decode(kyberPreKey.publicKey)),
            B64.decode(kyberPreKey.signature.orEmpty())
        )
    }

    companion object {
        /**
         * libsignal device id (1..127), distinct from the installation's
         * server-side string device id. This app keeps a single logical device
         * per account, so the fixed value 1 matches the bundle the server
         * returns.
         */
        private const val TAG = "SignalManager"
        private const val DEVICE_ID = 1
        private const val SIGNED_PRE_KEY_ID = 1
        private const val KYBER_PRE_KEY_ID = 1
        private const val PRE_KEY_COUNT = 20
    }
}

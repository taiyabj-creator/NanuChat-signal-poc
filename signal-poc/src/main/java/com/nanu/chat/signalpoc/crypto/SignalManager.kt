package com.nanu.chat.signalpoc.crypto

import android.content.Context
import com.nanu.chat.signalpoc.net.ApiClient
import com.nanu.chat.signalpoc.net.ApiException
import com.nanu.chat.signalpoc.net.B64
import com.nanu.chat.signalpoc.net.BundleDto
import com.nanu.chat.signalpoc.store.KeystorePassphraseProvider
import com.nanu.chat.signalpoc.store.SignalProtocolDatabaseFactory
import com.nanu.chat.signalpoc.store.SignalProtocolStoreImpl
import org.signal.libsignal.protocol.DuplicateMessageException
import org.signal.libsignal.protocol.IdentityKey
import org.signal.libsignal.protocol.IdentityKeyPair
import org.signal.libsignal.protocol.SessionBuilder
import org.signal.libsignal.protocol.SessionCipher
import org.signal.libsignal.protocol.SignalProtocolAddress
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
        try {
            publishKeys(api)
        } catch (e: ApiException) {
            if (e.status == 409) {
                throw IllegalStateException(
                    "This account is already registered to a different installation. " +
                        "Reinstalling is not supported in this release.",
                    e
                )
            }
            throw e
        }
    }

    fun hasSession(peerId: Long): Boolean = synchronized(lock) {
        store.containsSession(addressFor(peerId))
    }

    /** Encrypts [text] for [peerId], establishing the session on first use. */
    fun encrypt(peerId: Long, text: String, api: ApiClient): ByteArray = synchronized(lock) {
        val address = addressFor(peerId)
        if (!store.containsSession(address)) {
            val bundle = api.getBundle(peerId)
            SessionBuilder(store, address).process(bundle.toPreKeyBundle())
        }
        SessionCipher(store, address)
            .encrypt(text.toByteArray(Charsets.UTF_8))
            .serialize()
    }

    /**
     * Decrypts a peer message. Returns null when the message was already
     * processed (duplicate delivery) instead of failing the whole sync.
     */
    fun decrypt(peerId: Long, data: ByteArray): String? = synchronized(lock) {
        val cipher = SessionCipher(store, addressFor(peerId))
        try {
            String(cipher.decrypt(PreKeySignalMessage(data)), Charsets.UTF_8)
        } catch (duplicate: DuplicateMessageException) {
            null
        } catch (preKeyFailure: Exception) {
            try {
                String(cipher.decrypt(SignalMessage(data)), Charsets.UTF_8)
            } catch (duplicate: DuplicateMessageException) {
                null
            }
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
        android.util.Log.d("SignalManager", "Kyber1024 publicKey.serialize() length: " + kyberPubSerialized.size)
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
        val identity = store.getIdentityKeyPair()
        api.uploadIdentityKey(
            B64.encode(identity.publicKey.serialize()),
            store.getLocalRegistrationId()
        )

        val signed = store.loadSignedPreKey(SIGNED_PRE_KEY_ID)
        api.uploadSignedPreKey(
            SIGNED_PRE_KEY_ID,
            B64.encode(signed.keyPair.publicKey.publicKeyBytes),
            B64.encode(signed.signature)
        )

        val kyber = store.loadKyberPreKey(KYBER_PRE_KEY_ID)
        val kyberPubSerialized = kyber.keyPair.publicKey.serialize()
        android.util.Log.d("SignalManager", "Kyber1024 stored publicKey.serialize() length: " + kyberPubSerialized.size)
        api.uploadKyberPreKey(
            KYBER_PRE_KEY_ID,
            B64.encode(kyberPubSerialized),
            B64.encode(kyber.signature)
        )

        api.uploadPreKeys(
            store.loadAllPreKeys().map { record ->
                record.id to B64.encode(record.keyPair.publicKey.publicKeyBytes)
            }
        )
    }

    private fun addressFor(peerId: Long) = SignalProtocolAddress(peerId.toString(), DEVICE_ID)

    private fun BundleDto.toPreKeyBundle(): PreKeyBundle {
        val oneTime = oneTimePreKey
        return PreKeyBundle(
            registrationId,
            deviceId,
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
        private const val DEVICE_ID = 1
        private const val SIGNED_PRE_KEY_ID = 1
        private const val KYBER_PRE_KEY_ID = 1
        private const val PRE_KEY_COUNT = 20
    }
}

package com.nanu.chat.signalpoc.store

import com.nanu.chat.signalpoc.store.db.KyberBaseKeySeenEntity
import com.nanu.chat.signalpoc.store.db.KyberPreKeyEntity
import com.nanu.chat.signalpoc.store.db.KyberPreKeyUsedEntity
import com.nanu.chat.signalpoc.store.db.LocalIdentityEntity
import com.nanu.chat.signalpoc.store.db.PreKeyEntity
import com.nanu.chat.signalpoc.store.db.SenderKeyEntity
import com.nanu.chat.signalpoc.store.db.SessionEntity
import com.nanu.chat.signalpoc.store.db.SignalProtocolDatabase
import com.nanu.chat.signalpoc.store.db.SignedPreKeyEntity
import com.nanu.chat.signalpoc.store.db.TrustedIdentityEntity
import org.signal.libsignal.protocol.IdentityKey
import org.signal.libsignal.protocol.IdentityKeyPair
import org.signal.libsignal.protocol.InvalidKeyIdException
import org.signal.libsignal.protocol.InvalidMessageException
import org.signal.libsignal.protocol.NoSessionException
import org.signal.libsignal.protocol.ReusedBaseKeyException
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.ecc.ECPublicKey
import org.signal.libsignal.protocol.groups.state.SenderKeyRecord
import org.signal.libsignal.protocol.state.IdentityKeyStore
import org.signal.libsignal.protocol.state.KyberPreKeyRecord
import org.signal.libsignal.protocol.state.PreKeyRecord
import org.signal.libsignal.protocol.state.SessionRecord
import org.signal.libsignal.protocol.state.SignalProtocolStore
import org.signal.libsignal.protocol.state.SignedPreKeyRecord
import java.util.UUID

/**
 * Fully persistent implementation of libsignal 0.86.5's [SignalProtocolStore],
 * backed by the encrypted Room/SQLCipher database.
 *
 * Serialization contract (each verified against libsignal 0.86.5 bytecode):
 *   - [PreKeyRecord.serialize] / `PreKeyRecord(byte[])`
 *   - [SignedPreKeyRecord.serialize] / `SignedPreKeyRecord(byte[])`
 *   - [KyberPreKeyRecord.serialize] / `KyberPreKeyRecord(byte[])`
 *   - [SessionRecord.serialize] / `SessionRecord(byte[])`
 *   - [SenderKeyRecord.serialize] / `SenderKeyRecord(byte[])`
 *   - [IdentityKeyPair.serialize] / `IdentityKeyPair(byte[])`
 *   - [IdentityKey.serialize] / `IdentityKey(byte[])`
 *
 * Trust model mirrors the verified `InMemoryIdentityKeyStore` (0.86.5):
 * trust-on-first-use. An unseen address is trusted; a stored identity must
 * match byte-for-byte or it is treated as untrusted (callers must then prompt).
 *
 * Kyber reuse detection mirrors `InMemoryKyberPreKeyStore`: the "used" set and
 * the `baseKeysSeen` map are persisted, so [markKyberPreKeyUsed] still throws
 * [ReusedBaseKeyException] after a process restart.
 *
 * SECURITY: no method logs key bytes, addresses' key material or records.
 */
class SignalProtocolStoreImpl(
    private val database: SignalProtocolDatabase
) : SignalProtocolStore {

    // ---------------------------------------------------------------------
    // IdentityKeyStore
    // ---------------------------------------------------------------------

    private val identities = TrustedIdentityRegistry(
        object : TrustedIdentityTable {
            override fun find(name: String, deviceId: Int): TrustedIdentityEntity? =
                database.trustedIdentityDao().find(name, deviceId)

            override fun upsert(entity: TrustedIdentityEntity) {
                database.trustedIdentityDao().upsert(entity)
            }
        }
    )

    override fun getIdentityKeyPair(): IdentityKeyPair {
        val entity = database.localIdentityDao().load()
            ?: throw IllegalStateException("Signal store not initialized: local identity missing")
        return IdentityKeyPair(entity.identityKeyPair)
    }

    override fun getLocalRegistrationId(): Int {
        val entity = database.localIdentityDao().load()
            ?: throw IllegalStateException("Signal store not initialized: registration id missing")
        return entity.registrationId
    }

    override fun saveIdentity(
        address: SignalProtocolAddress,
        identityKey: IdentityKey
    ): IdentityKeyStore.IdentityChange {
        return when (identities.save(address.name, address.deviceId, identityKey.serialize())) {
            IdentityPinResult.NEW, IdentityPinResult.UNCHANGED ->
                IdentityKeyStore.IdentityChange.NEW_OR_UNCHANGED
            IdentityPinResult.REPLACED ->
                IdentityKeyStore.IdentityChange.REPLACED_EXISTING
        }
    }

    override fun isTrustedIdentity(
        address: SignalProtocolAddress,
        identityKey: IdentityKey,
        direction: IdentityKeyStore.Direction
    ): Boolean {
        // Strict TOFU: an unseen address is trusted, a pinned key must match
        // byte-for-byte. A changed key is only accepted through
        // [replaceIdentity] after SignalManager reconciles the authenticated
        // server directory and drops the stale session (peer reinstall/re-link).
        return identities.isTrusted(address.name, address.deviceId, identityKey.serialize())
    }

    /**
     * Explicitly pins a changed identity key for [address]. Callers must drop
     * the old session for the address so the next exchange negotiates a fresh
     * PreKey session without ever encrypting against the old key.
     */
    fun replaceIdentity(address: SignalProtocolAddress, identityKey: IdentityKey): Boolean =
        identities.replace(address.name, address.deviceId, identityKey.serialize())

    override fun getIdentity(address: SignalProtocolAddress): IdentityKey? =
        database.trustedIdentityDao().find(address.name, address.deviceId)
            ?.let { IdentityKey(it.identityKey) }

    fun isInitialized(): Boolean = database.localIdentityDao().load() != null

    /**
     * Persists the local identity key pair and registration id as one row.
     * Idempotent: calling again rebuilds the single bootstrap row.
     */
    fun initializeLocalIdentity(identityKeyPair: IdentityKeyPair, registrationId: Int) {
        require(registrationId > 0) { "registrationId must be positive" }
        database.localIdentityDao().upsert(
            LocalIdentityEntity(
                id = LOCAL_IDENTITY_ROW_ID,
                identityKeyPair = identityKeyPair.serialize(),
                registrationId = registrationId
            )
        )
    }

    // ---------------------------------------------------------------------
    // PreKeyStore
    // ---------------------------------------------------------------------

    @Throws(InvalidKeyIdException::class)
    override fun loadPreKey(preKeyId: Int): PreKeyRecord {
        val bytes = database.preKeyDao().find(preKeyId)?.record
            ?: throw InvalidKeyIdException("No such prekey record: $preKeyId")
        return decode(bytes, preKeyId) { PreKeyRecord(it) }
    }

    override fun storePreKey(preKeyId: Int, record: PreKeyRecord) {
        database.preKeyDao().upsert(PreKeyEntity(prekeyId = preKeyId, record = record.serialize()))
    }

    override fun containsPreKey(preKeyId: Int): Boolean = database.preKeyDao().exists(preKeyId)

    override fun removePreKey(preKeyId: Int) {
        database.preKeyDao().delete(preKeyId)
    }

    // ---------------------------------------------------------------------
    // SignedPreKeyStore
    // ---------------------------------------------------------------------

    @Throws(InvalidKeyIdException::class)
    override fun loadSignedPreKey(preKeyId: Int): SignedPreKeyRecord {
        val bytes = database.signedPreKeyDao().find(preKeyId)?.record
            ?: throw InvalidKeyIdException("No such signed prekey record: $preKeyId")
        return decode(bytes, preKeyId) { SignedPreKeyRecord(it) }
    }

    override fun loadSignedPreKeys(): List<SignedPreKeyRecord> =
        database.signedPreKeyDao().loadAll().mapNotNull { entity ->
            runCatching { SignedPreKeyRecord(entity.record) }.getOrNull()
        }

    override fun storeSignedPreKey(preKeyId: Int, record: SignedPreKeyRecord) {
        database.signedPreKeyDao().upsert(
            SignedPreKeyEntity(
                prekeyId = preKeyId,
                timestamp = record.timestamp,
                record = record.serialize()
            )
        )
    }

    override fun containsSignedPreKey(preKeyId: Int): Boolean =
        database.signedPreKeyDao().exists(preKeyId)

    override fun removeSignedPreKey(preKeyId: Int) {
        database.signedPreKeyDao().delete(preKeyId)
    }

    // ---------------------------------------------------------------------
    // KyberPreKeyStore
    // ---------------------------------------------------------------------

    @Throws(InvalidKeyIdException::class)
    override fun loadKyberPreKey(preKeyId: Int): KyberPreKeyRecord {
        val bytes = database.kyberPreKeyDao().find(preKeyId)?.record
            ?: throw InvalidKeyIdException("No such kyber prekey record: $preKeyId")
        return decode(bytes, preKeyId) { KyberPreKeyRecord(it) }
    }

    override fun loadKyberPreKeys(): List<KyberPreKeyRecord> =
        database.kyberPreKeyDao().loadAll().mapNotNull { entity ->
            runCatching { KyberPreKeyRecord(entity.record) }.getOrNull()
        }

    override fun storeKyberPreKey(preKeyId: Int, record: KyberPreKeyRecord) {
        database.kyberPreKeyDao().upsert(
            KyberPreKeyEntity(
                prekeyId = preKeyId,
                timestamp = record.timestamp,
                record = record.serialize()
            )
        )
    }

    override fun containsKyberPreKey(preKeyId: Int): Boolean =
        database.kyberPreKeyDao().exists(preKeyId)

    @Throws(ReusedBaseKeyException::class)
    override fun markKyberPreKeyUsed(
        kyberPreKeyId: Int,
        signedPreKeyId: Int,
        baseKey: ECPublicKey
    ) {
        val dao = database.kyberPreKeyDao()
        val inserted = dao.insertBaseKeySeen(
            KyberBaseKeySeenEntity(
                kyberId = kyberPreKeyId,
                signedPreKeyId = signedPreKeyId,
                baseKey = baseKey.serialize()
            )
        )
        dao.markUsed(KyberPreKeyUsedEntity(kyberId = kyberPreKeyId))
        if (inserted == -1L) {
            throw ReusedBaseKeyException("Base key reuse detected")
        }
    }

    fun hasKyberPreKeyBeenUsed(kyberPreKeyId: Int): Boolean =
        database.kyberPreKeyDao().isKyberPreKeyUsed(kyberPreKeyId)

    // ---------------------------------------------------------------------
    // SessionStore
    // ---------------------------------------------------------------------

    override fun loadSession(address: SignalProtocolAddress): SessionRecord? =
        database.sessionDao().find(address.name, address.deviceId)?.record?.let { bytes ->
            runCatching { SessionRecord(bytes) }.getOrNull()
        }

    @Throws(NoSessionException::class)
    override fun loadExistingSessions(addresses: List<SignalProtocolAddress>): List<SessionRecord> {
        val records = ArrayList<SessionRecord>(addresses.size)
        for (address in addresses) {
            val entity = database.sessionDao().find(address.name, address.deviceId)
                ?: throw NoSessionException(address, "No session for $address")
            records += SessionRecord(entity.record)
        }
        return records
    }

    override fun getSubDeviceSessions(name: String): List<Int> =
        database.sessionDao().findAllForName(name)
            .filter { it.deviceId != DEFAULT_DEVICE_ID }
            .map { it.deviceId }
            .distinct()

    override fun storeSession(address: SignalProtocolAddress, record: SessionRecord) {
        database.sessionDao().upsert(
            SessionEntity(
                name = address.name,
                deviceId = address.deviceId,
                record = record.serialize()
            )
        )
    }

    override fun containsSession(address: SignalProtocolAddress): Boolean =
        database.sessionDao().exists(address.name, address.deviceId)

    override fun deleteSession(address: SignalProtocolAddress) {
        database.sessionDao().delete(address.name, address.deviceId)
    }

    override fun deleteAllSessions(name: String) {
        database.sessionDao().deleteAllForName(name)
    }

    /** Drops every stored Signal session (used when this device's id changes). */
    fun clearAllSessions() {
        database.sessionDao().deleteAll()
    }

    // ---------------------------------------------------------------------
    // SenderKeyStore
    // ---------------------------------------------------------------------

    override fun storeSenderKey(
        sender: SignalProtocolAddress,
        distributionId: UUID,
        record: SenderKeyRecord
    ) {
        database.senderKeyDao().upsert(
            SenderKeyEntity(
                name = sender.name,
                deviceId = sender.deviceId,
                distributionId = distributionId.toString(),
                record = record.serialize()
            )
        )
    }

    override fun loadSenderKey(
        sender: SignalProtocolAddress,
        distributionId: UUID
    ): SenderKeyRecord? =
        database.senderKeyDao().find(sender.name, sender.deviceId, distributionId.toString())
            ?.let { entity ->
                if (entity.record.isEmpty()) null else SenderKeyRecord(entity.record)
            }

    // ---------------------------------------------------------------------
    // Transactional helpers (requirement 2 + 10)
    // ---------------------------------------------------------------------

    /** Atomically writes a full one-time prekey batch (all-or-nothing). */
    fun replacePreKeysAtomically(records: List<PreKeyRecord>) {
        database.runInTransaction {
            val dao = database.preKeyDao()
            records.forEach { record -> dao.upsert(PreKeyEntity(record.id, record.serialize())) }
        }
    }

    /** Loads every stored one-time prekey so they can be re-published to the server. */
    fun loadAllPreKeys(): List<PreKeyRecord> =
        database.preKeyDao().loadAll().mapNotNull { entity ->
            runCatching { PreKeyRecord(entity.record) }.getOrNull()
        }

    /** Atomically persists a signed prekey together with its Kyber counterpart. */
    fun storeSignedAndKyberPreKeysAtomically(
        signedPreKeyId: Int,
        signedPreKeyRecord: SignedPreKeyRecord,
        kyberPreKeyId: Int,
        kyberPreKeyRecord: KyberPreKeyRecord
    ) {
        database.runInTransaction {
            storeSignedPreKey(signedPreKeyId, signedPreKeyRecord)
            storeKyberPreKey(kyberPreKeyId, kyberPreKeyRecord)
        }
    }

    /**
     * Atomically stores a trusted identity and a session record for the same
     * address. Either both land or neither does (rollback on failure).
     */
    fun storeIdentityAndSessionAtomically(
        address: SignalProtocolAddress,
        identityKey: IdentityKey,
        sessionRecord: SessionRecord
    ) {
        database.runInTransaction {
            saveIdentity(address, identityKey)
            storeSession(address, sessionRecord)
        }
    }

    /** Deletes every Signal Protocol record (recovery path; POC helper). */
    fun clearAll() {
        database.runInTransaction {
            val db = database.openHelper.writableDatabase
            for (table in ALL_TABLES) {
                db.execSQL("DELETE FROM $table")
            }
        }
    }

    private fun <T> decode(bytes: ByteArray, id: Int, factory: (ByteArray) -> T): T =
        try {
            factory(bytes)
        } catch (e: InvalidMessageException) {
            throw InvalidKeyIdException("Corrupt record for key id $id")
        }

    companion object {
        private const val LOCAL_IDENTITY_ROW_ID = 1
        private const val DEFAULT_DEVICE_ID = 1

        private val ALL_TABLES = listOf(
            "identity_keys_local",
            "trusted_identities",
            "prekeys_local",
            "signed_prekeys_local",
            "kyber_prekeys_local",
            "kyber_prekey_used_local",
            "kyber_base_keys_seen_local",
            "sessions_local",
            "sender_keys_local"
        )
    }
}

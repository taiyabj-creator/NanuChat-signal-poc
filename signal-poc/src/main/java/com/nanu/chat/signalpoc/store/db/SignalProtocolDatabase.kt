package com.nanu.chat.signalpoc.store.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase

/**
 * DAOs for the persistent Signal Protocol store.
 *
 * All accessors are synchronous (blocking) because `SignalProtocolStore` is a
 * synchronous interface. Room refuses main-thread queries unless explicitly
 * allowed; this store must therefore be used from a background thread, which
 * matches how libsignal is driven in production.
 */
@Dao
interface LocalIdentityDao {

    @Query("SELECT * FROM identity_keys_local WHERE id = 1")
    fun load(): LocalIdentityEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsert(entity: LocalIdentityEntity)
}

@Dao
interface TrustedIdentityDao {

    @Query("SELECT * FROM trusted_identities WHERE name = :name AND device_id = :deviceId")
    fun find(name: String, deviceId: Int): TrustedIdentityEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsert(entity: TrustedIdentityEntity)
}

@Dao
interface PreKeyDao {

    @Query("SELECT * FROM prekeys_local WHERE prekey_id = :prekeyId")
    fun find(prekeyId: Int): PreKeyEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM prekeys_local WHERE prekey_id = :prekeyId)")
    fun exists(prekeyId: Int): Boolean

    @Query("SELECT * FROM prekeys_local ORDER BY prekey_id ASC")
    fun loadAll(): List<PreKeyEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsert(entity: PreKeyEntity)

    @Query("DELETE FROM prekeys_local WHERE prekey_id = :prekeyId")
    fun delete(prekeyId: Int)
}

@Dao
interface SignedPreKeyDao {

    @Query("SELECT * FROM signed_prekeys_local WHERE prekey_id = :prekeyId")
    fun find(prekeyId: Int): SignedPreKeyEntity?

    @Query("SELECT * FROM signed_prekeys_local ORDER BY prekey_id ASC")
    fun loadAll(): List<SignedPreKeyEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM signed_prekeys_local WHERE prekey_id = :prekeyId)")
    fun exists(prekeyId: Int): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsert(entity: SignedPreKeyEntity)

    @Query("DELETE FROM signed_prekeys_local WHERE prekey_id = :prekeyId")
    fun delete(prekeyId: Int)
}

@Dao
interface KyberPreKeyDao {

    @Query("SELECT * FROM kyber_prekeys_local WHERE prekey_id = :prekeyId")
    fun find(prekeyId: Int): KyberPreKeyEntity?

    @Query("SELECT * FROM kyber_prekeys_local ORDER BY prekey_id ASC")
    fun loadAll(): List<KyberPreKeyEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM kyber_prekeys_local WHERE prekey_id = :prekeyId)")
    fun exists(prekeyId: Int): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsert(entity: KyberPreKeyEntity)

    @Query("DELETE FROM kyber_prekeys_local WHERE prekey_id = :prekeyId")
    fun delete(prekeyId: Int)

    @Query("SELECT EXISTS(SELECT 1 FROM kyber_prekey_used_local WHERE kyber_id = :kyberId)")
    fun isKyberPreKeyUsed(kyberId: Int): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun markUsed(entity: KyberPreKeyUsedEntity)

    /**
     * Returns the new row id, or -1 when the (kyberId, signedPreKeyId, baseKey)
     * triple already exists. Used to mirror libsignal's `baseKeysSeen` reuse
     * detection without throwing from SQL.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertBaseKeySeen(entity: KyberBaseKeySeenEntity): Long
}

@Dao
interface SessionDao {

    @Query("SELECT * FROM sessions_local WHERE name = :name AND device_id = :deviceId")
    fun find(name: String, deviceId: Int): SessionEntity?

    @Query("SELECT * FROM sessions_local WHERE name = :name")
    fun findAllForName(name: String): List<SessionEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM sessions_local WHERE name = :name AND device_id = :deviceId)")
    fun exists(name: String, deviceId: Int): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsert(entity: SessionEntity)

    @Query("DELETE FROM sessions_local WHERE name = :name AND device_id = :deviceId")
    fun delete(name: String, deviceId: Int)

    @Query("DELETE FROM sessions_local WHERE name = :name")
    fun deleteAllForName(name: String)

    @Query("DELETE FROM sessions_local")
    fun deleteAll()
}

@Dao
interface SenderKeyDao {

    @Query(
        "SELECT * FROM sender_keys_local " +
            "WHERE name = :name AND device_id = :deviceId AND distribution_id = :distributionId"
    )
    fun find(name: String, deviceId: Int, distributionId: String): SenderKeyEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsert(entity: SenderKeyEntity)
}

/**
 * SQLCipher-backed Room database holding Signal Protocol state.
 *
 * Encryption is applied by the `SupportFactory` supplied at build time (see
 * [com.nanu.chat.signalpoc.store.SignalProtocolDatabaseFactory]); the passphrase
 * itself never lives inside this database.
 */
@Database(
    entities = [
        LocalIdentityEntity::class,
        TrustedIdentityEntity::class,
        PreKeyEntity::class,
        SignedPreKeyEntity::class,
        KyberPreKeyEntity::class,
        KyberPreKeyUsedEntity::class,
        KyberBaseKeySeenEntity::class,
        SessionEntity::class,
        SenderKeyEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class SignalProtocolDatabase : RoomDatabase() {

    abstract fun localIdentityDao(): LocalIdentityDao
    abstract fun trustedIdentityDao(): TrustedIdentityDao
    abstract fun preKeyDao(): PreKeyDao
    abstract fun signedPreKeyDao(): SignedPreKeyDao
    abstract fun kyberPreKeyDao(): KyberPreKeyDao
    abstract fun sessionDao(): SessionDao
    abstract fun senderKeyDao(): SenderKeyDao
}

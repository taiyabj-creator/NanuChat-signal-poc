package com.nanu.chat.signalpoc.store.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room entities for the persistent Signal Protocol store (POC).
 *
 * Table names follow ENCRYPTION_SPECIFICATION.md section 1.6 where defined:
 *   identity_keys_local, trusted_identities, prekeys_local,
 *   signed_prekeys_local, sessions_local (plus tables the spec did not
 *   enumerate yet: sender keys, Kyber prekeys and Kyber-reuse-tracking).
 *
 * All `*_blob` columns hold libsignal protobuf records produced by the
 * verified `serialize()` APIs of libsignal 0.86.5. Blobs include PRIVATE key
 * material for local records; they must never be logged.
 */

/** Single row (id = 1): local identity key pair + local registration id. */
@Entity(tableName = "identity_keys_local")
data class LocalIdentityEntity(
    @PrimaryKey val id: Int,
    @ColumnInfo(name = "identity_key_pair", typeAffinity = ColumnInfo.BLOB)
    val identityKeyPair: ByteArray,
    @ColumnInfo(name = "registration_id")
    val registrationId: Int
)

/** One row per trusted remote identity, keyed by protocol address. */
@Entity(
    tableName = "trusted_identities",
    primaryKeys = ["name", "device_id"],
    indices = [Index(value = ["name"])]
)
data class TrustedIdentityEntity(
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "device_id") val deviceId: Int,
    @ColumnInfo(name = "identity_key", typeAffinity = ColumnInfo.BLOB) val identityKey: ByteArray,
    @ColumnInfo(name = "first_seen_at") val firstSeenAt: Long
)

/** One-time prekeys. Primary key is the Signal prekey id (duplicate id replaces). */
@Entity(tableName = "prekeys_local")
data class PreKeyEntity(
    @PrimaryKey @ColumnInfo(name = "prekey_id") val prekeyId: Int,
    @ColumnInfo(name = "record_blob", typeAffinity = ColumnInfo.BLOB) val record: ByteArray
)

/** Signed prekeys with the creation timestamp carried by the record. */
@Entity(tableName = "signed_prekeys_local")
data class SignedPreKeyEntity(
    @PrimaryKey @ColumnInfo(name = "prekey_id") val prekeyId: Int,
    @ColumnInfo(name = "timestamp") val timestamp: Long,
    @ColumnInfo(name = "record_blob", typeAffinity = ColumnInfo.BLOB) val record: ByteArray
)

/** Kyber (post-quantum) prekey records. */
@Entity(tableName = "kyber_prekeys_local")
data class KyberPreKeyEntity(
    @PrimaryKey @ColumnInfo(name = "prekey_id") val prekeyId: Int,
    @ColumnInfo(name = "timestamp") val timestamp: Long,
    @ColumnInfo(name = "record_blob", typeAffinity = ColumnInfo.BLOB) val record: ByteArray
)

/** Marked-as-used Kyber prekey ids (mirrors libsignal's in-memory `used` set). */
@Entity(tableName = "kyber_prekey_used_local")
data class KyberPreKeyUsedEntity(
    @PrimaryKey @ColumnInfo(name = "kyber_id") val kyberId: Int
)

/**
 * Base keys already seen per (kyber id, signed prekey id) pair — persistent
 * mirror of libsignal's `baseKeysSeen` map used by markKyberPreKeyUsed to
 * detect ReusedBaseKeyException conditions.
 */
@Entity(
    tableName = "kyber_base_keys_seen_local",
    primaryKeys = ["kyber_id", "signed_prekey_id", "base_key"]
)
data class KyberBaseKeySeenEntity(
    @ColumnInfo(name = "kyber_id") val kyberId: Int,
    @ColumnInfo(name = "signed_prekey_id") val signedPreKeyId: Int,
    @ColumnInfo(name = "base_key", typeAffinity = ColumnInfo.BLOB) val baseKey: ByteArray
)

/** Session ratchet state, keyed by protocol address. */
@Entity(
    tableName = "sessions_local",
    primaryKeys = ["name", "device_id"],
    indices = [Index(value = ["name"])]
)
data class SessionEntity(
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "device_id") val deviceId: Int,
    @ColumnInfo(name = "record_blob", typeAffinity = ColumnInfo.BLOB) val record: ByteArray
)

/** Sender-key (group) state, keyed by address + distribution UUID. */
@Entity(
    tableName = "sender_keys_local",
    primaryKeys = ["name", "device_id", "distribution_id"]
)
data class SenderKeyEntity(
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "device_id") val deviceId: Int,
    @ColumnInfo(name = "distribution_id") val distributionId: String,
    @ColumnInfo(name = "record_blob", typeAffinity = ColumnInfo.BLOB) val record: ByteArray
)

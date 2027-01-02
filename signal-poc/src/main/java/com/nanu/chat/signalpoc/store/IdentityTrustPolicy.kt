package com.nanu.chat.signalpoc.store

import com.nanu.chat.signalpoc.store.db.TrustedIdentityEntity

/** Minimal view of the trusted identity table so the trust rules are unit-testable. */
interface TrustedIdentityTable {
    fun find(name: String, deviceId: Int): TrustedIdentityEntity?
    fun upsert(entity: TrustedIdentityEntity)
}

/** Result of pinning an identity key for an address. */
enum class IdentityPinResult {
    /** No key was pinned before; the presented key is now pinned. */
    NEW,
    /** The presented key matches the already pinned key. */
    UNCHANGED,
    /** A different key was already pinned; the pin was replaced explicitly. */
    REPLACED
}

/** How a server-advertised identity relates to the locally pinned one. */
enum class IdentityMatch {
    /** Nothing pinned yet; first contact is trusted on use (TOFU). */
    FIRST_SEEN,
    /** Server key matches the pinned key. */
    MATCH,
    /** Server key differs from the pinned key. */
    MISMATCH,
    /** Server supplied no decodable key; never treat this as a match. */
    INVALID_SERVER_KEY
}

object IdentityMatchPolicy {
    fun evaluate(storedKey: ByteArray?, serverKey: ByteArray?): IdentityMatch {
        // A malformed/missing server key is never treated as a match, even on
        // first contact, so it can neither overwrite a pin nor hide a change.
        if (serverKey == null) return IdentityMatch.INVALID_SERVER_KEY
        if (storedKey == null) return IdentityMatch.FIRST_SEEN
        return if (storedKey.contentEquals(serverKey)) {
            IdentityMatch.MATCH
        } else {
            IdentityMatch.MISMATCH
        }
    }
}

/**
 * Trust-on-first-use identity registry used by the persistent Signal store.
 *
 * - First contact for an address is trusted and pinned.
 * - A matching key is trusted.
 * - A mismatched key is rejected by [isTrusted] so libsignal raises
 *   `UntrustedIdentityException` instead of silently replacing a pinned key.
 * - A legitimate reinstall/re-link is accepted only through the explicit
 *   [replace] path after the app has independently read the changed identity
 *   from the authenticated server and dropped the stale session.
 */
class TrustedIdentityRegistry(
    private val table: TrustedIdentityTable,
    private val now: () -> Long = { System.currentTimeMillis() }
) {

    fun find(name: String, deviceId: Int): TrustedIdentityEntity? =
        table.find(name, deviceId)

    fun isTrusted(name: String, deviceId: Int, presentedKey: ByteArray): Boolean {
        val stored = table.find(name, deviceId)?.identityKey ?: return true
        return stored.contentEquals(presentedKey)
    }

    /** Used by libsignal's saveIdentity. Does not implicitly trust a changed key. */
    fun save(name: String, deviceId: Int, identityKey: ByteArray): IdentityPinResult {
        val existing = table.find(name, deviceId)
        val result = when {
            existing == null -> IdentityPinResult.NEW
            existing.identityKey.contentEquals(identityKey) -> IdentityPinResult.UNCHANGED
            else -> IdentityPinResult.REPLACED
        }
        if (result != IdentityPinResult.UNCHANGED) {
            table.upsert(
                TrustedIdentityEntity(
                    name = name,
                    deviceId = deviceId,
                    identityKey = identityKey,
                    firstSeenAt = if (result == IdentityPinResult.NEW) now() else existing!!.firstSeenAt
                )
            )
        }
        return result
    }

    /**
     * Explicitly accepts an independently verified server identity for an
     * already-pinned address. Returns true only when the pinned key actually
     * changed; repeating the same server key is a no-op so reconciliation
     * cannot reset a session in a loop.
     */
    fun replace(name: String, deviceId: Int, identityKey: ByteArray): Boolean {
        val existing = table.find(name, deviceId) ?: return false
        if (existing.identityKey.contentEquals(identityKey)) return false
        table.upsert(
            TrustedIdentityEntity(
                name = name,
                deviceId = deviceId,
                identityKey = identityKey,
                firstSeenAt = now()
            )
        )
        return true
    }
}

package com.nanu.chat.signalpoc.store

import com.nanu.chat.signalpoc.store.db.TrustedIdentityEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Covers the TOFU/change-detection rules used by SignalProtocolStoreImpl.
 * A changed identity key must be rejected until it is explicitly re-pinned
 * from the authenticated server directory, and re-pinning must be idempotent
 * so reconciliation cannot reset sessions in a loop.
 */
class IdentityTrustPolicyTest {

    private class FakeTable : TrustedIdentityTable {
        val rows = mutableMapOf<Pair<String, Int>, TrustedIdentityEntity>()

        override fun find(name: String, deviceId: Int): TrustedIdentityEntity? =
            rows[name to deviceId]

        override fun upsert(entity: TrustedIdentityEntity) {
            rows[entity.name to entity.deviceId] = entity
        }
    }

    private val keyA = byteArrayOf(1, 2, 3, 4)
    private val keyB = byteArrayOf(9, 8, 7, 6)

    @Test
    fun `first use is trusted and pinned, matching key stays trusted`() {
        val table = FakeTable()
        val registry = TrustedIdentityRegistry(table) { 100L }

        assertTrue(registry.isTrusted("peer", 1, keyA))
        assertEquals(IdentityPinResult.NEW, registry.save("peer", 1, keyA))
        assertEquals(100L, table.rows["peer" to 1]?.firstSeenAt)
        assertTrue(registry.isTrusted("peer", 1, keyA))
        assertEquals(IdentityPinResult.UNCHANGED, registry.save("peer", 1, keyA))
    }

    @Test
    fun `changed key is rejected before a trusted save replaces the pin`() {
        val table = FakeTable()
        val registry = TrustedIdentityRegistry(table) { 100L }
        registry.save("peer", 1, keyA)

        // libsignal checks isTrustedIdentity before calling saveIdentity, so a
        // changed key is rejected and the old pin stays in place.
        assertFalse(registry.isTrusted("peer", 1, keyB))
        assertEquals(keyA.toList(), table.rows["peer" to 1]?.identityKey?.toList())
        // If a save does happen after trust was established, it reports the
        // replacement so the caller can react.
        assertEquals(IdentityPinResult.REPLACED, registry.save("peer", 1, keyB))
        assertTrue(registry.isTrusted("peer", 1, keyB))
    }

    @Test
    fun `explicit replace accepts change once and cannot loop`() {
        val table = FakeTable()
        var now = 100L
        val registry = TrustedIdentityRegistry(table) { now }
        registry.save("peer", 1, keyA)

        now = 200L
        assertTrue(registry.replace("peer", 1, keyB))
        assertEquals(200L, table.rows["peer" to 1]?.firstSeenAt)
        assertTrue(registry.isTrusted("peer", 1, keyB))
        // Same server key again: no second reset.
        assertFalse(registry.replace("peer", 1, keyB))
        // Unknown address is not silently created by reconcile.
        assertFalse(registry.replace("unknown", 1, keyB))
    }

    @Test
    fun `identity match policy distinguishes first seen and malformed server keys`() {
        assertEquals(IdentityMatch.FIRST_SEEN, IdentityMatchPolicy.evaluate(null, keyA))
        assertEquals(IdentityMatch.MATCH, IdentityMatchPolicy.evaluate(keyA, keyA))
        assertEquals(IdentityMatch.MISMATCH, IdentityMatchPolicy.evaluate(keyA, keyB))
        assertEquals(IdentityMatch.INVALID_SERVER_KEY, IdentityMatchPolicy.evaluate(keyA, null))
        // Even on first contact a malformed server key must not count as a
        // match that would let a call proceed with garbage input.
        assertEquals(IdentityMatch.INVALID_SERVER_KEY, IdentityMatchPolicy.evaluate(null, null))
    }
}

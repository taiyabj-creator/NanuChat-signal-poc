package com.nanu.chat.signalpoc.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncRepairPoliciesTest {

    @Test
    fun `backfill cursor advances only over handled or skippable prefix`() {
        val partial = BackfillCursorPolicy.decide(
            cursor = 0L,
            pageIds = listOf(10L, 11L, 12L),
            handledIds = setOf(10L),
            skippableIds = emptySet()
        )
        assertEquals(10L, partial.newCursor)
        assertTrue(partial.stopPage)

        val complete = BackfillCursorPolicy.decide(
            cursor = 10L,
            pageIds = listOf(11L, 12L),
            handledIds = setOf(11L, 12L),
            skippableIds = emptySet()
        )
        assertEquals(12L, complete.newCursor)
        assertFalse(complete.stopPage)
    }

    @Test
    fun `locally missing message blocks cursor instead of being skipped forever`() {
        // Page 10,11,12: only 10 exists locally; 11 is missing because the
        // local sync has not reached it yet, 12 is already handled.
        val first = BackfillCursorPolicy.decide(
            cursor = 0L,
            pageIds = listOf(10L, 11L, 12L),
            handledIds = setOf(10L, 12L),
            skippableIds = emptySet()
        )
        assertEquals(10L, first.newCursor)
        assertTrue(first.stopPage)

        // Next catch-up after the local sync fetched 11: cursor resumes at 10
        // and processes 11 and 12 without losing either.
        val retry = BackfillCursorPolicy.decide(
            cursor = 10L,
            pageIds = listOf(11L, 12L),
            handledIds = setOf(11L, 12L),
            skippableIds = emptySet()
        )
        assertEquals(12L, retry.newCursor)
        assertFalse(retry.stopPage)
    }

    @Test
    fun `missing first message makes no cursor progress`() {
        val decision = BackfillCursorPolicy.decide(
            cursor = 5L,
            pageIds = listOf(6L, 7L),
            handledIds = setOf(7L),
            skippableIds = emptySet()
        )
        assertNull(decision.newCursor)
        assertTrue(decision.stopPage)
    }

    @Test
    fun `deleted local rows are skippable without blocking progress`() {
        val decision = BackfillCursorPolicy.decide(
            cursor = 0L,
            pageIds = listOf(1L, 2L, 3L),
            handledIds = setOf(1L),
            skippableIds = setOf(2L)
        )
        assertEquals(2L, decision.newCursor)
        assertTrue(decision.stopPage)

        val done = BackfillCursorPolicy.decide(
            cursor = 2L,
            pageIds = listOf(3L),
            handledIds = setOf(3L),
            skippableIds = emptySet()
        )
        assertEquals(3L, done.newCursor)
        assertFalse(done.stopPage)
    }

    @Test
    fun `unsorted page still advances in ascending id order`() {
        val decision = BackfillCursorPolicy.decide(
            cursor = 0L,
            pageIds = listOf(12L, 10L, 11L),
            handledIds = setOf(10L, 12L),
            skippableIds = emptySet()
        )
        assertEquals(10L, decision.newCursor)
        assertTrue(decision.stopPage)
    }

    @Test
    fun `ids at or below cursor are ignored and empty page is a no-op`() {
        val ignored = BackfillCursorPolicy.decide(
            cursor = 10L,
            pageIds = listOf(8L, 9L, 10L),
            handledIds = emptySet(),
            skippableIds = emptySet()
        )
        assertNull(ignored.newCursor)
        assertFalse(ignored.stopPage)

        val empty = BackfillCursorPolicy.decide(
            cursor = 10L,
            pageIds = emptyList(),
            handledIds = emptySet(),
            skippableIds = emptySet()
        )
        assertNull(empty.newCursor)
        assertFalse(empty.stopPage)
    }

    @Test
    fun `historic sweep cooldown and cursor resume rules`() {
        assertTrue(HistoricSweepPolicy.shouldRun(0L, 0L, 1_000L, 30_000L))
        assertFalse(HistoricSweepPolicy.shouldRun(0L, 1_000L, 10_000L, 30_000L))
        assertFalse(HistoricSweepPolicy.shouldRun(0L, 1_000L, 30_999L, 30_000L))
        assertTrue(HistoricSweepPolicy.shouldRun(0L, 1_000L, 31_000L, 30_000L))
        // A partially completed scan resumes regardless of cooldown.
        assertTrue(HistoricSweepPolicy.shouldRun(500L, 1_000L, 2_000L, 30_000L))
    }

    @Test
    fun `historic recovery skips deleted, existing, and own messages without envelope`() {
        assertTrue(
            HistoricSweepPolicy.needsRecoveryAttempt(
                deletedAt = null, senderId = 2L, userId = 1L,
                hasEnvelope = false, existsLocally = false
            )
        )
        assertFalse(
            HistoricSweepPolicy.needsRecoveryAttempt(
                deletedAt = 10L, senderId = 2L, userId = 1L,
                hasEnvelope = true, existsLocally = false
            )
        )
        assertFalse(
            HistoricSweepPolicy.needsRecoveryAttempt(
                deletedAt = null, senderId = 2L, userId = 1L,
                hasEnvelope = true, existsLocally = true
            )
        )
        // Own-account message with an envelope for this installation is a
        // valid recovery candidate (e.g. backfilled history).
        assertTrue(
            HistoricSweepPolicy.needsRecoveryAttempt(
                deletedAt = null, senderId = 1L, userId = 1L,
                hasEnvelope = true, existsLocally = false
            )
        )
        // Own-account message without an envelope only carries ciphertext for
        // the peer; retrying it would fail and queue an endless repair.
        assertFalse(
            HistoricSweepPolicy.needsRecoveryAttempt(
                deletedAt = null, senderId = 1L, userId = 1L,
                hasEnvelope = false, existsLocally = false
            )
        )
    }

    @Test
    fun `historic sweep cursor advances to page max and never moves backward`() {
        assertEquals(30L, HistoricSweepPolicy.nextCursor(10L, listOf(20L, 30L)))
        assertEquals(10L, HistoricSweepPolicy.nextCursor(10L, listOf(5L, 8L)))
        assertEquals(10L, HistoricSweepPolicy.nextCursor(10L, emptyList()))
    }
}

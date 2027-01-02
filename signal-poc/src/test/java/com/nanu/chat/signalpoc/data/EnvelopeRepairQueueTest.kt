package com.nanu.chat.signalpoc.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class EnvelopeRepairQueueTest {

    private class FakeStorage(initial: List<Long> = emptyList()) : EnvelopeRepairStorage {
        var saved: List<Long> = initial.toList()
        var saves = 0

        override fun load(): List<Long> = saved

        override fun save(ids: List<Long>) {
            saved = ids.toList()
            saves++
        }
    }

    @Test
    fun `id survives process restart and duplicate ids are coalesced`() {
        val storage = FakeStorage()
        val first = EnvelopeRepairQueue(storage, batchSize = 200)
        assertEquals(3, first.addAll(listOf(55L, 12L, 55L, 90L, 0L, -1L)))
        assertEquals(listOf(55L, 12L, 90L), first.snapshot())
        assertEquals(listOf(55L, 12L, 90L), storage.saved)

        // New instance simulates a fresh process reading persisted state.
        val restarted = EnvelopeRepairQueue(storage, batchSize = 200)
        assertEquals(listOf(55L, 12L, 90L), restarted.snapshot())
        assertFalse(restarted.isEmpty())
    }

    @Test
    fun `failed request keeps ids persisted and retry drains them`() = runBlocking {
        val storage = FakeStorage()
        val queue = EnvelopeRepairQueue(storage, batchSize = 2)
        queue.addAll(listOf(1L, 2L, 3L))
        val calls = mutableListOf<List<Long>>()
        var failFirst = true
        val flusher = EnvelopeRepairFlusher(
            queue = queue,
            invalidate = { ids ->
                calls.add(ids)
                if (failFirst) {
                    failFirst = false
                    throw IllegalStateException("offline")
                }
            }
        )

        assertFalse(flusher.flushAll())
        assertEquals(listOf(listOf(1L, 2L)), calls)
        assertEquals(listOf(1L, 2L, 3L), queue.snapshot())
        assertEquals(listOf(1L, 2L, 3L), storage.saved)

        // The failed batch was never removed; the next pass drains all batches.
        assertTrue(flusher.flushAll())
        assertEquals(listOf(listOf(1L, 2L), listOf(1L, 2L), listOf(3L)), calls)
        assertTrue(queue.isEmpty())
        assertEquals(emptyList<Long>(), storage.saved)
    }

    @Test
    fun `more than one batch is fully drained in a single flush`() = runBlocking {
        val storage = FakeStorage()
        val queue = EnvelopeRepairQueue(storage, batchSize = 200)
        queue.addAll((1L..450L).toList())
        val batches = mutableListOf<List<Long>>()
        val flusher = EnvelopeRepairFlusher(queue, invalidate = { batches.add(it) })

        assertTrue(flusher.flushAll())
        assertEquals(listOf(200, 200, 50), batches.map { it.size })
        assertEquals(450L, batches.flatten().max())
        assertTrue(queue.isEmpty())
        assertTrue(storage.saved.isEmpty())
    }

    @Test
    fun `cancellation does not acknowledge the in-flight batch`() = runBlocking {
        val storage = FakeStorage()
        val queue = EnvelopeRepairQueue(storage, batchSize = 1)
        queue.addAll(listOf(7L, 8L))
        val flusher = EnvelopeRepairFlusher(
            queue = queue,
            invalidate = { throw CancellationException("stopped") }
        )
        try {
            flusher.flushAll()
            fail("expected cancellation")
        } catch (_: CancellationException) {
            // expected
        }
        assertEquals(listOf(7L, 8L), queue.snapshot())
        assertEquals(listOf(7L, 8L), storage.saved)
    }

    @Test
    fun `peekBatch does not mutate and clear persists emptiness`() {
        val storage = FakeStorage()
        val queue = EnvelopeRepairQueue(storage, batchSize = 2)
        queue.addAll(listOf(4L, 5L, 6L))
        assertEquals(listOf(4L, 5L), queue.peekBatch())
        assertEquals(3, queue.size())
        queue.acknowledge(listOf(4L, 5L))
        assertEquals(listOf(6L), queue.snapshot())
        assertEquals(listOf(6L), storage.saved)
        queue.clear()
        assertTrue(queue.isEmpty())
        assertTrue(storage.saved.isEmpty())
        assertNull(queue.peekBatch())
    }
}

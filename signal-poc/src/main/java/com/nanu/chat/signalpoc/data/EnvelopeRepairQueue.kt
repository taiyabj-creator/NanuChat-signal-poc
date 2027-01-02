package com.nanu.chat.signalpoc.data

import android.content.SharedPreferences
import kotlinx.coroutines.CancellationException

/**
 * Durable storage for message IDs whose envelopes addressed to this
 * installation failed to decrypt and still need fresh history envelopes.
 */
interface EnvelopeRepairStorage {
    fun load(): List<Long>
    fun save(ids: List<Long>)
}

/**
 * Persists the repair queue in the app's private SharedPreferences. Uses a
 * synchronous `commit()` so a message that failed to decrypt just before
 * process death is still reported on the next launch instead of being lost.
 */
class SharedPrefsEnvelopeRepairStorage(
    private val prefs: SharedPreferences,
    private val key: String
) : EnvelopeRepairStorage {

    override fun load(): List<Long> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        if (raw.isBlank()) return emptyList()
        return raw.split(',')
            .mapNotNull { it.trim().toLongOrNull() }
            .filter { it > 0L }
            .distinct()
    }

    override fun save(ids: List<Long>) {
        prefs.edit().putString(key, ids.joinToString(",")).commit()
    }
}

/**
 * Ordered, de-duplicated, crash-safe queue of message IDs awaiting envelope
 * repair.
 *
 * The batch is only *peeked* before the network call. IDs are removed (and the
 * new remainder persisted) only after the server accepted the invalidation, so
 * a crash or failed request cannot silently drop a repair.
 */
class EnvelopeRepairQueue(
    private val storage: EnvelopeRepairStorage,
    private val batchSize: Int = DEFAULT_BATCH_SIZE
) {
    private val lock = Any()
    private val ids = LinkedHashSet<Long>()

    init {
        require(batchSize > 0) { "batchSize must be positive" }
        ids.addAll(storage.load().filter { it > 0L })
    }

    /** Adds IDs, returns how many were not already queued. */
    fun addAll(newIds: Collection<Long>): Int = synchronized(lock) {
        var added = 0
        for (id in newIds) {
            if (id > 0L && ids.add(id)) added++
        }
        if (added > 0) storage.save(ids.toList())
        added
    }

    fun add(id: Long) {
        addAll(listOf(id))
    }

    /** Oldest pending IDs up to the batch limit; does not mutate the queue. */
    fun peekBatch(): List<Long>? = synchronized(lock) {
        if (ids.isEmpty()) null else ids.take(batchSize)
    }

    /** Removes IDs once the server accepted them and persists the remainder. */
    fun acknowledge(batch: Collection<Long>) {
        synchronized(lock) {
            if (ids.removeAll(batch.toSet())) {
                storage.save(ids.toList())
            }
        }
    }

    fun isEmpty(): Boolean = synchronized(lock) { ids.isEmpty() }

    fun size(): Int = synchronized(lock) { ids.size }

    fun snapshot(): List<Long> = synchronized(lock) { ids.toList() }

    fun clear() {
        synchronized(lock) {
            if (ids.isNotEmpty()) {
                ids.clear()
                storage.save(emptyList())
            }
        }
    }

    companion object {
        const val DEFAULT_BATCH_SIZE = 200
    }
}

/**
 * Drains [queue] batch by batch using [invalidate]. On failure the current
 * batch stays persisted in the queue and the call returns false so the caller
 * can retry with backoff; it never advances past an unacknowledged batch.
 */
class EnvelopeRepairFlusher(
    private val queue: EnvelopeRepairQueue,
    private val invalidate: suspend (List<Long>) -> Unit,
    private val onFailure: (List<Long>, Exception) -> Unit = { _, _ -> }
) {

    suspend fun flushAll(): Boolean {
        while (true) {
            val batch = queue.peekBatch() ?: return true
            try {
                invalidate(batch)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                onFailure(batch, e)
                return false
            }
            queue.acknowledge(batch)
        }
    }
}

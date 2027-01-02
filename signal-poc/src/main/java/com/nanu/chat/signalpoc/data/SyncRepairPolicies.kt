package com.nanu.chat.signalpoc.data

/**
 * Result of checking how far a history backfill page may advance the persisted
 * per-target cursor.
 *
 * [newCursor] is null when no ID at the front of the page could be handled.
 * [stopPage] is true when an ID is still unavailable locally (or could not be
 * encrypted), so the caller must stop this pass instead of skipping it.
 */
data class BackfillCursorDecision(
    val newCursor: Long?,
    val stopPage: Boolean
)

/**
 * Cursor rules for the history backfill sweep.
 *
 * The server returns message IDs that still lack an envelope for the target
 * device. A primary installation may not have synced a message into its local
 * database yet; advancing the cursor past that missing ID would permanently
 * skip the message. Only the contiguous prefix of IDs that were either handled
 * (encrypted and uploaded) or deliberately skippable (deleted/empty local row)
 * may advance the cursor.
 */
object BackfillCursorPolicy {
    fun decide(
        cursor: Long,
        pageIds: List<Long>,
        handledIds: Set<Long>,
        skippableIds: Set<Long>
    ): BackfillCursorDecision {
        var advanced = cursor
        var blocked = false
        val ordered = pageIds.asSequence()
            .filter { it > cursor }
            .distinct()
            .sorted()
            .toList()
        for (id in ordered) {
            if (id in handledIds || id in skippableIds) {
                advanced = id
            } else {
                blocked = true
                break
            }
        }
        return BackfillCursorDecision(
            newCursor = if (advanced > cursor) advanced else null,
            stopPage = blocked
        )
    }
}

/**
 * Pure rules for the historic repair sweep. Live delivery-status sweeps only
 * look at the newest page; this sweep walks forward through older server pages
 * using a persisted cursor and wraps to the beginning after reaching the end.
 */
object HistoricSweepPolicy {
    fun shouldRun(
        cursor: Long,
        lastCompletedAt: Long,
        now: Long,
        cooldownMs: Long
    ): Boolean {
        if (cursor > 0L) return true
        if (lastCompletedAt <= 0L) return true
        return now - lastCompletedAt >= cooldownMs
    }

    /**
     * Whether a historic message still missing from the local database should
     * be decrypted/stored. Deleted messages are never recreated; own-account
     * copies are only attempted when the server supplied an envelope addressed
     * to this installation.
     */
    fun needsRecoveryAttempt(
        deletedAt: Long?,
        senderId: Long,
        userId: Long,
        hasEnvelope: Boolean,
        existsLocally: Boolean
    ): Boolean {
        if (existsLocally || deletedAt != null) return false
        if (senderId == userId && !hasEnvelope) return false
        return true
    }

    fun nextCursor(cursor: Long, pageIds: List<Long>): Long {
        val max = pageIds.maxOrNull() ?: return cursor
        return maxOf(cursor, max)
    }
}

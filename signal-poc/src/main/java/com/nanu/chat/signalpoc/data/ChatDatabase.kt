package com.nanu.chat.signalpoc.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.nanu.chat.signalpoc.store.KeystorePassphraseProvider
import kotlinx.coroutines.flow.Flow
import net.sqlcipher.database.SQLiteDatabase
import net.sqlcipher.database.SupportFactory
import org.json.JSONArray
import org.json.JSONObject
import java.util.Arrays

/** Type converters for Room. */
class MessageTypeConverters {
    @TypeConverter
    fun fromReactions(value: String?): List<Reaction>? {
        return value?.let { json ->
            // Rows written before reactions carried user ids hold a plain
            // ["❤️", "😂"] array. Read both shapes; legacy entries become
            // anonymous (user 0) and are repaired on the next update.
            runCatching {
                val root = json.trim()
                val array = if (root.startsWith("[")) {
                    JSONArray(root)
                } else {
                    JSONObject(root).getJSONArray("reactions")
                }
                (0 until array.length()).mapNotNull { index ->
                    when (val item = array.opt(index)) {
                        is JSONObject -> {
                            val emoji = item.optString("emoji", "")
                            if (emoji.isEmpty()) null
                            else Reaction(emoji = emoji, userId = item.optLong("user_id", 0L))
                        }
                        is String -> item.takeIf { it.isNotBlank() }?.let { Reaction(it, 0L) }
                        else -> null
                    }
                }
            }.getOrNull()
        }
    }

    @TypeConverter
    fun toReactions(list: List<Reaction>?): String? {
        return list?.let { reactions ->
            JSONObject().put("reactions", JSONArray(reactions.map {
                JSONObject().put("emoji", it.emoji).put("user_id", it.userId)
            })).toString()
        }
    }
}

data class Reaction(
    val emoji: String,
    val userId: Long
)

/**
 * Decrypted conversation history. Stored in its own SQLCipher database so the
 * Signal Protocol store schema is never migrated or risked.
 */
@Entity(
    tableName = "chat_messages",
    indices = [Index(value = ["server_id"], unique = true)]
)
@TypeConverters(MessageTypeConverters::class)
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "server_id") val serverId: Long?,
    @ColumnInfo(name = "client_id") val clientId: String,
    @ColumnInfo(name = "peer_id") val peerId: Long,
    @ColumnInfo(name = "body") val body: String,
    @ColumnInfo(name = "outgoing") val outgoing: Boolean,
    @ColumnInfo(name = "timestamp") val timestamp: Long,
    @ColumnInfo(name = "status") val status: String,
    @ColumnInfo(name = "delivered_at") val deliveredAt: Long? = null,
    @ColumnInfo(name = "read_at") val readAt: Long? = null,
    /** Server ID of the quoted message, when this message is a reply. */
    @ColumnInfo(name = "reply_to_server_id") val replyToServerId: Long? = null,
    /** Hidden on this device only ("delete for me"). */
    @ColumnInfo(name = "deleted_locally", defaultValue = "0") val deletedLocally: Boolean = false,
    /** Deleted for both participants ("delete for everyone"). */
    @ColumnInfo(name = "deleted_for_everyone", defaultValue = "0") val deletedForEveryone: Boolean = false,
    /** Server timestamp of a delete-for-everyone tombstone. */
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    /** Reactions on this message (emoji strings with user IDs). */
    @ColumnInfo(name = "reactions") val reactions: List<Reaction>? = null,
    /** Pinned message. */
    @ColumnInfo(name = "pinned", defaultValue = "0") val pinned: Boolean = false,
    /** Server timestamp when the pin was set, so pinned messages sort newest-first. */
    @ColumnInfo(name = "pinned_at", defaultValue = "0") val pinnedAt: Long = 0,
    /** Starred/bookmarked message. */
    @ColumnInfo(name = "starred", defaultValue = "0") val starred: Boolean = false,
    /** Server attachment row when this message carries encrypted media. */
    @ColumnInfo(name = "attachment_id") val attachmentId: Long? = null,
    /** Decrypted local copy of [attachmentId]; safe to lose and re-fetch. */
    @ColumnInfo(name = "attachment_path") val attachmentPath: String? = null,
    /** Server timestamp when the message was last edited; 0 if never edited. */
    @ColumnInfo(name = "edited_at", defaultValue = "0") val editedAt: Long = 0,
    /** Previous encrypted body before the latest edit (for potential edit history). */
    @ColumnInfo(name = "edited_body") val editedBody: String? = null,
    /** View-once media flag - media expires after first view. */
    @ColumnInfo(name = "view_once", defaultValue = "0") val viewOnce: Boolean = false,
    /**
     * Set once a view-once attachment has been opened. WhatsApp keeps the bubble
     * but the picture is gone, so the flag survives restarts and re-syncs.
     */
    @ColumnInfo(name = "view_once_opened", defaultValue = "0") val viewOnceOpened: Boolean = false
)

@Dao
interface ChatMessageDao {

    @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC, id ASC")
    fun all(): List<ChatMessageEntity>

    @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC, id ASC")
    fun observeAll(): androidx.lifecycle.LiveData<List<ChatMessageEntity>>

    /** Compose/Flow view of the whole history (conversation list). */
    @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC, id ASC")
    fun observeAllFlow(): Flow<List<ChatMessageEntity>>

    /** Compose/Flow view of one peer's history. */
    @Query("SELECT * FROM chat_messages WHERE peer_id = :peerId ORDER BY timestamp ASC, id ASC")
    fun observeForPeer(peerId: Long): Flow<List<ChatMessageEntity>>

    @Query("SELECT MAX(server_id) FROM chat_messages")
    fun maxServerId(): Long?

    /** Newest inbound server id in one conversation. */
    @Query("SELECT MAX(server_id) FROM chat_messages WHERE peer_id = :peerId AND outgoing = 0")
    fun maxInboundServerIdForPeer(peerId: Long): Long?

    @Query("SELECT EXISTS(SELECT 1 FROM chat_messages WHERE server_id = :serverId)")
    fun existsByServerId(serverId: Long): Boolean

    @Query("SELECT * FROM chat_messages WHERE server_id = :serverId LIMIT 1")
    fun findByServerId(serverId: Long): ChatMessageEntity?

    @Query("SELECT * FROM chat_messages WHERE server_id IN (:serverIds)")
    fun findByServerIds(serverIds: List<Long>): List<ChatMessageEntity>

    @Query("SELECT * FROM chat_messages WHERE client_id = :clientId ORDER BY id DESC LIMIT 1")
    fun findByClientId(clientId: String): ChatMessageEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(message: ChatMessageEntity): Long

    @Query("UPDATE chat_messages SET server_id = :serverId, timestamp = :timestamp, status = 'sent' WHERE id = :rowId")
    fun markSent(rowId: Long, serverId: Long, timestamp: Long)

    /** Sender-side batch update for message_delivered frames and sync catch-up. */
    @Query(
        "UPDATE chat_messages SET status = 'delivered', delivered_at = :deliveredAt " +
            "WHERE server_id IN (:serverIds) AND outgoing = 1 AND status != 'delivered'"
    )
    fun markDeliveredByServerIds(serverIds: List<Long>, deliveredAt: Long)

    /** Sender-side: mark messages read when a message_read frame arrives. */
    @Query(
        "UPDATE chat_messages SET read_at = :readAt " +
            "WHERE server_id IN (:serverIds) AND outgoing = 1 AND read_at IS NULL"
    )
    fun markReadByServerIds(serverIds: List<Long>, readAt: Long)

    /** Outgoing messages still awaiting a recipient acknowledgement. */
    @Query(
        "SELECT server_id FROM chat_messages " +
            "WHERE outgoing = 1 AND status = 'sent' AND server_id IS NOT NULL"
    )
    fun sentNotDeliveredServerIds(): List<Long>

    /** Recipient-side: inbound rows in this conversation we have not marked read yet. */
    @Query(
        "SELECT server_id FROM chat_messages " +
            "WHERE peer_id = :peerId AND outgoing = 0 AND read_at IS NULL " +
            "AND server_id IS NOT NULL AND deleted_for_everyone = 0 " +
            // View-once media is "read" only when the user opens it, so it is
            // excluded from the automatic read sweep.
            "AND view_once = 0"
    )
    fun unreadInboundServerIds(peerId: Long): List<Long>

    /** Recipient-side: remember that we displayed these inbound messages. */
    @Query(
        "UPDATE chat_messages SET read_at = :readAt " +
            "WHERE server_id IN (:serverIds) AND outgoing = 0 AND read_at IS NULL"
    )
    fun markInboundReadByServerIds(serverIds: List<Long>, readAt: Long)

    /**
     * Recipient-side: clears the local unread state for every inbound row in
     * the conversation, including rows that never got a server_id (legacy or
     * locally created). Without this an unread badge can become permanent.
     */
    @Query(
        "UPDATE chat_messages SET read_at = :readAt " +
            "WHERE peer_id = :peerId AND outgoing = 0 AND read_at IS NULL " +
            // View-once rows stay unread until the user actually opens them.
            "AND view_once = 0 AND server_id IS NULL"
    )
    fun markAllInboundReadLocally(peerId: Long, readAt: Long)

    @Query("UPDATE chat_messages SET status = 'failed' WHERE id = :rowId")
    fun markFailed(rowId: Long)

    /** Returns a failed/stale outgoing row to the sending state before a retry. */
    @Query("UPDATE chat_messages SET status = 'pending' WHERE id = :rowId AND server_id IS NULL")
    fun markPending(rowId: Long)

    /**
     * Outgoing messages that never reached the server: failed sends plus rows
     * left pending by a process death or interrupted upload.
     */
    @Query(
        "SELECT * FROM chat_messages " +
            "WHERE outgoing = 1 AND server_id IS NULL AND deleted_locally = 0 " +
            "AND status IN ('failed', 'pending') " +
            "ORDER BY timestamp ASC, id ASC LIMIT :limit"
    )
    fun unsentOutgoing(limit: Int): List<ChatMessageEntity>

    /** Fills in the attachment row once an upload completes. */
    @Query(
        "UPDATE chat_messages SET attachment_id = :attachmentId, attachment_path = :path " +
            "WHERE id = :rowId"
    )
    fun setAttachment(rowId: Long, attachmentId: Long, path: String?)

    /**
     * Forgets a server attachment id that can never be associated again
     * (expired/rejected with ATTACHMENT_STATE_INVALID) so the retry loop stops
     * re-posting it.
     */
    @Query("UPDATE chat_messages SET attachment_id = NULL WHERE id = :rowId")
    fun clearAttachmentId(rowId: Long)

    /** Remembers where the decrypted copy of a received attachment lives. */
    @Query("UPDATE chat_messages SET attachment_path = :path WHERE attachment_id = :attachmentId")
    fun setAttachmentPath(attachmentId: Long, path: String?)

    /** Repair the quoted target if a row predates the reply metadata. */
    @Query(
        "UPDATE chat_messages SET reply_to_server_id = :replyToId " +
            "WHERE server_id = :serverId AND reply_to_server_id IS NULL"
    )
    fun setReplyToIfNull(serverId: Long, replyToId: Long)

    /** Delete for me: keep a tombstone row so sync cannot resurrect it. */
    @Query("UPDATE chat_messages SET deleted_locally = 1 WHERE id = :rowId")
    fun markDeletedLocally(rowId: Long)

    /**
     * Clears a whole conversation on this device. Tombstones are kept (rather
     * than deleted rows) so the next sync cannot pull the history back.
     */
    @Query("UPDATE chat_messages SET deleted_locally = 1 WHERE peer_id = :peerId")
    fun hideConversationLocally(peerId: Long)

    /** Delete for everyone: hide the content on both participants' devices. */
    @Query(
        "UPDATE chat_messages SET deleted_for_everyone = 1, deleted_at = :deletedAt " +
            "WHERE server_id = :serverId"
    )
    fun markDeletedForEveryone(serverId: Long, deletedAt: Long)

    /** Conversation history without rows hidden on this device ("clear chat"). */
    @Query(
        "SELECT * FROM chat_messages WHERE peer_id = :peerId AND deleted_locally = 0 " +
            "ORDER BY timestamp ASC, id ASC"
    )
    fun observeVisibleForPeer(peerId: Long): Flow<List<ChatMessageEntity>>

    /** Set reactions on a message (stored as JSON array of Reaction objects). */
    @Query(
        "UPDATE chat_messages SET reactions = :reactionsJson " +
            "WHERE server_id = :serverId"
    )
    fun setReactions(serverId: Long, reactionsJson: String?)

    /**
     * Reactions are mutated in Kotlin (see ChatRepository.writeReactions) so a
     * row written before reactions carried user ids is normalised on the next
     * write instead of breaking a JSON path update.
     */
    /**
     * Get the emoji of the current user's reaction on a message (if any).
     * Reads through json_each so it also copes with a legacy bare array.
     */
    @Query(
        "SELECT json_extract(value, '$.emoji') " +
            "FROM json_each((" +
            "  SELECT json_extract(COALESCE(reactions, '{\"reactions\":[]}'), '$.reactions') " +
            "  FROM chat_messages WHERE server_id = :serverId" +
            ")) " +
            "WHERE json_extract(value, '$.user_id') = :userId " +
            "LIMIT 1"
    )
    fun getMyReaction(serverId: Long, userId: Long): String?

    /** Toggle pinned state of a message. */
    @Query(
        "UPDATE chat_messages SET pinned = :pinned, pinned_at = :pinnedAt " +
            "WHERE server_id = :serverId"
    )
    fun setPinned(serverId: Long, pinned: Boolean, pinnedAt: Long = 0)

    /** Server IDs of locally pinned rows, for reconciling against GET /messages/pins. */
    @Query("SELECT server_id FROM chat_messages WHERE pinned = 1 AND server_id IS NOT NULL")
    fun pinnedServerIds(): List<Long>

    /** Toggle starred state of a message. */
    @Query(
        "UPDATE chat_messages SET starred = :starred " +
            "WHERE server_id = :serverId"
    )
    fun setStarred(serverId: Long, starred: Boolean)

    /** Marks a view-once message as opened so the media is never shown again. */
    @Query(
        "UPDATE chat_messages SET view_once_opened = 1 " +
            "WHERE server_id = :serverId"
    )
    fun markViewOnceOpened(serverId: Long)

    /**
     * Attachment ids of every view-once message. Used once to scrub copies an
     * older build left in the public gallery folder. Blocking on purpose:
     * Room's kapt processor in this build cannot read Kotlin 2.1 suspend
     * DAO metadata.
     */
    @Query(
        "SELECT attachment_id FROM chat_messages " +
            "WHERE view_once = 1 AND attachment_id IS NOT NULL"
    )
    fun viewOnceAttachmentIds(): List<Long>

    /** Update message body and edited timestamp after an edit. */
    @Query(
        "UPDATE chat_messages SET body = :newBody, edited_at = :editedAt, edited_body = :previousBody " +
            "WHERE server_id = :serverId"
    )
    fun updateEdited(serverId: Long, newBody: String, editedAt: Long, previousBody: String?)

    /**
     * Searches decrypted message bodies for [query] within one conversation.
     * Messages are E2EE, so search happens locally against the plaintext cache.
     */
    @Query(
        "SELECT * FROM chat_messages " +
            "WHERE peer_id = :peerId AND body LIKE '%' || :query || '%' " +
            "AND deleted_locally = 0 " +
            "AND substr(body, 1, 1) <> char(1) " +
            "ORDER BY timestamp DESC, id DESC"
    )
    fun searchForPeer(peerId: Long, query: String): List<ChatMessageEntity>

    @Query("DELETE FROM chat_messages")
    fun clear()
}

@Database(entities = [ChatMessageEntity::class], version = 10, exportSchema = false)
abstract class ChatDatabase : RoomDatabase() {
    abstract fun messageDao(): ChatMessageDao
}

/**
 * v1 -> v2: delivery + read receipts. The installed v1 schema predates both
 * timestamp columns, so add whichever is missing. Written idempotently because
 * a failed upgrade can leave a partially altered table behind.
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val columns = mutableSetOf<String>()
        db.query("PRAGMA table_info(chat_messages)").use { cursor ->
            val nameIndex = cursor.getColumnIndex("name")
            while (cursor.moveToNext()) {
                if (nameIndex >= 0) columns.add(cursor.getString(nameIndex))
            }
        }
        if ("delivered_at" !in columns) {
            db.execSQL("ALTER TABLE chat_messages ADD COLUMN delivered_at INTEGER")
        }
        if ("read_at" !in columns) {
            db.execSQL("ALTER TABLE chat_messages ADD COLUMN read_at INTEGER")
        }
    }
}

/**
 * v2 -> v3: quoted replies and deletion tombstones. Written idempotently for the
 * same reason as v1 -> v2: a partially upgraded table must still be repairable.
 */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val columns = mutableSetOf<String>()
        db.query("PRAGMA table_info(chat_messages)").use { cursor ->
            val nameIndex = cursor.getColumnIndex("name")
            while (cursor.moveToNext()) {
                if (nameIndex >= 0) columns.add(cursor.getString(nameIndex))
            }
        }
        if ("reply_to_server_id" !in columns) {
            db.execSQL("ALTER TABLE chat_messages ADD COLUMN reply_to_server_id INTEGER")
        }
        if ("deleted_locally" !in columns) {
            db.execSQL("ALTER TABLE chat_messages ADD COLUMN deleted_locally INTEGER NOT NULL DEFAULT 0")
        }
        if ("deleted_for_everyone" !in columns) {
            db.execSQL("ALTER TABLE chat_messages ADD COLUMN deleted_for_everyone INTEGER NOT NULL DEFAULT 0")
        }
        if ("deleted_at" !in columns) {
            db.execSQL("ALTER TABLE chat_messages ADD COLUMN deleted_at INTEGER")
        }
    }
}

/**
 * v3 -> v4: message reactions, pinned, and starred. Written idempotently.
 */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val columns = mutableSetOf<String>()
        db.query("PRAGMA table_info(chat_messages)").use { cursor ->
            val nameIndex = cursor.getColumnIndex("name")
            while (cursor.moveToNext()) {
                if (nameIndex >= 0) columns.add(cursor.getString(nameIndex))
            }
        }
        if ("reactions" !in columns) {
            db.execSQL("ALTER TABLE chat_messages ADD COLUMN reactions TEXT")
        }
        if ("pinned" !in columns) {
            db.execSQL("ALTER TABLE chat_messages ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0")
        }
        if ("starred" !in columns) {
            db.execSQL("ALTER TABLE chat_messages ADD COLUMN starred INTEGER NOT NULL DEFAULT 0")
        }
    }
}

/**
 * v4 -> v5: encrypted media attachments. Written idempotently.
 */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val columns = mutableSetOf<String>()
        db.query("PRAGMA table_info(chat_messages)").use { cursor ->
            val nameIndex = cursor.getColumnIndex("name")
            while (cursor.moveToNext()) {
                if (nameIndex >= 0) columns.add(cursor.getString(nameIndex))
            }
        }
        if ("attachment_id" !in columns) {
            db.execSQL("ALTER TABLE chat_messages ADD COLUMN attachment_id INTEGER")
        }
        if ("attachment_path" !in columns) {
            db.execSQL("ALTER TABLE chat_messages ADD COLUMN attachment_path TEXT")
        }
    }
}

/**
 * v5 -> v6: pinned_at timestamp so pinned messages sort newest-first. Written
 * idempotently for the same reason as the earlier migrations.
 */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val columns = mutableSetOf<String>()
        db.query("PRAGMA table_info(chat_messages)").use { cursor ->
            val nameIndex = cursor.getColumnIndex("name")
            while (cursor.moveToNext()) {
                if (nameIndex >= 0) columns.add(cursor.getString(nameIndex))
            }
        }
        if ("pinned_at" !in columns) {
            db.execSQL("ALTER TABLE chat_messages ADD COLUMN pinned_at INTEGER NOT NULL DEFAULT 0")
        }
    }
}

/**
 * v6 -> v7: message editing support. Adds edited_at timestamp and edited_body
 * for storing previous content before edit.
 */
val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val columns = mutableSetOf<String>()
        db.query("PRAGMA table_info(chat_messages)").use { cursor ->
            val nameIndex = cursor.getColumnIndex("name")
            while (cursor.moveToNext()) {
                if (nameIndex >= 0) columns.add(cursor.getString(nameIndex))
            }
        }
        if ("edited_at" !in columns) {
            db.execSQL("ALTER TABLE chat_messages ADD COLUMN edited_at INTEGER NOT NULL DEFAULT 0")
        }
        if ("edited_body" !in columns) {
            db.execSQL("ALTER TABLE chat_messages ADD COLUMN edited_body TEXT")
        }
    }
}

/**
 * v7 -> v8: view-once media. The flag is cached with the message so a photo
 * sent as "view once" is still recognised after an app restart.
 */
val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val columns = mutableSetOf<String>()
        db.query("PRAGMA table_info(chat_messages)").use { cursor ->
            val nameIndex = cursor.getColumnIndex("name")
            while (cursor.moveToNext()) {
                if (nameIndex >= 0) columns.add(cursor.getString(nameIndex))
            }
        }
        if ("view_once" !in columns) {
            db.execSQL("ALTER TABLE chat_messages ADD COLUMN view_once INTEGER NOT NULL DEFAULT 0")
        }
    }
}

/**
 * v8 -> v9: view-once opened flag so the "already viewed" state persists across
 * restarts and re-syncs. WhatsApp keeps the bubble but the media is gone for good.
 */
val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val columns = mutableSetOf<String>()
        db.query("PRAGMA table_info(chat_messages)").use { cursor ->
            val nameIndex = cursor.getColumnIndex("name")
            while (cursor.moveToNext()) {
                if (nameIndex >= 0) columns.add(cursor.getString(nameIndex))
            }
        }
        if ("view_once_opened" !in columns) {
            db.execSQL("ALTER TABLE chat_messages ADD COLUMN view_once_opened INTEGER NOT NULL DEFAULT 0")
        }
    }
}

/**
 * v9 -> v10: a schema-reconciliation step. Some pre-release v9 databases were
 * written by builds whose identity hash differs from the current entities, which
 * made Room abort with "Room cannot verify the data integrity". Advancing the
 * user_version forces Room through this migration and re-stamps the current
 * identity hash, healing those installs instead of crashing. The column checks
 * keep it safe on databases that already have the columns.
 */
val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val columns = mutableSetOf<String>()
        db.query("PRAGMA table_info(chat_messages)").use { cursor ->
            val nameIndex = cursor.getColumnIndex("name")
            while (cursor.moveToNext()) {
                if (nameIndex >= 0) columns.add(cursor.getString(nameIndex))
            }
        }
        if ("view_once" !in columns) {
            db.execSQL("ALTER TABLE chat_messages ADD COLUMN view_once INTEGER NOT NULL DEFAULT 0")
        }
        if ("view_once_opened" !in columns) {
            db.execSQL("ALTER TABLE chat_messages ADD COLUMN view_once_opened INTEGER NOT NULL DEFAULT 0")
        }
    }
}

object ChatDatabaseFactory {

    const val DATABASE_NAME = "nanuchat_chat.db"

    fun build(context: Context): ChatDatabase {
        SQLiteDatabase.loadLibs(context)

        val passphrase = KeystorePassphraseProvider(context).getOrCreatePassphrase()
        val factory = SupportFactory(passphrase)
        Arrays.fill(passphrase, 0.toByte())

        return Room.databaseBuilder(
            context.applicationContext,
            ChatDatabase::class.java,
            DATABASE_NAME
        )
            .openHelperFactory(factory)
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10)
            .allowMainThreadQueries()
            .build()
    }
}

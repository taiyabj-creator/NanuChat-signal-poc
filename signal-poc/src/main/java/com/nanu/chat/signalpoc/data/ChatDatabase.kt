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
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.nanu.chat.signalpoc.store.KeystorePassphraseProvider
import kotlinx.coroutines.flow.Flow
import net.sqlcipher.database.SQLiteDatabase
import net.sqlcipher.database.SupportFactory
import java.util.Arrays

/**
 * Decrypted conversation history. Stored in its own SQLCipher database so the
 * Signal Protocol store schema is never migrated or risked.
 */
@Entity(
    tableName = "chat_messages",
    indices = [Index(value = ["server_id"], unique = true)]
)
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
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null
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

    @Query("SELECT EXISTS(SELECT 1 FROM chat_messages WHERE server_id = :serverId)")
    fun existsByServerId(serverId: Long): Boolean

    @Query("SELECT * FROM chat_messages WHERE server_id = :serverId LIMIT 1")
    fun findByServerId(serverId: Long): ChatMessageEntity?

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
            "AND server_id IS NOT NULL AND deleted_for_everyone = 0"
    )
    fun unreadInboundServerIds(peerId: Long): List<Long>

    /** Recipient-side: remember that we displayed these inbound messages. */
    @Query(
        "UPDATE chat_messages SET read_at = :readAt " +
            "WHERE server_id IN (:serverIds) AND outgoing = 0 AND read_at IS NULL"
    )
    fun markInboundReadByServerIds(serverIds: List<Long>, readAt: Long)

    @Query("UPDATE chat_messages SET status = 'failed' WHERE id = :rowId")
    fun markFailed(rowId: Long)

    /** Repair the quoted target if a row predates the reply metadata. */
    @Query(
        "UPDATE chat_messages SET reply_to_server_id = :replyToId " +
            "WHERE server_id = :serverId AND reply_to_server_id IS NULL"
    )
    fun setReplyToIfNull(serverId: Long, replyToId: Long)

    /** Delete for me: keep a tombstone row so sync cannot resurrect it. */
    @Query("UPDATE chat_messages SET deleted_locally = 1 WHERE id = :rowId")
    fun markDeletedLocally(rowId: Long)

    /** Delete for everyone: hide the content on both participants' devices. */
    @Query(
        "UPDATE chat_messages SET deleted_for_everyone = 1, deleted_at = :deletedAt " +
            "WHERE server_id = :serverId"
    )
    fun markDeletedForEveryone(serverId: Long, deletedAt: Long)

    @Query("DELETE FROM chat_messages")
    fun clear()
}

@Database(entities = [ChatMessageEntity::class], version = 3, exportSchema = false)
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

object ChatDatabaseFactory {

    private const val DATABASE_NAME = "nanuchat_chat.db"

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
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()
    }
}

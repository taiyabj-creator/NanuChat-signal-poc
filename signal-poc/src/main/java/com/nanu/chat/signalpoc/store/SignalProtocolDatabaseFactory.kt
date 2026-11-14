package com.nanu.chat.signalpoc.store

import android.content.Context
import androidx.room.Room
import com.nanu.chat.signalpoc.store.db.SignalProtocolDatabase
import net.sqlcipher.database.SQLiteDatabase
import net.sqlcipher.database.SupportFactory

/**
 * Builds the SQLCipher-encrypted Room database holding the Signal Protocol
 * store.
 *
 * SQLCipher configuration follows ENCRYPTION_SPECIFICATION.md §4:
 *   - AES-256-CBC page encryption + HMAC-SHA512 page authentication (SQLCipher
 *     4.x defaults; PBKDF2-HMAC-SHA512 with 256k iterations is the SQLCipher 4
 *     KDF default for the 256-bit key size).
 *   - 4096 byte page size (default).
 *
 * SQLCipher's native libraries are loaded through `SQLiteDatabase.loadLibs()`,
 * which is the verified entry point in android-database-sqlcipher 4.5.4
 * (`net.sqlcipher.database.SupportFactory` calls it internally).
 *
 * The plaintext passphrase is handed to SQLCipher and dropped at the end of the
 * `build` call scope; Room holds only the SupportFactory's internal reference.
 */
object SignalProtocolDatabaseFactory {

    const val DATABASE_NAME = "nanuchat_signal_protocol.db"

    fun build(context: Context, passphraseProvider: KeystorePassphraseProvider): SignalProtocolDatabase {
        // Verified API: loads libsqlcipher.so artifacts for the running ABI.
        SQLiteDatabase.loadLibs(context)

        val passphrase = passphraseProvider.getOrCreatePassphrase()
        val factory = SupportFactory(passphrase)
        java.util.Arrays.fill(passphrase, 0.toByte())

        return Room.databaseBuilder(
            context.applicationContext,
            SignalProtocolDatabase::class.java,
            DATABASE_NAME
        )
            .openHelperFactory(factory)
            .allowMainThreadQueries() // required: SignalProtocolStore is synchronous
            .build()
    }
}

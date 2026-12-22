# R8 / ProGuard rules for NanuChat production build
# Preserves all required functionality: libsignal, SQLCipher, Room, Firebase FCM, encryption

# ─────────────────────────────────────────────────────────────
# libsignal (org.signal.libsignal) — keep all protocol classes
# ─────────────────────────────────────────────────────────────
-keep class org.signal.libsignal.** { *; }
-keep interface org.signal.libsignal.** { *; }
-keepclassmembers class org.signal.libsignal.** { *; }

# libsignal uses protobuf serialization — keep generated code
-keep class com.google.protobuf.** { *; }
-keep interface com.google.protobuf.** { *; }

# ─────────────────────────────────────────────────────────────
# SQLCipher (net.sqlcipher) — keep all
# ─────────────────────────────────────────────────────────────
-keep class net.sqlcipher.** { *; }
-keep interface net.sqlcipher.** { *; }

# ─────────────────────────────────────────────────────────────
# Room (androidx.room) — keep entities, DAOs, migrations, database
# ─────────────────────────────────────────────────────────────
-keep class androidx.room.** { *; }
-keep interface androidx.room.** { *; }

# Keep our Room entities & DAOs (serialization via reflection)
-keep class com.nanu.chat.signalpoc.data.** { *; }
-keep class com.nanu.chat.signalpoc.store.db.** { *; }
-keep class com.nanu.chat.signalpoc.store.SignalProtocolDatabase { *; }
-keep class com.nanu.chat.signalpoc.store.SignalProtocolStoreImpl { *; }

# Room uses Generated classes — keep them
-keep class * extends androidx.room.RoomDatabase
-keep class * implements androidx.room.migration.Migration
-keepclassmembers class * implements androidx.room.migration.Migration {
    <methods>;
}

# ─────────────────────────────────────────────────────────────
# Firebase FCM (com.google.firebase) — keep all
# ─────────────────────────────────────────────────────────────
-keep class com.google.firebase.** { *; }
-keep interface com.google.firebase.** { *; }

# ─────────────────────────────────────────────────────────────
# OkHttp / WebSocket — keep all
# ─────────────────────────────────────────────────────────────
-keep class okhttp3.** { *; }
-keep interface okhttp3.** { *; }
-keep class okio.** { *; }

# ─────────────────────────────────────────────────────────────
# Kotlin Coroutines / Flow / Serialization — keep all
# ─────────────────────────────────────────────────────────────
-keep class kotlinx.coroutines.** { *; }
-keep class kotlinx.coroutines.flow.** { *; }
-keep class kotlinx.serialization.** { *; }
-keep class org.jetbrains.kotlinx.serialization.** { *; }

# ─────────────────────────────────────────────────────────────
# Tink (com.google.crypto.tink) — keep all
# ─────────────────────────────────────────────────────────────
-keep class com.google.crypto.tink.** { *; }

# ─────────────────────────────────────────────────────────────
# AndroidX Security (Keystore) — keep all
# ─────────────────────────────────────────────────────────────
-keep class androidx.security.crypto.** { *; }

# ─────────────────────────────────────────────────────────────
# App code — keep public entry points
# ─────────────────────────────────────────────────────────────
-keep class com.nanu.chat.signalpoc.NanuChatApp { *; }
-keep class com.nanu.chat.signalpoc.MainActivity { *; }
-keep class com.nanu.chat.signalpoc.ui.LoginActivity { *; }
-keep class com.nanu.chat.signalpoc.ui.ChatActivity { *; }
-keep class com.nanu.chat.signalpoc.fcm.NanuFirebaseMessagingService { *; }
-keep class com.nanu.chat.signalpoc.net.ApiClient { *; }
-keep class com.nanu.chat.signalpoc.net.WsClient { *; }
-keep class com.nanu.chat.signalpoc.crypto.SignalManager { *; }
-keep class com.nanu.chat.signalpoc.store.KeystorePassphraseProvider { *; }

# Encrypted backup: WorkManager instantiates DailyBackupWorker by its serialized
# class name, so the class and its (Context, WorkerParameters) constructor must
# survive R8.
-keep class com.nanu.chat.signalpoc.backup.** { *; }
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class androidx.work.** { *; }

# Keep all ViewModels and their factories (instantiated via reflection by Hilt/Koin/manual)
-keep class com.nanu.chat.signalpoc.ui.vm.** { *; }
-keep class com.nanu.chat.signalpoc.AppViewModelFactory { *; }

# Keep Compose-related classes
-keep class androidx.compose.** { *; }
-keep class androidx.lifecycle.** { *; }

# ─────────────────────────────────────────────────────────────
# Prevent R8 from stripping native library loading
# ─────────────────────────────────────────────────────────────
-keepclassmembers class * {
    native <methods>;
}

# ─────────────────────────────────────────────────────────────
# Desugaring (core library desugaring for libsignal)
# ─────────────────────────────────────────────────────────────
-keep class com.android.tools.r8.** { *; }

# ─────────────────────────────────────────────────────────────
# Gson / JSON org.json (used directly, no reflection issues)
# ─────────────────────────────────────────────────────────────
-keep class org.json.** { *; }
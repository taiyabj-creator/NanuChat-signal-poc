package com.nanu.chat.signalpoc.backup

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.nanu.chat.signalpoc.DeviceIdentity
import com.nanu.chat.signalpoc.net.ApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Runs once a day: encrypts the conversation databases and uploads the result.
 *
 * The worker builds its own [ApiClient] from the persisted session so it works
 * even when the process was started by WorkManager rather than the launcher.
 * It is deliberately quiet on failure — a missed backup must never surface a
 * notification or wake the user.
 */
class DailyBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val manager = BackupManager(applicationContext)
            if (!manager.hasCachedKey()) {
                // No sign-in has happened on this install yet, so there is no
                // key to encrypt with. Succeed quietly; the next sign-in caches
                // the key and the following run will back up.
                Log.d(TAG, "Skipping daily backup: no cached key")
                return@withContext Result.success()
            }

            val sessionPrefs = applicationContext
                .getSharedPreferences("nanuchat_session", Context.MODE_PRIVATE)
            val api = ApiClient(sessionPrefs)

            // Only the first-installed (primary) device owns backups; linked
            // devices receive chat history through Signal multi-device sync.
            // Refresh the role when reachable so a promoted/demoted device is
            // handled without waiting for the app to be opened.
            val remoteMe = runCatching { api.me() }.getOrNull()
            if (remoteMe != null) {
                sessionPrefs.edit()
                    .putBoolean(ApiClient.KEY_IS_PRIMARY_DEVICE, remoteMe.isPrimary)
                    .putBoolean("presence_visible", remoteMe.presenceVisible)
                    .putBoolean("read_receipts_enabled", remoteMe.readReceipts)
                    .apply()
            }
            val isPrimary = remoteMe?.isPrimary
                ?: sessionPrefs.getBoolean(ApiClient.KEY_IS_PRIMARY_DEVICE, true)
            if (!isPrimary) {
                // Secondary devices must not retain a cached backup key.
                manager.clearCachedKey()
                Log.d(TAG, "Skipping daily backup: this is a linked (secondary) device")
                return@withContext Result.success()
            }

            val result = manager.createAndSync(api, DeviceIdentity.of(applicationContext))
            if (result == null) {
                Log.w(TAG, "Daily backup produced no file")
                return@withContext Result.retry()
            }
            Log.d(TAG, "Daily backup complete: ${result.file.name}")
            Result.success()
        } catch (t: Throwable) {
            Log.e(TAG, "Daily backup failed", t)
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "DailyBackupWorker"
    }
}

package com.nanu.chat.signalpoc.backup

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * Schedules the daily encrypted backup.
 *
 * WorkManager owns the cadence: it survives reboots and app updates, and the
 * initial delay aligns the first run to a quiet hour (03:30 local) instead of
 * firing immediately after install.
 */
object BackupScheduler {

    const val WORK_NAME = "nanuchat_daily_backup"

    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<DailyBackupWorker>(1, TimeUnit.DAYS)
            .setConstraints(
                Constraints.Builder()
                    // A backup is small; it does not need Wi-Fi or charging, but
                    // it should not run on a critically low battery.
                    .setRequiresBatteryNotLow(true)
                    .build()
            )
            .setInitialDelay(millisUntilNextRun(), TimeUnit.MILLISECONDS)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME,
            // KEEP: do not reset the schedule every time the app starts.
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    /** Milliseconds until the next 03:30 local time. */
    private fun millisUntilNextRun(): Long {
        val now = Calendar.getInstance()
        val next = (now.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, BACKUP_HOUR)
            set(Calendar.MINUTE, BACKUP_MINUTE)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (before(now)) add(Calendar.DAY_OF_YEAR, 1)
        }
        return (next.timeInMillis - now.timeInMillis).coerceAtLeast(0L)
    }

    private const val BACKUP_HOUR = 3
    private const val BACKUP_MINUTE = 30
}

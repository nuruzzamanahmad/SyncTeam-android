package com.edutech.syncteam.utils

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * Menjadwalkan / membatalkan pemindaian pengingat tenggat memakai WorkManager.
 * Dipanggil ketika sakelar "Pengingat Tenggat" atau "Peringatan Tugas Terbengkalai"
 * diubah pada Pengaturan Notifikasi.
 */
object PengingatScheduler {

    private const val UNIQUE_WORK_NAME = "syncteam_pengingat_tenggat"

    fun sync(context: Context) {
        val prefs = NotificationPrefs(context)
        if (prefs.isDeadlineReminderEnabled() || prefs.isAbandonedTaskEnabled()) {
            enable(context)
        } else {
            disable(context)
        }
    }

    fun enable(context: Context) {
        val request = PeriodicWorkRequestBuilder<PengingatWorker>(6, TimeUnit.HOURS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    fun disable(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
    }
}

package com.edutech.syncteam.utils

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.edutech.syncteam.data.model.Task
import com.edutech.syncteam.data.remote.FirestoreCollections
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

/**
 * Memindai tugas aktif milik pengguna lalu menampilkan pengingat tenggat
 * (H-24 & H-3 jam) serta peringatan tugas terbengkalai.
 * Semua kategori di-gate oleh [NotificationPrefs].
 */
class PengingatWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = NotificationPrefs(applicationContext)
        if (!prefs.isDeadlineReminderEnabled() && !prefs.isAbandonedTaskEnabled()) {
            return Result.success()
        }

        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return Result.success()
        val now = System.currentTimeMillis()

        return try {
            val snapshot = FirebaseFirestore.getInstance()
                .collection(FirestoreCollections.TASKS)
                .whereEqualTo(FirestoreCollections.TaskFields.ASSIGNEE_ID, uid)
                .get()
                .await()

            snapshot.documents.forEach { doc ->
                val task = doc.toObject(Task::class.java)?.copy(id = doc.id) ?: return@forEach
                val isActive = task.status == Task.STATUS_DIKERJAKAN ||
                    task.status == Task.STATUS_PERLU_REVISI
                if (!isActive || task.subDeadlineTimestamp <= 0L) return@forEach

                val remaining = task.subDeadlineTimestamp - now

                if (prefs.isDeadlineReminderEnabled() && remaining > 0L) {
                    when {
                        remaining <= THREE_HOURS_MS -> {
                            if (prefs.shouldNotify("deadline3_${task.id}", SIX_HOURS_MS)) {
                                NotifHelper.notifyDeadline(
                                    applicationContext,
                                    task.title,
                                    "Tersisa kurang dari 3 jam"
                                )
                            }
                        }
                        remaining <= TWENTY_FOUR_HOURS_MS -> {
                            if (prefs.shouldNotify("deadline24_${task.id}", TWELVE_HOURS_MS)) {
                                NotifHelper.notifyDeadline(
                                    applicationContext,
                                    task.title,
                                    "Tersisa kurang dari 24 jam"
                                )
                            }
                        }
                    }
                }

                val isAbandoned = now > task.subDeadlineTimestamp + TWENTY_FOUR_HOURS_MS
                if (prefs.isAbandonedTaskEnabled() && isAbandoned) {
                    if (prefs.shouldNotify("abandoned_${task.id}", TWENTY_FOUR_HOURS_MS)) {
                        NotifHelper.notifyAbandonedTask(applicationContext, task.title)
                    }
                }
            }

            Result.success()
        } catch (e: Exception) {
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val THREE_HOURS_MS = 3L * 60L * 60L * 1000L
        private const val SIX_HOURS_MS = 6L * 60L * 60L * 1000L
        private const val TWELVE_HOURS_MS = 12L * 60L * 60L * 1000L
        private const val TWENTY_FOUR_HOURS_MS = 24L * 60L * 60L * 1000L
    }
}

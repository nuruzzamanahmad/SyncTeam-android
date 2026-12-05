package com.edutech.syncteam.utils

import android.content.Context
import com.edutech.syncteam.data.model.ActivityLog
import com.edutech.syncteam.data.repository.ActivityRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Listener real-time aktivitas tim. Saat aktivitas baru yang membutuhkan aksi
 * masuk, notifikasi lokal ditampilkan melalui [NotifHelper] — yang otomatis
 * memeriksa sakelar Peer Review dan Permintaan Tukar Jobdesk.
 */
class NotifListener(
    private val context: Context,
    private val uid: String
) {
    private val repository = ActivityRepository()
    private val seenIds = mutableSetOf<String>()
    private var primed = false
    private var job: Job? = null

    fun start(scope: CoroutineScope) {
        if (job != null || uid.isBlank()) return
        job = scope.launch {
            repository.observeMyActivities().collect { logs ->
                if (!primed) {
                    logs.forEach { seenIds.add(it.id) }
                    primed = true
                    return@collect
                }

                val newLogs = logs.filter { it.id.isNotBlank() && seenIds.add(it.id) }
                newLogs.forEach { handleNewLog(it) }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    private fun handleNewLog(log: ActivityLog) {
        // Hanya aktivitas dari anggota lain yang memicu pop-up.
        if (log.actorId.isBlank() || log.actorId == uid) return
        when (log.type) {
            ActivityLog.TYPE_BUKTI_DIKIRIM -> NotifHelper.notifyPeerReview(context, log.title)
            ActivityLog.TYPE_TUKAR_TUGAS -> NotifHelper.notifySwapRequest(context, log.message)
            else -> NotifHelper.notifyTeamActivity(context, log.title, log.message)
        }
    }
}

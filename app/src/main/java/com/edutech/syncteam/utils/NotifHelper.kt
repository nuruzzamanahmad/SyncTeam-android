package com.edutech.syncteam.utils

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.edutech.syncteam.R
import com.edutech.syncteam.ui.main.MainActivity

/**
 * Pembungkus notifikasi lokal SyncTeam.
 * Setiap kategori selalu memeriksa [NotificationPrefs] sebelum menampilkan
 * notifikasi sistem, sehingga sakelar di Pengaturan Notifikasi benar-benar berlaku.
 */
object NotifHelper {

    const val CHANNEL_ID = "syncteam_activity_updates"
    private const val CHANNEL_NAME = "Pembaruan Aktivitas SyncTeam"
    private const val CHANNEL_DESC =
        "Pengingat tenggat, peer review, tukar tugas, dan tugas terbengkalai"

    private var nextId = 4200

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = CHANNEL_DESC
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun notifyDeadline(context: Context, taskTitle: String, remainingLabel: String) {
        if (!NotificationPrefs(context).isDeadlineReminderEnabled()) return
        show(context, "Pengingat Tenggat", "$taskTitle · $remainingLabel")
    }

    fun notifyPeerReview(context: Context, taskTitle: String) {
        if (!NotificationPrefs(context).isPeerReviewEnabled()) return
        show(context, "Peer Review & ACC Bukti", "$taskTitle menunggu pemeriksaan bukti")
    }

    fun notifySwapRequest(context: Context, message: String) {
        if (!NotificationPrefs(context).isSwapRequestEnabled()) return
        show(context, "Permintaan Tukar Jobdesk", message)
    }

    fun notifyAbandonedTask(context: Context, taskTitle: String) {
        if (!NotificationPrefs(context).isAbandonedTaskEnabled()) return
        show(context, "Tugas Terbengkalai", "$taskTitle melewati tenggat dan bisa diambil alih")
    }

    /** Pembaruan aktivitas umum dari anggota tim lain. */
    fun notifyTeamActivity(context: Context, title: String, message: String) {
        val prefs = NotificationPrefs(context)
        if (!prefs.isPeerReviewEnabled() && !prefs.isSwapRequestEnabled()) return
        show(
            context,
            title.ifBlank { "Pembaruan Tim SyncTeam" },
            message.ifBlank { "Ada aktivitas baru dari anggota tim." }
        )
    }

    private fun show(context: Context, title: String, message: String) {
        createChannel(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setAutoCancel(true)
            .setContentIntent(pending)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        runCatching { manager.notify(nextId++, notification) }
    }
}

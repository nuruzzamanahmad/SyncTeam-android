package com.edutech.syncteam.utils

import android.content.Context
import android.content.SharedPreferences

/**
 * Penyimpan status 4 sakelar Pengaturan Notifikasi secara lokal (SharedPreferences).
 * Kunci yang sama dipakai saat menyinkronkan ke field `notificationSettings`
 * pada dokumen Firestore `users/{uid}`.
 */
class NotificationPrefs(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isDeadlineReminderEnabled(): Boolean =
        prefs.getBoolean(KEY_DEADLINE, DEFAULT_DEADLINE)

    fun isPeerReviewEnabled(): Boolean =
        prefs.getBoolean(KEY_PEER_REVIEW, DEFAULT_PEER_REVIEW)

    fun isSwapRequestEnabled(): Boolean =
        prefs.getBoolean(KEY_SWAP, DEFAULT_SWAP)

    fun isAbandonedTaskEnabled(): Boolean =
        prefs.getBoolean(KEY_ABANDONED, DEFAULT_ABANDONED)

    fun setDeadlineReminderEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DEADLINE, enabled).apply()
    }

    fun setPeerReviewEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PEER_REVIEW, enabled).apply()
    }

    fun setSwapRequestEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SWAP, enabled).apply()
    }

    fun setAbandonedTaskEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ABANDONED, enabled).apply()
    }

    /** Waktu terakhir layar Notifikasi dibuka (epoch millis). */
    fun getLastSeenNotifTimestamp(): Long = prefs.getLong(KEY_LAST_SEEN_NOTIF, 0L)

    fun setLastSeenNotifTimestamp(timestamp: Long) {
        prefs.edit().putLong(KEY_LAST_SEEN_NOTIF, timestamp).apply()
    }

    fun markNotificationsSeen() {
        setLastSeenNotifTimestamp(System.currentTimeMillis())
    }

    fun toMap(): Map<String, Boolean> = mapOf(
        KEY_DEADLINE to isDeadlineReminderEnabled(),
        KEY_PEER_REVIEW to isPeerReviewEnabled(),
        KEY_SWAP to isSwapRequestEnabled(),
        KEY_ABANDONED to isAbandonedTaskEnabled()
    )

    /** Terapkan nilai dari Firestore tanpa menimpa sakelar yang tidak ada di dokumen. */
    fun applyFromFirestore(settings: Map<String, Boolean>) {
        if (settings.isEmpty()) return
        val editor = prefs.edit()
        settings[KEY_DEADLINE]?.let { editor.putBoolean(KEY_DEADLINE, it) }
        settings[KEY_PEER_REVIEW]?.let { editor.putBoolean(KEY_PEER_REVIEW, it) }
        settings[KEY_SWAP]?.let { editor.putBoolean(KEY_SWAP, it) }
        settings[KEY_ABANDONED]?.let { editor.putBoolean(KEY_ABANDONED, it) }
        editor.apply()
    }

    /**
     * Cegah notifikasi yang sama muncul berulang dalam interval tertentu.
     * Mengembalikan true bila boleh menampilkan notifikasi, lalu mencatat waktunya.
     */
    fun shouldNotify(key: String, minIntervalMs: Long): Boolean {
        val now = System.currentTimeMillis()
        val last = prefs.getLong(notifyKey(key), 0L)
        if (now - last < minIntervalMs) return false
        prefs.edit().putLong(notifyKey(key), now).apply()
        return true
    }

    private fun notifyKey(key: String) = "notif_last_$key"

    companion object {
        const val KEY_DEADLINE = "deadlineReminder"
        const val KEY_PEER_REVIEW = "peerReview"
        const val KEY_SWAP = "swapRequest"
        const val KEY_ABANDONED = "abandonedTask"

        private const val PREFS_NAME = "syncteam_notification_prefs"
        private const val KEY_LAST_SEEN_NOTIF = "lastSeenNotifTimestamp"

        private const val DEFAULT_DEADLINE = true
        private const val DEFAULT_PEER_REVIEW = true
        private const val DEFAULT_SWAP = true
        private const val DEFAULT_ABANDONED = false
    }
}

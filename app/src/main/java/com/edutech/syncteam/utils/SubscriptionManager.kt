package com.edutech.syncteam.utils

import com.edutech.syncteam.data.model.User
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pusat logika monetisasi langganan SyncTeam Pro.
 *
 * Menyimpan seluruh aturan batas paket (Gratis / Trial / Pro) dan
 * kalkulasi akses fitur dalam satu tempat agar konsisten di seluruh
 * lapisan aplikasi (profil, workspace, AI, checkout).
 */
class SubscriptionManager {

    // region Akses Langganan

    /** Pengguna berstatus Pro atau Trial aktif bila masa berlangganan belum kedaluwarsa. */
    fun hasProAccess(user: User?): Boolean {
        if (user == null) return false
        if (user.plan != User.PLAN_PRO && user.plan != User.PLAN_TRIAL) return false
        return (user.subscriptionExpiresAt ?: 0L) > System.currentTimeMillis()
    }

    /** Trial 7 hari aktif bila plan Trial dan masa berlaku belum kedaluwarsa. */
    fun isTrialActive(user: User?): Boolean {
        if (user == null) return false
        if (user.plan != User.PLAN_TRIAL) return false
        return (user.subscriptionExpiresAt ?: 0L) > System.currentTimeMillis()
    }

    /** Trial dapat dimulai bila belum pernah dipakai dan akses Pro belum aktif. */
    fun canStartTrial(user: User?): Boolean {
        return !hasProAccess(user) && user?.hasUsedTrial == false
    }

    // endregion

    // region Batas Paket Akun Gratis

    fun canCreateOrJoinGroup(user: User?, activeGroupCount: Int): Boolean {
        if (hasProAccess(user)) return true
        return activeGroupCount < MAX_FREE_ACTIVE_GROUPS
    }

    fun canUseAiDraft(user: User?, groupAiUsedCount: Int): Boolean {
        if (hasProAccess(user)) return true
        return groupAiUsedCount < MAX_FREE_AI_PER_PROJECT
    }

    // endregion

    // region Utilitas

    fun formatExpiryDate(timestamp: Long?): String {
        val millis = timestamp ?: 0L
        if (millis <= 0L) return "-"
        return SimpleDateFormat("d MMM yyyy", Locale("id", "ID")).format(Date(millis))
    }

    // endregion

    companion object {
        const val MAX_FREE_ACTIVE_GROUPS = 2
        const val MAX_FREE_AI_PER_PROJECT = 3
        const val MAX_FREE_GROUP_MEMBERS = 5
        const val MAX_PRO_GROUP_MEMBERS = 20

        const val TRIAL_DURATION_DAYS = 7L
        const val PRO_SUBSCRIPTION_DAYS = 30L
        const val PRO_SUBSCRIPTION_SEMESTER_DAYS = 120L

        private const val EXPIRY_DATE_PATTERN = "d MMM yyyy"
    }
}

package com.edutech.syncteam.data.model

import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.IgnoreExtraProperties

@IgnoreExtraProperties
data class User(
    val uid: String = "",
    val name: String = "",
    val email: String = "",
    val nimNis: String = "",
    val institution: String = "",
    val avatarUrl: String = "",
    val totalPointsEarned: Int = 0,
    val completedTasksCount: Int = 0,
    val completedProjectsCount: Int = 0,
    val fcmToken: String = "",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val plan: String = PLAN_FREE,
    val subscriptionExpiresAt: Long? = null,
    val hasUsedTrial: Boolean = false,
    /** Foto profil terkompresi (JPEG maks. 200x200, Base64). Null/kosong = tampilkan inisial. */
    val photoBase64: String? = null
) {
    companion object {
        const val PLAN_FREE = "FREE"
        const val PLAN_TRIAL = "TRIAL"
        const val PLAN_PRO = "PRO"
    }

    @Exclude
    fun getInitials(): String {
        val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return when {
            parts.isEmpty() -> "ST"
            parts.size == 1 -> parts[0].take(2).uppercase()
            else -> "${parts.first().first()}${parts.last().first()}".uppercase()
        }
    }

    @Exclude
    fun isProfileComplete(): Boolean {
        return name.isNotBlank() && nimNis.isNotBlank() && institution.isNotBlank()
    }
}

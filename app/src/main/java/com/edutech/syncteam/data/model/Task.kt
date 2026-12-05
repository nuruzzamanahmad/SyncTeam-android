package com.edutech.syncteam.data.model

import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.IgnoreExtraProperties

enum class TaskWeight(val points: Int, val label: String) {
    RINGAN(10, "Ringan · 10p"),
    SEDANG(25, "Sedang · 25p"),
    BERAT(50, "Berat · 50p");

    /** Label pil badge, misalnya "BERAT · 50p". */
    val badgeLabel: String
        get() = "$name · ${points}p"

    companion object {
        fun fromPoints(points: Int): TaskWeight {
            return when {
                points <= 10 -> RINGAN
                points <= 25 -> SEDANG
                else -> BERAT
            }
        }

        fun fromCategory(category: String?): TaskWeight {
            return when (category?.trim()?.uppercase()) {
                "RINGAN" -> RINGAN
                "SEDANG" -> SEDANG
                "BERAT" -> BERAT
                else -> RINGAN
            }
        }
    }
}

@IgnoreExtraProperties
data class Task(
    val id: String = "",
    val groupId: String = "",
    val groupName: String = "",
    val title: String = "",
    val description: String = "",
    val weightCategory: String = TaskWeight.RINGAN.name,
    val points: Int = TaskWeight.RINGAN.points,
    val subDeadlineTimestamp: Long = 0L,
    val completionCriteria: String = "",
    val status: String = STATUS_TERSEDIA,
    val assigneeId: String = "",
    val assigneeName: String = "",
    val proofUrl: String = "",
    val proofImageBase64: String = "",
    val proofAttachmentName: String = "",
    val proofNote: String = "",
    val aiPreCheckSummary: String = "",
    val aiPreCheckPassed: Boolean = false,
    val submittedAt: Long = 0L,
    val reviewerId: String = "",
    val reviewerName: String = "",
    val revisionNote: String = "",
    val reviewedAt: Long = 0L,
    val completedAt: Long = 0L,
    val isTakeover: Boolean = false,
    val originalAssigneeId: String = "",
    val createdBy: String = "",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
) {
    @Exclude
    fun getTaskWeight(): TaskWeight = TaskWeight.fromPoints(points)

    @Exclude
    fun isLightTask(): Boolean = getTaskWeight() == TaskWeight.RINGAN

    @Exclude
    fun isAssignedTo(userId: String): Boolean = assigneeId.isNotBlank() && assigneeId == userId

    @Exclude
    fun isOverdueForTakeover(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val activeForDeadline = status == STATUS_DIKERJAKAN || status == STATUS_PERLU_REVISI
        return activeForDeadline &&
            subDeadlineTimestamp > 0L &&
            (nowMillis - subDeadlineTimestamp) > TAKEOVER_GRACE_PERIOD_MS
    }

    @Exclude
    fun isLockedForUser(userHasClaimedLightTask: Boolean): Boolean {
        return status == STATUS_TERSEDIA && isLightTask() && userHasClaimedLightTask
    }

    @Exclude
    fun canBeClaimedBy(userHasClaimedLightTask: Boolean): Boolean {
        return status == STATUS_TERSEDIA && !isLockedForUser(userHasClaimedLightTask)
    }

    @Exclude
    fun canBeTakenOverBy(userId: String, nowMillis: Long = System.currentTimeMillis()): Boolean {
        return assigneeId.isNotBlank() &&
            assigneeId != userId &&
            isOverdueForTakeover(nowMillis)
    }

    @Exclude
    fun canBeReviewedBy(userId: String): Boolean {
        return status == STATUS_BUTUH_REVIEW && assigneeId.isNotBlank() && assigneeId != userId
    }

    @Exclude
    fun canBeSwappedBy(userId: String): Boolean {
        return isAssignedTo(userId) && (status == STATUS_DIKERJAKAN || status == STATUS_PERLU_REVISI)
    }

    companion object {
        const val STATUS_TERSEDIA = "TERSEDIA"
        const val STATUS_DIKERJAKAN = "DIKERJAKAN"
        const val STATUS_BUTUH_REVIEW = "BUTUH_REVIEW"
        const val STATUS_PERLU_REVISI = "PERLU_REVISI"
        const val STATUS_SELESAI = "SELESAI"

        const val TAKEOVER_GRACE_PERIOD_MS = 24L * 60L * 60L * 1000L
    }
}

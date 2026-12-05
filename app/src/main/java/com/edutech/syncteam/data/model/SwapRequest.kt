package com.edutech.syncteam.data.model

import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.IgnoreExtraProperties

@IgnoreExtraProperties
data class SwapRequest(
    val id: String = "",
    val groupId: String = "",
    val groupName: String = "",
    val requesterId: String = "",
    val requesterName: String = "",
    val requesterTaskId: String = "",
    val requesterTaskTitle: String = "",
    val targetUserId: String = "",
    val targetUserName: String = "",
    val targetTaskId: String = "",
    val targetTaskTitle: String = "",
    val taskPoints: Int = 0,
    val reason: String = "",
    val status: String = STATUS_PENDING,
    val requesterApproved: Boolean = true,
    val targetApproved: Boolean = false,
    val createdAt: Long = 0L,
    val respondedAt: Long = 0L
) {
    @Exclude
    fun isPending(): Boolean = status == STATUS_PENDING

    @Exclude
    fun isMutuallyApproved(): Boolean = requesterApproved && targetApproved

    @Exclude
    fun canRespond(userId: String): Boolean = isPending() && targetUserId == userId

    companion object {
        const val STATUS_PENDING = "PENDING"
        const val STATUS_ACCEPTED = "ACCEPTED"
        const val STATUS_REJECTED = "REJECTED"
        const val STATUS_CANCELLED = "CANCELLED"
    }
}

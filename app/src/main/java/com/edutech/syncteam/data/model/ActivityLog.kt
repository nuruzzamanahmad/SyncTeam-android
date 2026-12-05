package com.edutech.syncteam.data.model

import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.IgnoreExtraProperties

@IgnoreExtraProperties
data class ActivityLog(
    val id: String = "",
    val groupId: String = "",
    val groupName: String = "",
    val type: String = TYPE_TUGAS_DITAMBAHKAN,
    val title: String = "",
    val message: String = "",
    val actorId: String = "",
    val actorName: String = "",
    val targetUserId: String = "",
    val recipientIds: List<String> = emptyList(),
    val taskId: String = "",
    val taskTitle: String = "",
    val swapRequestId: String = "",
    val requiresAction: Boolean = false,
    val actionStatus: String = ACTION_NONE,
    val readBy: List<String> = emptyList(),
    val createdAt: Long = 0L
) {
    @Exclude
    fun isReadBy(userId: String): Boolean = readBy.contains(userId)

    @Exclude
    fun isPendingAction(): Boolean = requiresAction && actionStatus == ACTION_PENDING

    @Exclude
    fun isActionableFor(userId: String): Boolean {
        if (!isPendingAction()) return false
        return when (type) {
            TYPE_BUKTI_DIKIRIM -> actorId != userId
            TYPE_TUKAR_TUGAS -> targetUserId == userId
            else -> targetUserId.isBlank() || targetUserId == userId
        }
    }

    companion object {
        const val TYPE_BUKTI_DIKIRIM = "BUKTI_DIKIRIM"
        const val TYPE_BUKTI_DIACC = "BUKTI_DIACC"
        const val TYPE_BUKTI_REVISI = "BUKTI_REVISI"
        const val TYPE_TUKAR_TUGAS = "TUKAR_TUGAS"
        const val TYPE_TUKAR_DISETUJUI = "TUKAR_DISETUJUI"
        const val TYPE_TUKAR_DITOLAK = "TUKAR_DITOLAK"
        const val TYPE_TUGAS_DIAMBIL = "TUGAS_DIAMBIL"
        const val TYPE_TUGAS_TAKEOVER = "TUGAS_TAKEOVER"
        const val TYPE_ANGGOTA_BERGABUNG = "ANGGOTA_BERGABUNG"
        const val TYPE_TUGAS_DITAMBAHKAN = "TUGAS_DITAMBAHKAN"
        const val TYPE_KELOMPOK_SELESAI = "KELOMPOK_SELESAI"

        const val ACTION_NONE = "NONE"
        const val ACTION_PENDING = "PENDING"
        const val ACTION_APPROVED = "APPROVED"
        const val ACTION_REJECTED = "REJECTED"
    }
}

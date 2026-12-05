package com.edutech.syncteam.data.model

import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.IgnoreExtraProperties
import kotlin.math.ceil

@IgnoreExtraProperties
data class MemberSummary(
    val uid: String = "",
    val name: String = "",
    val nimNis: String = "",
    val earnedPoints: Int = 0,
    val claimedLightTaskCount: Int = 0,
    val joinedAt: Long = 0L
)

@IgnoreExtraProperties
data class Group(
    val id: String = "",
    val name: String = "",
    val courseName: String = "",
    val className: String = "",
    val description: String = "",
    val inviteCode: String = "",
    val leaderId: String = "",
    val leaderName: String = "",
    val memberIds: List<String> = emptyList(),
    val memberDetails: Map<String, MemberSummary> = emptyMap(),
    val totalPoints: Int = 0,
    val earnedPoints: Int = 0,
    val deadlineTimestamp: Long = 0L,
    val status: String = STATUS_AKTIF,
    val aiUsageCount: Int = 0,
    val maxMembers: Int = 5,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
) {
    @Exclude
    fun getMemberCount(): Int = memberIds.size.coerceAtLeast(1)

    @Exclude
    fun getMinPointsPerMember(): Int {
        if (totalPoints <= 0 || memberIds.isEmpty()) return 0
        return ceil(totalPoints.toDouble() / memberIds.size.toDouble()).toInt()
    }

    @Exclude
    fun getProgressPercentage(): Int {
        if (totalPoints <= 0) return 0
        return ((earnedPoints.toFloat() / totalPoints.toFloat()) * 100f).toInt().coerceIn(0, 100)
    }

    @Exclude
    fun isLeader(userId: String): Boolean = leaderId.isNotBlank() && leaderId == userId

    @Exclude
    fun isCompleted(): Boolean = status == STATUS_SELESAI

    @Exclude
    fun getMemberPoints(userId: String): Int = memberDetails[userId]?.earnedPoints ?: 0

    @Exclude
    fun getFormattedClassAndCourse(): String {
        val normalizedClass = normalizeClassName(className)
        return when {
            courseName.isNotBlank() && normalizedClass.isNotBlank() -> "$courseName • Kelas $normalizedClass"
            courseName.isNotBlank() -> courseName
            normalizedClass.isNotBlank() -> "Kelas $normalizedClass"
            else -> ""
        }
    }

    companion object {
        const val STATUS_AKTIF = "AKTIF"
        const val STATUS_SELESAI = "SELESAI"

        private const val INVITE_PREFIX = "GRP-"
        private const val INVITE_CHARSET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        const val INVITE_LINK_PREFIX = "https://syncteam.app/gabung?kode="

        fun normalizeClassName(rawClassName: String): String {
            return rawClassName.trim().uppercase()
        }

        fun generateInviteCode(): String {
            val suffix = buildString {
                repeat(3) {
                    append(INVITE_CHARSET.random())
                }
            }
            return "$INVITE_PREFIX$suffix"
        }

        /** Tautan undangan yang bisa dibagikan, mis. https://syncteam.app/gabung?kode=GRP-ABC */
        fun buildInviteLink(inviteCode: String): String = "$INVITE_LINK_PREFIX$inviteCode"

        /**
         * Menerima kode langsung ("GRP-ABC" / "ABC") maupun tautan lengkap
         * ("https://syncteam.app/gabung?kode=GRP-ABC"). Hasil selalu diubah
         * ke huruf besar dan dinormalisasi ke format kode undangan.
         */
        fun normalizeInviteCodeInput(rawInput: String): String {
            var value = rawInput.trim()

            // Ambil nilai parameter "kode" bila input berupa tautan undangan.
            val kodeIndex = value.indexOf("kode=", ignoreCase = true)
            if (kodeIndex >= 0) {
                value = value.substring(kodeIndex + "kode=".length)
                value = value.substringBefore('&')
                    .substringBefore('#')
                    .substringBefore('?')
                    .substringBefore('/')
            } else if (value.contains('/')) {
                // Dukung tautan lama berbentuk ".../join/GRP-XXX".
                value = value.substringAfterLast('/')
            }

            value = value.trim().uppercase().replace(" ", "")
            return when {
                value.startsWith(INVITE_PREFIX) -> value
                value.length == 3 -> "$INVITE_PREFIX$value"
                else -> value
            }
        }
    }
}

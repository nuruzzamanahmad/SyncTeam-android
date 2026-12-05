package com.edutech.syncteam.data.remote

/**
 * Skema koleksi Cloud Firestore untuk aplikasi SyncTeam.
 *
 * Struktur koleksi tingkat atas (top-level collections):
 * 1. `users/{uid}` -> Dokumen profil mahasiswa/siswa (`User`).
 * 2. `groups/{groupId}` -> Dokumen kelompok kerja (`Group`), termasuk `memberIds` dan ringkasan `memberDetails`.
 * 3. `tasks/{taskId}` -> Dokumen tugas kelompok (`Task`), terhubung via `groupId` dan `assigneeId`.
 * 4. `activities/{activityId}` -> Log aktivitas & notifikasi real-time (`ActivityLog`), difilter via `recipientIds`.
 * 5. `swap_requests/{requestId}` -> Permintaan tukar tugas berbobot setara (`SwapRequest`).
 */
object FirestoreCollections {
    const val USERS = "users"
    const val GROUPS = "groups"
    const val TASKS = "tasks"
    const val ACTIVITIES = "activities"
    const val SWAP_REQUESTS = "swap_requests"
    const val TRANSACTIONS = "transactions"

    object UserFields {
        const val UID = "uid"
        const val NAME = "name"
        const val EMAIL = "email"
        const val NIM_NIS = "nimNis"
        const val INSTITUTION = "institution"
        const val AVATAR_URL = "avatarUrl"
        const val PHOTO_BASE64 = "photoBase64"
        const val TOTAL_POINTS_EARNED = "totalPointsEarned"
        const val COMPLETED_TASKS_COUNT = "completedTasksCount"
        const val COMPLETED_PROJECTS_COUNT = "completedProjectsCount"
        const val NOTIFICATION_SETTINGS = "notificationSettings"
        const val UPDATED_AT = "updatedAt"
    }

    object SubscriptionFields {
        const val PLAN = "plan"
        const val SUBSCRIPTION_EXPIRES_AT = "subscriptionExpiresAt"
        const val HAS_USED_TRIAL = "hasUsedTrial"
    }

    object GroupFields {
        const val ID = "id"
        const val INVITE_CODE = "inviteCode"
        const val LEADER_ID = "leaderId"
        const val MEMBER_IDS = "memberIds"
        const val MEMBER_DETAILS = "memberDetails"
        const val TOTAL_POINTS = "totalPoints"
        const val EARNED_POINTS = "earnedPoints"
        const val DEADLINE_TIMESTAMP = "deadlineTimestamp"
        const val STATUS = "status"
        const val AI_USAGE_COUNT = "aiUsageCount"
        const val MAX_MEMBERS = "maxMembers"
        const val UPDATED_AT = "updatedAt"
    }

    object TaskFields {
        const val ID = "id"
        const val GROUP_ID = "groupId"
        const val ASSIGNEE_ID = "assigneeId"
        const val ASSIGNEE_NAME = "assigneeName"
        const val STATUS = "status"
        const val POINTS = "points"
        const val SUB_DEADLINE_TIMESTAMP = "subDeadlineTimestamp"
        const val COMPLETION_CRITERIA = "completionCriteria"
        const val UPDATED_AT = "updatedAt"
    }

    object ActivityFields {
        const val GROUP_ID = "groupId"
        const val RECIPIENT_IDS = "recipientIds"
        const val TARGET_USER_ID = "targetUserId"
        const val REQUIRES_ACTION = "requiresAction"
        const val ACTION_STATUS = "actionStatus"
        const val READ_BY = "readBy"
        const val CREATED_AT = "createdAt"
    }

    object SwapRequestFields {
        const val GROUP_ID = "groupId"
        const val REQUESTER_ID = "requesterId"
        const val TARGET_USER_ID = "targetUserId"
        const val STATUS = "status"
        const val TARGET_APPROVED = "targetApproved"
        const val RESPONDED_AT = "respondedAt"
    }
}

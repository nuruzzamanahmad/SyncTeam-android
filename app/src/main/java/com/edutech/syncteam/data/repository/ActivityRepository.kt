package com.edutech.syncteam.data.repository

import com.edutech.syncteam.data.model.ActivityLog
import com.edutech.syncteam.data.remote.FirestoreCollections
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class ActivityRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    private val activities = db.collection(FirestoreCollections.ACTIVITIES)

    private fun uid(): String = auth.currentUser?.uid ?: error("Belum login")

    fun observeMyActivities(): Flow<List<ActivityLog>> = callbackFlow {
        val myUid = uid()
        val reg = activities.whereArrayContains(FirestoreCollections.ActivityFields.RECIPIENT_IDS, myUid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    close()
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { doc ->
                    doc.toObject(ActivityLog::class.java)?.copy(id = doc.id)
                }?.sortedByDescending { it.createdAt } ?: emptyList()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    suspend fun getActivity(activityId: String): ActivityLog? {
        val snap = activities.document(activityId).get().await()
        return snap.toObject(ActivityLog::class.java)?.copy(id = snap.id)
    }

    suspend fun createActivity(activity: ActivityLog): ActivityLog {
        val actor = activity.actorId.ifBlank { uid() }
        val ref = if (activity.id.isBlank()) activities.document() else activities.document(activity.id)
        val payload = activity.copy(
            id = ref.id,
            actorId = actor,
            createdAt = if (activity.createdAt > 0L) activity.createdAt else System.currentTimeMillis()
        )
        ref.set(payload).await()
        return payload
    }

    suspend fun logTaskAdded(
        groupId: String,
        groupName: String,
        taskTitle: String,
        taskId: String,
        actorName: String,
        recipientIds: List<String>
    ) = createActivity(
        ActivityLog(
            groupId = groupId,
            groupName = groupName,
            type = ActivityLog.TYPE_TUGAS_DITAMBAHKAN,
            title = "Tugas baru: $taskTitle",
            message = "Jobdesk baru ditambahkan ke kelompok $groupName.",
            actorName = actorName,
            recipientIds = recipientIds,
            taskId = taskId,
            taskTitle = taskTitle,
            readBy = emptyList()
        )
    )

    suspend fun logProofSubmitted(
        groupId: String,
        groupName: String,
        task: com.edutech.syncteam.data.model.Task,
        actorName: String,
        recipientIds: List<String>
    ) = createActivity(
        ActivityLog(
            groupId = groupId,
            groupName = groupName,
            type = ActivityLog.TYPE_BUKTI_DIKIRIM,
            title = "Bukti menunggu review",
            message = "$actorName mengirim bukti untuk \"${task.title}\" (${task.points}p).",
            actorName = actorName,
            recipientIds = recipientIds,
            taskId = task.id,
            taskTitle = task.title,
            requiresAction = true,
            actionStatus = ActivityLog.ACTION_PENDING,
            readBy = emptyList()
        )
    )

    suspend fun logProofApproved(
        groupId: String,
        groupName: String,
        taskTitle: String,
        taskId: String,
        actorName: String,
        assigneeName: String,
        recipientIds: List<String>
    ) = createActivity(
        ActivityLog(
            groupId = groupId,
            groupName = groupName,
            type = ActivityLog.TYPE_BUKTI_DIACC,
            title = "Bukti disetujui",
            message = "$actorName menyetujui bukti $assigneeName untuk \"$taskTitle\".",
            actorName = actorName,
            recipientIds = recipientIds,
            taskId = taskId,
            taskTitle = taskTitle,
            actionStatus = ActivityLog.ACTION_APPROVED,
            readBy = emptyList()
        )
    )

    suspend fun logProofRevision(
        groupId: String,
        groupName: String,
        taskTitle: String,
        taskId: String,
        actorName: String,
        assigneeName: String,
        recipientIds: List<String>
    ) = createActivity(
        ActivityLog(
            groupId = groupId,
            groupName = groupName,
            type = ActivityLog.TYPE_BUKTI_REVISI,
            title = "Bukti perlu revisi",
            message = "$actorName meminta revisi bukti $assigneeName untuk \"$taskTitle\".",
            actorName = actorName,
            recipientIds = recipientIds,
            taskId = taskId,
            taskTitle = taskTitle,
            actionStatus = ActivityLog.ACTION_REJECTED,
            readBy = emptyList()
        )
    )

    suspend fun logSwapRequested(
        groupId: String,
        groupName: String,
        requesterName: String,
        targetName: String,
        targetUserId: String,
        myTaskTitle: String,
        targetTaskTitle: String,
        swapRequestId: String,
        actorName: String,
        recipientIds: List<String>
    ) = createActivity(
        ActivityLog(
            groupId = groupId,
            groupName = groupName,
            type = ActivityLog.TYPE_TUKAR_TUGAS,
            title = "Permintaan tukar tugas",
            message = "$requesterName ingin menukar \"$myTaskTitle\" dengan \"$targetTaskTitle\" milik $targetName.",
            actorName = actorName,
            targetUserId = targetUserId,
            recipientIds = recipientIds,
            taskTitle = myTaskTitle,
            swapRequestId = swapRequestId,
            requiresAction = true,
            actionStatus = ActivityLog.ACTION_PENDING,
            readBy = emptyList()
        )
    )

    suspend fun logSwapResolved(
        groupId: String,
        groupName: String,
        accepted: Boolean,
        targetUserId: String,
        actorName: String,
        recipientIds: List<String>
    ) = createActivity(
        ActivityLog(
            groupId = groupId,
            groupName = groupName,
            type = if (accepted) ActivityLog.TYPE_TUKAR_DISETUJUI else ActivityLog.TYPE_TUKAR_DITOLAK,
            title = if (accepted) "Tukar tugas disetujui" else "Tukar tugas ditolak",
            message = "$actorName ${if (accepted) "menyetujui" else "menolak"} permintaan tukar tugas.",
            actorName = actorName,
            targetUserId = targetUserId,
            recipientIds = recipientIds,
            actionStatus = if (accepted) ActivityLog.ACTION_APPROVED else ActivityLog.ACTION_REJECTED,
            readBy = emptyList()
        )
    )

    suspend fun logTaskClaimed(
        groupId: String,
        groupName: String,
        taskTitle: String,
        taskId: String,
        actorName: String,
        recipientIds: List<String>
    ) = createActivity(
        ActivityLog(
            groupId = groupId,
            groupName = groupName,
            type = ActivityLog.TYPE_TUGAS_DIAMBIL,
            title = "Tugas diklaim",
            message = "$actorName mengklaim \"$taskTitle\".",
            actorName = actorName,
            recipientIds = recipientIds,
            taskId = taskId,
            taskTitle = taskTitle,
            readBy = emptyList()
        )
    )

    suspend fun logTaskTakeover(
        groupId: String,
        groupName: String,
        taskTitle: String,
        taskId: String,
        actorName: String,
        previousAssigneeName: String,
        recipientIds: List<String>
    ) = createActivity(
        ActivityLog(
            groupId = groupId,
            groupName = groupName,
            type = ActivityLog.TYPE_TUGAS_TAKEOVER,
            title = "Tugas diambil alih",
            message = "$actorName mengambil alih \"$taskTitle\" dari $previousAssigneeName.",
            actorName = actorName,
            recipientIds = recipientIds,
            taskId = taskId,
            taskTitle = taskTitle,
            requiresAction = false,
            actionStatus = ActivityLog.ACTION_NONE,
            readBy = emptyList()
        )
    )

    suspend fun markRead(activityId: String) {
        val myUid = uid()
        val snap = activities.document(activityId).get().await()
        val log = snap.toObject(ActivityLog::class.java) ?: return
        if (log.readBy.contains(myUid)) return
        activities.document(activityId).update(
            mapOf(FirestoreCollections.ActivityFields.READ_BY to log.readBy + myUid)
        ).await()
    }

    suspend fun resolveAction(activityId: String) {
        activities.document(activityId).update(
            mapOf(
                FirestoreCollections.ActivityFields.REQUIRES_ACTION to false,
                FirestoreCollections.ActivityFields.ACTION_STATUS to ActivityLog.ACTION_APPROVED
            )
        ).await()
    }
}

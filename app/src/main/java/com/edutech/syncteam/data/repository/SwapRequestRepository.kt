package com.edutech.syncteam.data.repository

import com.edutech.syncteam.data.model.ActivityLog
import com.edutech.syncteam.data.model.SwapRequest
import com.edutech.syncteam.data.model.Task
import com.edutech.syncteam.data.remote.FirestoreCollections
import com.edutech.syncteam.utils.FirebaseErrorMapper
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.tasks.await

class SwapRequestRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    private val collection = db.collection(FirestoreCollections.SWAP_REQUESTS)
    private val tasks = db.collection(FirestoreCollections.TASKS)
    private val activities = db.collection(FirestoreCollections.ACTIVITIES)

    private fun uid(): String = auth.currentUser?.uid ?: error("Belum login")

    fun observeIncoming(): Flow<List<SwapRequest>> = observeByField(FirestoreCollections.SwapRequestFields.TARGET_USER_ID)

    fun observeOutgoing(): Flow<List<SwapRequest>> = observeByField(FirestoreCollections.SwapRequestFields.REQUESTER_ID)

    fun observeMySwaps(): Flow<List<SwapRequest>> = combine(observeIncoming(), observeOutgoing()) { incoming, outgoing ->
        (incoming + outgoing).distinctBy { it.id }.sortedByDescending { it.createdAt }
    }

    private fun observeByField(field: String): Flow<List<SwapRequest>> = callbackFlow {
        val myUid = uid()
        val reg = collection.whereEqualTo(field, myUid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    close()
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { doc ->
                    doc.toObject(SwapRequest::class.java)?.copy(id = doc.id)
                }?.sortedByDescending { it.createdAt } ?: emptyList()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    suspend fun getSwapRequest(requestId: String): SwapRequest? {
        val snap = collection.document(requestId).get().await()
        return snap.toObject(SwapRequest::class.java)?.copy(id = snap.id)
    }

    suspend fun createSwapRequest(
        groupId: String,
        groupName: String,
        requesterName: String,
        myTask: Task,
        targetUser: com.edutech.syncteam.data.model.MemberSummary,
        targetTask: Task,
        reason: String = ""
    ): SwapRequest {
        val myUid = uid()
        require(myTask.assigneeId == myUid) { "Hanya pemilik tugas yang bisa mengajukan tukar" }
        require(targetTask.assigneeId == targetUser.uid) { "Target tugas tidak sesuai pemiliknya" }
        require(myTask.points == targetTask.points) { "Bobot tugas harus setara" }
        require(myTask.groupId == groupId && targetTask.groupId == groupId) { "Tugas harus dalam kelompok yang sama" }

        val now = System.currentTimeMillis()
        val ref = collection.document()
        val request = SwapRequest(
            id = ref.id,
            groupId = groupId,
            groupName = groupName,
            requesterId = myUid,
            requesterName = requesterName,
            requesterTaskId = myTask.id,
            requesterTaskTitle = myTask.title,
            targetUserId = targetUser.uid,
            targetUserName = targetUser.name,
            targetTaskId = targetTask.id,
            targetTaskTitle = targetTask.title,
            taskPoints = myTask.points,
            reason = reason.trim(),
            status = SwapRequest.STATUS_PENDING,
            requesterApproved = true,
            targetApproved = false,
            createdAt = now,
            respondedAt = 0L
        )
        ref.set(request).await()

        // log for target (actionable) + requester
        val logRef = activities.document()
        runCatching {
            logRef.set(
                ActivityLog(
                    id = logRef.id,
                    groupId = groupId,
                    groupName = groupName,
                    type = ActivityLog.TYPE_TUKAR_TUGAS,
                    title = "Permintaan tukar tugas",
                    message = "$requesterName ingin menukar \"${myTask.title}\" dengan \"${targetTask.title}\" milik ${targetUser.name}.",
                    actorId = myUid,
                    actorName = requesterName,
                    targetUserId = targetUser.uid,
                    recipientIds = listOf(targetUser.uid, myUid),
                    taskId = myTask.id,
                    taskTitle = myTask.title,
                    swapRequestId = ref.id,
                    requiresAction = true,
                    actionStatus = ActivityLog.ACTION_PENDING,
                    readBy = listOf(myUid),
                    createdAt = now
                )
            ).await()
        }

        return request
    }

    suspend fun respondToSwap(requestId: String, accept: Boolean): SwapRequest {
        val myUid = uid()
        val request = getSwapRequest(requestId) ?: error("Permintaan tidak ditemukan")
        if (request.targetUserId != myUid) error("Hanya target yang bisa merespons")
        if (!request.isPending()) error("Permintaan sudah diproses")

        return if (accept) acceptSwapRequest(request, myUid) else rejectSwapRequest(request, myUid)
    }

    /**
     * Menyetujui tukar tugas secara atomik. Permintaan dan kedua tugas dibaca
     * ulang lebih dulu untuk memastikan statusnya masih valid, lalu pertukaran
     * pemilik kedua tugas disimpan dalam satu WriteBatch.
     */
    private suspend fun acceptSwapRequest(request: SwapRequest, myUid: String): SwapRequest {
        val now = System.currentTimeMillis()
        val requestRef = collection.document(request.id)
        val requesterTaskRef = tasks.document(request.requesterTaskId)
        val targetTaskRef = tasks.document(request.targetTaskId)

        val latestRequest = requestRef.get().await().toObject(SwapRequest::class.java)
            ?: error("Permintaan tidak ditemukan")
        if (!latestRequest.isPending()) error("Permintaan sudah diproses")
        if (latestRequest.targetUserId != myUid) error("Hanya target yang bisa merespons")

        val requesterTask = requesterTaskRef.get().await().toObject(Task::class.java)
            ?: error("Tugas pengaju tidak ditemukan")
        val targetTask = targetTaskRef.get().await().toObject(Task::class.java)
            ?: error("Tugas target tidak ditemukan")

        val requesterActive = requesterTask.status == Task.STATUS_DIKERJAKAN ||
            requesterTask.status == Task.STATUS_PERLU_REVISI
        val targetActive = targetTask.status == Task.STATUS_DIKERJAKAN ||
            targetTask.status == Task.STATUS_PERLU_REVISI
        if (!requesterActive || !targetActive) {
            error("Tugas sudah berubah status sehingga tukar tidak bisa diproses")
        }
        if (requesterTask.assigneeId != latestRequest.requesterId ||
            targetTask.assigneeId != latestRequest.targetUserId
        ) {
            error("Kepemilikan tugas sudah berubah sehingga tukar tidak bisa diproses")
        }

        val batch = db.batch()
        batch.update(
            requestRef,
            mapOf(
                FirestoreCollections.SwapRequestFields.STATUS to SwapRequest.STATUS_ACCEPTED,
                FirestoreCollections.SwapRequestFields.TARGET_APPROVED to true,
                FirestoreCollections.SwapRequestFields.RESPONDED_AT to now
            )
        )
        batch.update(
            requesterTaskRef,
            mapOf(
                FirestoreCollections.TaskFields.ASSIGNEE_ID to latestRequest.targetUserId,
                FirestoreCollections.TaskFields.ASSIGNEE_NAME to latestRequest.targetUserName,
                FirestoreCollections.TaskFields.UPDATED_AT to now
            )
        )
        batch.update(
            targetTaskRef,
            mapOf(
                FirestoreCollections.TaskFields.ASSIGNEE_ID to latestRequest.requesterId,
                FirestoreCollections.TaskFields.ASSIGNEE_NAME to latestRequest.requesterName,
                FirestoreCollections.TaskFields.UPDATED_AT to now
            )
        )
        try {
            batch.commit().await()
        } catch (e: Exception) {
            throw IllegalStateException(
                FirebaseErrorMapper.message(e, "Gagal memproses tukar tugas"),
                e
            )
        }

        resolveRelatedActivities(latestRequest, approved = true)
        writeResolutionLog(latestRequest, approved = true, actorId = myUid, now = now)

        return latestRequest.copy(
            status = SwapRequest.STATUS_ACCEPTED,
            targetApproved = true,
            respondedAt = now
        )
    }

    private suspend fun rejectSwapRequest(request: SwapRequest, myUid: String): SwapRequest {
        val now = System.currentTimeMillis()
        val requestRef = collection.document(request.id)
        val latestRequest = requestRef.get().await().toObject(SwapRequest::class.java)
            ?: error("Permintaan tidak ditemukan")
        if (!latestRequest.isPending()) error("Permintaan sudah diproses")

        try {
            requestRef.update(
                mapOf(
                    FirestoreCollections.SwapRequestFields.STATUS to SwapRequest.STATUS_REJECTED,
                    FirestoreCollections.SwapRequestFields.TARGET_APPROVED to false,
                    FirestoreCollections.SwapRequestFields.RESPONDED_AT to now
                )
            ).await()
        } catch (e: Exception) {
            throw IllegalStateException(
                FirebaseErrorMapper.message(e, "Gagal menolak permintaan tukar"),
                e
            )
        }

        resolveRelatedActivities(latestRequest, approved = false)
        writeResolutionLog(latestRequest, approved = false, actorId = myUid, now = now)

        return latestRequest.copy(
            status = SwapRequest.STATUS_REJECTED,
            targetApproved = false,
            respondedAt = now
        )
    }

    private suspend fun resolveRelatedActivities(request: SwapRequest, approved: Boolean) {
        runCatching {
            val related = activities
                .whereEqualTo("swapRequestId", request.id)
                .whereEqualTo(FirestoreCollections.ActivityFields.GROUP_ID, request.groupId)
                .get().await()
            related.documents.forEach { doc ->
                doc.reference.update(
                    mapOf(
                        FirestoreCollections.ActivityFields.REQUIRES_ACTION to false,
                        FirestoreCollections.ActivityFields.ACTION_STATUS to
                            if (approved) ActivityLog.ACTION_APPROVED else ActivityLog.ACTION_REJECTED
                    )
                )
            }
        }
    }

    private suspend fun writeResolutionLog(
        request: SwapRequest,
        approved: Boolean,
        actorId: String,
        now: Long
    ) {
        val logRef = activities.document()
        runCatching {
            logRef.set(
                ActivityLog(
                    id = logRef.id,
                    groupId = request.groupId,
                    groupName = request.groupName,
                    type = if (approved) ActivityLog.TYPE_TUKAR_DISETUJUI else ActivityLog.TYPE_TUKAR_DITOLAK,
                    title = if (approved) "Tukar tugas disetujui" else "Tukar tugas ditolak",
                    message = "${request.targetUserName} ${if (approved) "menyetujui" else "menolak"} permintaan tukar tugas.",
                    actorId = actorId,
                    actorName = request.targetUserName,
                    targetUserId = request.requesterId,
                    recipientIds = listOf(request.requesterId, request.targetUserId),
                    swapRequestId = request.id,
                    actionStatus = if (approved) ActivityLog.ACTION_APPROVED else ActivityLog.ACTION_REJECTED,
                    readBy = listOf(actorId),
                    createdAt = now
                )
            ).await()
        }
    }

    suspend fun cancelSwap(requestId: String) {
        val myUid = uid()
        val ref = collection.document(requestId)
        val request = ref.get().await().toObject(SwapRequest::class.java) ?: error("Permintaan tidak ditemukan")
        if (request.requesterId != myUid) error("Hanya pengirim yang bisa membatalkan")
        if (!request.isPending()) error("Permintaan sudah diproses")
        ref.update(
            mapOf(
                FirestoreCollections.SwapRequestFields.STATUS to SwapRequest.STATUS_CANCELLED,
                FirestoreCollections.SwapRequestFields.RESPONDED_AT to System.currentTimeMillis()
            )
        ).await()
    }
}

package com.edutech.syncteam.data.repository

import com.edutech.syncteam.data.model.ActivityLog
import com.edutech.syncteam.data.model.Group
import com.edutech.syncteam.data.model.Task
import com.edutech.syncteam.data.model.TaskDraft
import com.edutech.syncteam.data.remote.FirestoreCollections
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class TaskRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    private val tasks = db.collection(FirestoreCollections.TASKS)
    private val groups = db.collection(FirestoreCollections.GROUPS)
    private val activities = db.collection(FirestoreCollections.ACTIVITIES)

    private fun uid(): String = auth.currentUser?.uid ?: error("Belum login")

    fun observeTasksByGroup(groupId: String): Flow<List<Task>> = callbackFlow {
        val reg = tasks.whereEqualTo(FirestoreCollections.TaskFields.GROUP_ID, groupId)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    close()
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { doc ->
                    doc.toObject(Task::class.java)?.copy(id = doc.id)
                }?.sortedWith(compareBy<Task> { statusOrder(it.status) }.thenBy { it.subDeadlineTimestamp.takeIf { t -> t > 0 } ?: Long.MAX_VALUE })
                    ?: emptyList()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    fun observeTasksForGroups(groupIds: List<String>): Flow<List<Task>> = callbackFlow {
        if (groupIds.isEmpty()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        // Firestore whereIn limited to 10. For demo this is fine; split if needed.
        val chunks = groupIds.distinct().chunked(10)
        val latestByChunk = MutableList(chunks.size) { emptyList<Task>() }
        val regs = chunks.mapIndexed { index, chunk ->
            tasks.whereIn(FirestoreCollections.TaskFields.GROUP_ID, chunk)
                .addSnapshotListener { snap, err ->
                    if (err != null) {
                        close()
                        return@addSnapshotListener
                    }
                    latestByChunk[index] = snap?.documents?.mapNotNull { doc ->
                        doc.toObject(Task::class.java)?.copy(id = doc.id)
                    } ?: emptyList()
                    trySend(latestByChunk.flatten())
                }
        }
        awaitClose { regs.forEach { it.remove() } }
    }

    suspend fun getTask(taskId: String): Task? {
        val snap = tasks.document(taskId).get().await()
        return snap.toObject(Task::class.java)?.copy(id = snap.id)
    }

    /** Mengambil seluruh tugas dalam satu kelompok (sekali baca, tanpa listener). */
    suspend fun getTasksByGroup(groupId: String): List<Task> {
        val snap = tasks.whereEqualTo(FirestoreCollections.TaskFields.GROUP_ID, groupId)
            .get().await()
        return snap.documents.mapNotNull { doc ->
            doc.toObject(Task::class.java)?.copy(id = doc.id)
        }
    }

    suspend fun publishDrafts(
        groupId: String,
        groupName: String,
        actorName: String,
        drafts: List<TaskDraft>,
        sourceTaskId: String = ""
    ): List<Task> {
        val myUid = uid()
        val now = System.currentTimeMillis()
        val groupSnap = groups.document(groupId).get().await()
        val group = groupSnap.toObject(Group::class.java)?.copy(id = groupSnap.id)
            ?: error("Kelompok tidak ditemukan")

        // Tugas asal (bila proses pecah dengan AI) akan dihapus pada batch yang sama.
        var sourcePoints = 0
        val sourceTaskRef = sourceTaskId.takeIf { it.isNotBlank() }?.let { tasks.document(it) }
        if (sourceTaskRef != null) {
            val sourceTask = sourceTaskRef.get().await().toObject(Task::class.java)
            if (sourceTask != null) sourcePoints = sourceTask.points
        }

        val batch = db.batch()
        val createdTasks = mutableListOf<Task>()
        var pointsAdded = 0
        drafts.forEach { draft ->
            val ref = tasks.document()
            val task = draft.toTask(
                taskId = ref.id,
                groupId = groupId,
                groupName = groupName,
                createdBy = myUid,
                nowMillis = now
            )
            pointsAdded += task.points
            createdTasks += task
            batch.set(ref, task)
        }

        if (sourceTaskRef != null) {
            batch.delete(sourceTaskRef)
        }

        val groupRef = groups.document(groupId)
        batch.update(
            groupRef,
            mapOf(
                FirestoreCollections.GroupFields.TOTAL_POINTS to
                    FieldValue.increment((pointsAdded - sourcePoints).toLong()),
                FirestoreCollections.GroupFields.UPDATED_AT to now
            )
        )
        batch.commit().await()

        // activity log best effort
        val logRef = activities.document()
        val isSplit = sourceTaskRef != null
        val log = ActivityLog(
            id = logRef.id,
            groupId = groupId,
            groupName = groupName,
            type = ActivityLog.TYPE_TUGAS_DITAMBAHKAN,
            title = if (isSplit) {
                "${drafts.size} sub-tugas hasil pecah AI dipublikasikan"
            } else {
                "${drafts.size} tugas baru dipublikasikan"
            },
            message = if (isSplit) {
                "$actorName memecah satu tugas menjadi ${drafts.size} sub-tugas dengan bantuan AI di $groupName."
            } else {
                "$actorName menambahkan ${drafts.size} tugas ke $groupName."
            },
            actorId = myUid,
            actorName = actorName,
            recipientIds = group.memberIds,
            requiresAction = false,
            actionStatus = ActivityLog.ACTION_NONE,
            readBy = listOf(myUid),
            createdAt = now
        )
        runCatching { logRef.set(log).await() }
        return createdTasks
    }

    suspend fun claimTask(taskId: String, userName: String) {
        val myUid = uid()
        val now = System.currentTimeMillis()
        val taskRef = tasks.document(taskId)
        db.runTransaction { tx ->
            val taskSnap = tx.get(taskRef)
            val task = taskSnap.toObject(Task::class.java)?.copy(id = taskSnap.id)
                ?: error("Tugas tidak ditemukan")
            if (task.status != Task.STATUS_TERSEDIA) error("Tugas sudah tidak tersedia")
            val groupRef = groups.document(task.groupId)
            val groupSnap = tx.get(groupRef)
            val group = groupSnap.toObject(Group::class.java)?.copy(id = groupSnap.id)
                ?: error("Kelompok tidak ditemukan")
            val myMember = group.memberDetails[myUid]
            val hasClaimedLight = (myMember?.claimedLightTaskCount ?: 0) > 0
            if (task.isLightTask() && hasClaimedLight) {
                error("Kamu sudah mengambil tugas Ringan. Ambil tugas Sedang/Berat.")
            }

            tx.update(
                taskRef,
                mapOf(
                    FirestoreCollections.TaskFields.STATUS to Task.STATUS_DIKERJAKAN,
                    FirestoreCollections.TaskFields.ASSIGNEE_ID to myUid,
                    FirestoreCollections.TaskFields.ASSIGNEE_NAME to userName,
                    FirestoreCollections.TaskFields.UPDATED_AT to now
                )
            )

            val updates = mutableMapOf<String, Any>(
                FirestoreCollections.GroupFields.UPDATED_AT to now
            )
            if (task.isLightTask()) {
                updates["${FirestoreCollections.GroupFields.MEMBER_DETAILS}.$myUid.claimedLightTaskCount"] =
                    FieldValue.increment(1)
                updates["${FirestoreCollections.GroupFields.MEMBER_DETAILS}.$myUid.uid"] = myUid
                updates["${FirestoreCollections.GroupFields.MEMBER_DETAILS}.$myUid.name"] = userName
            }
            tx.update(groupRef, updates)
        }.await()

        // activity best-effort
        val task = getTask(taskId) ?: return
        val group = groups.document(task.groupId).get().await().toObject(Group::class.java)
        val logRef = activities.document()
        runCatching {
            logRef.set(
                ActivityLog(
                    id = logRef.id,
                    groupId = task.groupId,
                    groupName = task.groupName,
                    type = ActivityLog.TYPE_TUGAS_DIAMBIL,
                    title = "Tugas diklaim",
                    message = "$userName mengklaim \"${task.title}\".",
                    actorId = myUid,
                    actorName = userName,
                    recipientIds = group?.memberIds ?: emptyList(),
                    taskId = task.id,
                    taskTitle = task.title,
                    actionStatus = ActivityLog.ACTION_NONE,
                    readBy = listOf(myUid),
                    createdAt = now
                )
            ).await()
        }
    }

    suspend fun submitProof(
        taskId: String,
        proofImageBase64: String,
        proofAttachmentName: String,
        proofLink: String,
        proofNote: String,
        aiSummary: String,
        aiPassed: Boolean,
        actorName: String
    ) {
        val myUid = uid()
        val now = System.currentTimeMillis()
        val taskRef = tasks.document(taskId)
        val taskSnap = taskRef.get().await()
        val task = taskSnap.toObject(Task::class.java)?.copy(id = taskSnap.id)
            ?: error("Tugas tidak ditemukan")
        if (!task.isAssignedTo(myUid)) error("Ini bukan tugasmu")
        val group = groups.document(task.groupId).get().await().toObject(Group::class.java)
            ?: error("Kelompok tidak ditemukan")

        taskRef.update(
            mapOf(
                "status" to Task.STATUS_BUTUH_REVIEW,
                "proofUrl" to proofLink.trim(),
                "proofImageBase64" to proofImageBase64,
                "proofAttachmentName" to proofAttachmentName,
                "proofNote" to proofNote.trim(),
                "aiPreCheckSummary" to aiSummary.trim(),
                "aiPreCheckPassed" to aiPassed,
                "submittedAt" to now,
                "updatedAt" to now,
                "revisionNote" to ""
            )
        ).await()

        val logRef = activities.document()
        val recipients = group.memberIds.filter { it != myUid }
        runCatching {
            logRef.set(
                ActivityLog(
                    id = logRef.id,
                    groupId = task.groupId,
                    groupName = task.groupName.ifBlank { group.courseName.ifBlank { group.name } },
                    type = ActivityLog.TYPE_BUKTI_DIKIRIM,
                    title = "Bukti menunggu review",
                    message = "$actorName mengirim bukti untuk \"${task.title}\" (${task.points}p).",
                    actorId = myUid,
                    actorName = actorName,
                    recipientIds = recipients,
                    taskId = task.id,
                    taskTitle = task.title,
                    requiresAction = true,
                    actionStatus = ActivityLog.ACTION_PENDING,
                    readBy = listOf(myUid),
                    createdAt = now
                )
            ).await()
        }
    }

    suspend fun approveProof(taskId: String, reviewerName: String) {
        val myUid = uid()
        val now = System.currentTimeMillis()
        val taskRef = tasks.document(taskId)
        val taskSnap = taskRef.get().await()
        val task = taskSnap.toObject(Task::class.java)?.copy(id = taskSnap.id)
            ?: error("Tugas tidak ditemukan")
        if (task.status != Task.STATUS_BUTUH_REVIEW) error("Tugas ini tidak sedang menunggu review")
        if (task.assigneeId == myUid) error("Kamu tidak bisa menyetujui tugas sendiri")
        val groupRef = groups.document(task.groupId)
        val groupSnap = groupRef.get().await()
        val group = groupSnap.toObject(Group::class.java)?.copy(id = groupSnap.id)
            ?: error("Kelompok tidak ditemukan")

        db.runBatch { batch ->
            batch.update(
                taskRef,
                mapOf(
                    "status" to Task.STATUS_SELESAI,
                    "reviewerId" to myUid,
                    "reviewerName" to reviewerName,
                    "reviewedAt" to now,
                    "completedAt" to now,
                    "updatedAt" to now,
                    "revisionNote" to ""
                )
            )
            val groupUpdates = mutableMapOf<String, Any>(
                FirestoreCollections.GroupFields.EARNED_POINTS to FieldValue.increment(task.points.toLong()),
                FirestoreCollections.GroupFields.UPDATED_AT to now,
                "${FirestoreCollections.GroupFields.MEMBER_DETAILS}.${task.assigneeId}.earnedPoints" to FieldValue.increment(task.points.toLong()),
                "${FirestoreCollections.GroupFields.MEMBER_DETAILS}.${task.assigneeId}.uid" to task.assigneeId,
                "${FirestoreCollections.GroupFields.MEMBER_DETAILS}.${task.assigneeId}.name" to task.assigneeName
            )
            batch.update(groupRef, groupUpdates)
        }.await()

        val logRef = activities.document()
        runCatching {
            logRef.set(
                ActivityLog(
                    id = logRef.id,
                    groupId = task.groupId,
                    groupName = task.groupName.ifBlank { group.courseName.ifBlank { group.name } },
                    type = ActivityLog.TYPE_BUKTI_DIACC,
                    title = "Bukti disetujui",
                    message = "$reviewerName menyetujui bukti ${task.assigneeName} untuk \"${task.title}\" (+${task.points}p).",
                    actorId = myUid,
                    actorName = reviewerName,
                    recipientIds = group.memberIds,
                    taskId = task.id,
                    taskTitle = task.title,
                    actionStatus = ActivityLog.ACTION_APPROVED,
                    readBy = listOf(myUid),
                    createdAt = now
                )
            ).await()
        }

        // auto-complete group when all tasks done
        runCatching { maybeAutoCompleteGroup(task.groupId, myUid, reviewerName) }
    }

    suspend fun requestRevision(taskId: String, reviewerName: String, reason: String) {
        val myUid = uid()
        val now = System.currentTimeMillis()
        val taskRef = tasks.document(taskId)
        val task = taskRef.get().await().toObject(Task::class.java)?.copy(id = taskId)
            ?: error("Tugas tidak ditemukan")
        if (task.status != Task.STATUS_BUTUH_REVIEW) error("Tugas ini tidak sedang menunggu review")
        if (task.assigneeId == myUid) error("Kamu tidak bisa merevisi tugas sendiri")
        val group = groups.document(task.groupId).get().await().toObject(Group::class.java)

        taskRef.update(
            mapOf(
                "status" to Task.STATUS_PERLU_REVISI,
                "reviewerId" to myUid,
                "reviewerName" to reviewerName,
                "revisionNote" to reason.trim(),
                "reviewedAt" to now,
                "updatedAt" to now
            )
        ).await()

        val logRef = activities.document()
        runCatching {
            logRef.set(
                ActivityLog(
                    id = logRef.id,
                    groupId = task.groupId,
                    groupName = task.groupName,
                    type = ActivityLog.TYPE_BUKTI_REVISI,
                    title = "Bukti perlu revisi",
                    message = "$reviewerName meminta ${task.assigneeName} merevisi \"${task.title}\".",
                    actorId = myUid,
                    actorName = reviewerName,
                    recipientIds = group?.memberIds ?: listOf(task.assigneeId),
                    taskId = task.id,
                    taskTitle = task.title,
                    actionStatus = ActivityLog.ACTION_REJECTED,
                    readBy = listOf(myUid),
                    createdAt = now
                )
            ).await()
        }
    }

    suspend fun takeoverTask(taskId: String, takerName: String) {
        val myUid = uid()
        val now = System.currentTimeMillis()
        val taskRef = tasks.document(taskId)
        db.runTransaction { tx ->
            val taskSnap = tx.get(taskRef)
            val task = taskSnap.toObject(Task::class.java)?.copy(id = taskSnap.id)
                ?: error("Tugas tidak ditemukan")
            if (!task.canBeTakenOverBy(myUid, now)) error("Tugas ini belum bisa diambil alih")
            val groupRef = groups.document(task.groupId)
            val groupSnap = tx.get(groupRef)
            val group = groupSnap.toObject(Group::class.java)?.copy(id = groupSnap.id)
                ?: error("Kelompok tidak ditemukan")
            val myMember = group.memberDetails[myUid]
            val hasClaimedLight = (myMember?.claimedLightTaskCount ?: 0) > 0
            if (task.isLightTask() && hasClaimedLight) {
                error("Kamu sudah mengambil tugas Ringan. Ambil tugas Sedang/Berat.")
            }
            tx.update(
                taskRef,
                mapOf(
                    "assigneeId" to myUid,
                    "assigneeName" to takerName,
                    "status" to Task.STATUS_DIKERJAKAN,
                    "isTakeover" to true,
                    "originalAssigneeId" to task.assigneeId,
                    "updatedAt" to now,
                    "revisionNote" to ""
                )
            )
            val updates = mutableMapOf<String, Any>(FirestoreCollections.GroupFields.UPDATED_AT to now)
            if (task.isLightTask()) {
                updates["${FirestoreCollections.GroupFields.MEMBER_DETAILS}.$myUid.claimedLightTaskCount"] = FieldValue.increment(1)
                updates["${FirestoreCollections.GroupFields.MEMBER_DETAILS}.$myUid.uid"] = myUid
                updates["${FirestoreCollections.GroupFields.MEMBER_DETAILS}.$myUid.name"] = takerName
            }
            tx.update(groupRef, updates)
        }.await()

        val task = getTask(taskId) ?: return
        val group = groups.document(task.groupId).get().await().toObject(Group::class.java)
        val logRef = activities.document()
        runCatching {
            logRef.set(
                ActivityLog(
                    id = logRef.id,
                    groupId = task.groupId,
                    groupName = task.groupName,
                    type = ActivityLog.TYPE_TUGAS_TAKEOVER,
                    title = "Tugas diambil alih",
                    message = "$takerName mengambil alih \"${task.title}\".",
                    actorId = myUid,
                    actorName = takerName,
                    recipientIds = group?.memberIds ?: emptyList(),
                    taskId = task.id,
                    taskTitle = task.title,
                    actionStatus = ActivityLog.ACTION_NONE,
                    readBy = listOf(myUid),
                    createdAt = now
                )
            ).await()
        }
    }

    private suspend fun maybeAutoCompleteGroup(groupId: String, actorId: String, actorName: String) {
        val groupSnap = groups.document(groupId).get().await()
        val group = groupSnap.toObject(Group::class.java)?.copy(id = groupSnap.id) ?: return
        if (group.isCompleted()) return
        val taskSnap = tasks.whereEqualTo(FirestoreCollections.TaskFields.GROUP_ID, groupId).get().await()
        val allTasks = taskSnap.documents.mapNotNull { it.toObject(Task::class.java) }
        if (allTasks.isEmpty()) return
        val allDone = allTasks.all { it.status == Task.STATUS_SELESAI }
        if (!allDone) return
        val now = System.currentTimeMillis()
        groups.document(groupId).update(
            mapOf(
                FirestoreCollections.GroupFields.STATUS to Group.STATUS_SELESAI,
                FirestoreCollections.GroupFields.EARNED_POINTS to allTasks.sumOf { it.points },
                FirestoreCollections.GroupFields.UPDATED_AT to now
            )
        ).await()
        val logRef = activities.document()
        runCatching {
            logRef.set(
                ActivityLog(
                    id = logRef.id,
                    groupId = groupId,
                    groupName = group.courseName.ifBlank { group.name },
                    type = ActivityLog.TYPE_KELOMPOK_SELESAI,
                    title = "Proyek selesai",
                    message = "Semua tugas di ${group.name} telah selesai.",
                    actorId = actorId,
                    actorName = actorName,
                    recipientIds = group.memberIds,
                    actionStatus = ActivityLog.ACTION_NONE,
                    readBy = listOf(actorId),
                    createdAt = now
                )
            ).await()
        }
    }

    private fun statusOrder(status: String): Int = when (status) {
        Task.STATUS_BUTUH_REVIEW -> 0
        Task.STATUS_PERLU_REVISI -> 1
        Task.STATUS_DIKERJAKAN -> 2
        Task.STATUS_TERSEDIA -> 3
        Task.STATUS_SELESAI -> 4
        else -> 9
    }
}

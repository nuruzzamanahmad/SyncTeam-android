package com.edutech.syncteam.data.repository

import com.edutech.syncteam.data.model.ActivityLog
import com.edutech.syncteam.data.model.Group
import com.edutech.syncteam.data.model.MemberSummary
import com.edutech.syncteam.data.remote.FirestoreCollections
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class GroupRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    private val groups = db.collection(FirestoreCollections.GROUPS)
    private val activities = db.collection(FirestoreCollections.ACTIVITIES)

    private fun uid(): String = auth.currentUser?.uid ?: error("Belum login")

    fun observeMyGroups(): Flow<List<Group>> = callbackFlow {
        val myUid = uid()
        val reg = groups.whereArrayContains(FirestoreCollections.GroupFields.MEMBER_IDS, myUid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    close()
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { doc ->
                    doc.toObject(Group::class.java)?.copy(id = doc.id)
                }?.sortedByDescending { it.updatedAt } ?: emptyList()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    /** Daftar kelompok milik pengguna (hanya satu kali pemanggilan untuk cek kuota). */
    suspend fun getMyGroups(): List<Group> {
        val myUid = uid()
        val snap = groups.whereArrayContains(FirestoreCollections.GroupFields.MEMBER_IDS, myUid)
            .get()
            .await()
        return snap.documents.mapNotNull { doc ->
            doc.toObject(Group::class.java)?.copy(id = doc.id)
        }.sortedByDescending { it.updatedAt }
    }

    fun observeGroup(groupId: String): Flow<Group?> = callbackFlow {
        val reg = groups.document(groupId).addSnapshotListener { snap, err ->
            if (err != null) {
                close(err)
                return@addSnapshotListener
            }
            trySend(snap?.toObject(Group::class.java)?.copy(id = snap.id))
        }
        awaitClose { reg.remove() }
    }

    suspend fun createGroup(
        name: String,
        courseName: String,
        className: String,
        description: String,
        deadlineTimestamp: Long,
        leaderName: String,
        leaderNimNis: String,
        maxMembers: Int = 5
    ): Group {
        val leaderId = uid()
        val now = System.currentTimeMillis()
        val inviteCode = generateUniqueInviteCode()
        val ref = groups.document()
        val member = MemberSummary(
            uid = leaderId,
            name = leaderName,
            nimNis = leaderNimNis,
            earnedPoints = 0,
            claimedLightTaskCount = 0,
            joinedAt = now
        )
        val group = Group(
            id = ref.id,
            name = name.trim(),
            courseName = courseName.trim(),
            className = Group.normalizeClassName(className),
            description = description.trim(),
            inviteCode = inviteCode,
            leaderId = leaderId,
            leaderName = leaderName.trim(),
            memberIds = listOf(leaderId),
            memberDetails = mapOf(leaderId to member),
            totalPoints = 0,
            earnedPoints = 0,
            deadlineTimestamp = deadlineTimestamp,
            status = Group.STATUS_AKTIF,
            aiUsageCount = 0,
            maxMembers = maxMembers,
            createdAt = now,
            updatedAt = now
        )
        ref.set(group).await()
        return group
    }

    suspend fun joinGroupByInviteCode(
        rawCode: String,
        memberName: String,
        memberNimNis: String
    ): Group {
        val code = Group.normalizeInviteCodeInput(rawCode)
        require(code.isNotBlank()) { "Kode undangan tidak valid" }
        val myUid = uid()
        val snap = groups.whereEqualTo(FirestoreCollections.GroupFields.INVITE_CODE, code)
            .limit(1)
            .get()
            .await()
        val doc = snap.documents.firstOrNull() ?: error("Kode undangan tidak ditemukan")
        val group = doc.toObject(Group::class.java)?.copy(id = doc.id) ?: error("Data kelompok rusak")
        if (group.memberIds.contains(myUid)) return group
        if (group.memberIds.size >= group.maxMembers) {
            error("Kapasitas anggota kelompok tersebut sudah penuh")
        }
        val now = System.currentTimeMillis()
        val member = MemberSummary(
            uid = myUid,
            name = memberName,
            nimNis = memberNimNis,
            earnedPoints = 0,
            claimedLightTaskCount = 0,
            joinedAt = now
        )
        // rules allow non-member update only when adding self and leader unchanged
        groups.document(group.id).update(
            mapOf(
                FirestoreCollections.GroupFields.MEMBER_IDS to FieldValue.arrayUnion(myUid),
                "${FirestoreCollections.GroupFields.MEMBER_DETAILS}.$myUid" to member,
                FirestoreCollections.GroupFields.UPDATED_AT to now
            )
        ).await()

        // best-effort activity log for existing members
        val activityRef = activities.document()
        val log = ActivityLog(
            id = activityRef.id,
            groupId = group.id,
            groupName = group.courseName.ifBlank { group.name },
            type = ActivityLog.TYPE_ANGGOTA_BERGABUNG,
            title = "$memberName bergabung ke kelompok",
            message = "${memberName.trim()} bergabung menggunakan kode $code.",
            actorId = myUid,
            actorName = memberName.trim(),
            recipientIds = group.memberIds,
            requiresAction = false,
            actionStatus = ActivityLog.ACTION_NONE,
            readBy = listOf(myUid),
            createdAt = now
        )
        runCatching { activityRef.set(log).await() }
        return group.copy(memberIds = group.memberIds + myUid)
    }

    suspend fun getGroup(groupId: String): Group? {
        val snap = groups.document(groupId).get().await()
        return snap.toObject(Group::class.java)?.copy(id = snap.id)
    }

    suspend fun updateDeadline(groupId: String, deadlineTimestamp: Long) {
        groups.document(groupId).update(
            mapOf(
                FirestoreCollections.GroupFields.DEADLINE_TIMESTAMP to deadlineTimestamp,
                FirestoreCollections.GroupFields.UPDATED_AT to System.currentTimeMillis()
            )
        ).await()
    }

    /** Menaikkan penghitung pemakaian AI per proyek/kelompok. */
    suspend fun updateAiUsageCount(groupId: String, increment: Int = 1) {
        groups.document(groupId).update(
            mapOf(
                FirestoreCollections.GroupFields.AI_USAGE_COUNT to FieldValue.increment(increment.toLong()),
                FirestoreCollections.GroupFields.UPDATED_AT to System.currentTimeMillis()
            )
        ).await()
    }

    suspend fun markGroupCompleted(groupId: String) {
        val myUid = uid()
        val snap = groups.document(groupId).get().await()
        val group = snap.toObject(Group::class.java)?.copy(id = snap.id) ?: return
        val now = System.currentTimeMillis()
        groups.document(groupId).update(
            mapOf(
                FirestoreCollections.GroupFields.STATUS to Group.STATUS_SELESAI,
                FirestoreCollections.GroupFields.UPDATED_AT to now
            )
        ).await()

        val activityRef = activities.document()
        val log = ActivityLog(
            id = activityRef.id,
            groupId = groupId,
            groupName = group.courseName.ifBlank { group.name },
            type = ActivityLog.TYPE_KELOMPOK_SELESAI,
            title = "Proyek ditandai selesai",
            message = "Kelompok ${group.name} telah ditandai selesai.",
            actorId = myUid,
            actorName = group.memberDetails[myUid]?.name.orEmpty(),
            recipientIds = group.memberIds,
            requiresAction = false,
            actionStatus = ActivityLog.ACTION_NONE,
            readBy = listOf(myUid),
            createdAt = now
        )
        runCatching { activityRef.set(log).await() }
    }

    suspend fun leaveGroup(groupId: String) {
        val myUid = uid()
        val snap = groups.document(groupId).get().await()
        val group = snap.toObject(Group::class.java)?.copy(id = snap.id) ?: return
        if (group.isLeader(myUid)) error("Ketua kelompok tidak bisa keluar. Tandai selesai atau pindahkan kepemimpinan terlebih dahulu.")
        val now = System.currentTimeMillis()
        groups.document(groupId).update(
            mapOf(
                FirestoreCollections.GroupFields.MEMBER_IDS to FieldValue.arrayRemove(myUid),
                "${FirestoreCollections.GroupFields.MEMBER_DETAILS}.$myUid" to FieldValue.delete(),
                FirestoreCollections.GroupFields.UPDATED_AT to now
            )
        ).await()
    }

    private suspend fun generateUniqueInviteCode(): String {
        repeat(8) {
            val code = Group.generateInviteCode()
            val exists = groups.whereEqualTo(FirestoreCollections.GroupFields.INVITE_CODE, code)
                .limit(1)
                .get()
                .await()
                .documents
                .isNotEmpty()
            if (!exists) return code
        }
        return Group.generateInviteCode() + (100..999).random().toString().takeLast(1)
    }
}

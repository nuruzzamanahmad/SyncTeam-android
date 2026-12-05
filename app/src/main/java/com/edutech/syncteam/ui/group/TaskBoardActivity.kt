package com.edutech.syncteam.ui.group

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.edutech.syncteam.R
import com.edutech.syncteam.data.model.Group
import com.edutech.syncteam.data.model.MemberSummary
import com.edutech.syncteam.data.model.Task
import com.edutech.syncteam.data.repository.GroupRepository
import com.edutech.syncteam.data.repository.TaskRepository
import com.edutech.syncteam.data.repository.UserRepository
import com.edutech.syncteam.databinding.ActivityTaskBoardBinding
import com.edutech.syncteam.ui.dialog.BottomSheetPengaturanKelompok
import com.edutech.syncteam.ui.dialog.BottomSheetTukarTugas
import com.edutech.syncteam.ui.group.adapter.MemberPointPillAdapter
import com.edutech.syncteam.ui.group.adapter.TaskBoardAdapter
import com.edutech.syncteam.utils.FirebaseErrorMapper
import com.edutech.syncteam.utils.SessionManager
import com.edutech.syncteam.utils.SubscriptionManager
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class TaskBoardActivity : AppCompatActivity() {

    private lateinit var binding: ActivityTaskBoardBinding
    private lateinit var sessionManager: SessionManager
    private lateinit var memberPillAdapter: MemberPointPillAdapter
    private lateinit var taskBoardAdapter: TaskBoardAdapter

    private val groupRepository = GroupRepository()
    private val taskRepository = TaskRepository()
    private val userRepository = UserRepository()
    private val subscriptionManager = SubscriptionManager()

    private var currentGroup: Group = Group()
    private val allTasks = mutableListOf<Task>()
    private var selectedFilter = BoardFilter.ALL
    private var groupId: String = ""

    private enum class BoardFilter { ALL, AVAILABLE, MINE, NEEDS_RESPONSE }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityTaskBoardBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sessionManager = SessionManager(this)
        readIntentExtras()
        setupRecyclerViews()
        setupFilterChips()
        setupInteractions()
        observeData()
    }

    private fun readIntentExtras() {
        groupId = intent.getStringExtra(EXTRA_GROUP_ID).orEmpty()
        val groupName = intent.getStringExtra(EXTRA_GROUP_NAME).orEmpty()
        val courseName = intent.getStringExtra(EXTRA_COURSE_NAME).orEmpty()
        val className = intent.getStringExtra(EXTRA_CLASS_NAME).orEmpty()
        val inviteCode = intent.getStringExtra(EXTRA_INVITE_CODE).orEmpty()
        val leaderId = intent.getStringExtra(EXTRA_LEADER_ID).orEmpty()

        currentGroup = Group(
            id = groupId,
            name = groupName,
            courseName = courseName,
            className = className,
            inviteCode = inviteCode,
            leaderId = leaderId
        )
        bindGroupHeader()
    }

    private fun bindGroupHeader() {
        binding.tvBoardTitle.text = currentGroup.courseName.ifBlank { currentGroup.name.ifBlank { "Detail Kelompok" } }
        val subtitle = listOfNotNull(
            Group.normalizeClassName(currentGroup.className).takeIf { it.isNotBlank() },
            currentGroup.name.takeIf { it.isNotBlank() }
        ).joinToString(" · ")
        binding.tvBoardSubtitle.text = subtitle.ifBlank { "Workspace Kelompok" }
    }

    private fun setupRecyclerViews() {
        memberPillAdapter = MemberPointPillAdapter()
        binding.rvMemberPoints.apply {
            layoutManager = LinearLayoutManager(this@TaskBoardActivity, LinearLayoutManager.HORIZONTAL, false)
            adapter = memberPillAdapter
        }

        taskBoardAdapter = TaskBoardAdapter(
            currentUserId = sessionManager.getUid(),
            onClaimClick = { task -> claimTask(task) },
            onSubmitProofClick = { task -> openSubmitProof(task) },
            onSwapClick = { task -> openSwap(task) },
            onCheckProofClick = { task -> openCheckProof(task) },
            onTakeoverClick = { task -> takeoverTask(task) },
            onSplitWithAiClick = { task -> openSplitWithAi(task) }
        )
        binding.rvTaskBoard.apply {
            layoutManager = LinearLayoutManager(this@TaskBoardActivity)
            adapter = taskBoardAdapter
        }
    }

    private fun setupFilterChips() {
        binding.chipFilterAll.setOnClickListener { selectFilter(BoardFilter.ALL) }
        binding.chipFilterAvailable.setOnClickListener { selectFilter(BoardFilter.AVAILABLE) }
        binding.chipFilterMine.setOnClickListener { selectFilter(BoardFilter.MINE) }
        binding.chipFilterNeedsResponse.setOnClickListener { selectFilter(BoardFilter.NEEDS_RESPONSE) }
    }

    private fun selectFilter(filter: BoardFilter) {
        selectedFilter = filter
        val map = mapOf(
            BoardFilter.ALL to binding.chipFilterAll,
            BoardFilter.AVAILABLE to binding.chipFilterAvailable,
            BoardFilter.MINE to binding.chipFilterMine,
            BoardFilter.NEEDS_RESPONSE to binding.chipFilterNeedsResponse
        )
        map.forEach { (key, chip) -> applyChipStyle(chip, key == selectedFilter) }
        renderTaskList()
    }

    private fun applyChipStyle(chip: TextView, isSelected: Boolean) {
        if (isSelected) {
            chip.setBackgroundResource(R.drawable.bg_chip_dark_selected)
            chip.setTextColor(ContextCompat.getColor(this, R.color.white))
        } else {
            chip.setBackgroundResource(R.drawable.bg_chip_unselected)
            chip.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
        }
    }

    private fun setupInteractions() {
        binding.btnBackTaskBoard.setOnClickListener { finish() }

        binding.btnInviteMember.setOnClickListener {
            val code = currentGroup.inviteCode.ifBlank { "GRP-XXX" }
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Invite Code", code))
            Toast.makeText(this, "Kode undangan $code disalin", Toast.LENGTH_SHORT).show()
        }

        binding.btnGroupSettings.setOnClickListener {
            BottomSheetPengaturanKelompok.newInstance(
                groupId = currentGroup.id,
                groupTitle = binding.tvBoardTitle.text.toString(),
                groupSubtitle = binding.tvBoardSubtitle.text.toString(),
                inviteCode = currentGroup.inviteCode,
                deadlineTimestamp = currentGroup.deadlineTimestamp,
                isLeader = currentGroup.isLeader(sessionManager.getUid())
            ).show(supportFragmentManager, BottomSheetPengaturanKelompok.TAG)
        }

        binding.fabAddTask.setOnClickListener {
            startActivity(Intent(this, TambahTugasActivity::class.java).apply {
                putExtra(TambahTugasActivity.EXTRA_GROUP_ID, currentGroup.id)
                putExtra(TambahTugasActivity.EXTRA_GROUP_NAME, binding.tvBoardTitle.text.toString())
            })
        }
    }

    private fun observeData() {
        if (groupId.isBlank()) {
            Toast.makeText(this, "ID kelompok tidak ditemukan", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    groupRepository.observeGroup(groupId).collectLatest { group ->
                        if (group != null) {
                            currentGroup = group
                            bindGroupHeader()
                            renderBoardState()
                        }
                    }
                }
                launch {
                    taskRepository.observeTasksByGroup(groupId).collectLatest { tasks ->
                        allTasks.clear()
                        allTasks.addAll(tasks)
                        renderBoardState()
                    }
                }
            }
        }
    }

    private fun claimTask(task: Task) {
        val userName = sessionManager.getCachedUser().name.ifBlank { "Anggota Tim" }
        lifecycleScope.launch {
            runCatching { taskRepository.claimTask(task.id, userName) }
                .onSuccess { Toast.makeText(this@TaskBoardActivity, "Tugas \"${task.title}\" diklaim", Toast.LENGTH_SHORT).show() }
                .onFailure { Toast.makeText(this@TaskBoardActivity, FirebaseErrorMapper.message(it, "Gagal klaim tugas"), Toast.LENGTH_LONG).show() }
        }
    }

    private fun openSubmitProof(task: Task) {
        startActivity(Intent(this, KirimBuktiActivity::class.java).apply {
            putExtra(KirimBuktiActivity.EXTRA_TASK_ID, task.id)
            putExtra(KirimBuktiActivity.EXTRA_TASK_TITLE, task.title)
            putExtra(KirimBuktiActivity.EXTRA_TASK_POINTS, task.points)
            putExtra(KirimBuktiActivity.EXTRA_TASK_DEADLINE, task.subDeadlineTimestamp)
            putExtra(KirimBuktiActivity.EXTRA_TASK_CRITERIA, task.completionCriteria)
            putExtra(KirimBuktiActivity.EXTRA_GROUP_NAME, binding.tvBoardTitle.text.toString())
        })
    }

    private fun openSplitWithAi(task: Task) {
        startActivity(Intent(this, TambahTugasActivity::class.java).apply {
            putExtra(TambahTugasActivity.EXTRA_GROUP_ID, currentGroup.id)
            putExtra(TambahTugasActivity.EXTRA_GROUP_NAME, binding.tvBoardTitle.text.toString())
            putExtra(TambahTugasActivity.EXTRA_SOURCE_TASK_ID, task.id)
            putExtra(TambahTugasActivity.EXTRA_PREFILL_TITLE, task.title)
            putExtra(TambahTugasActivity.EXTRA_PREFILL_DESC, task.description)
        })
    }

    private fun openSwap(task: Task) {
        val uid = sessionManager.getUid()
        val equalPointTasks = allTasks.filter {
            it.id != task.id && !it.isAssignedTo(uid) &&
                it.points == task.points &&
                (it.status == Task.STATUS_DIKERJAKAN || it.status == Task.STATUS_PERLU_REVISI)
        }
        BottomSheetTukarTugas.newInstance(
            groupId = currentGroup.id,
            groupName = currentGroup.courseName.ifBlank { currentGroup.name },
            myTaskId = task.id,
            myTaskTitle = task.title,
            taskPoints = task.points,
            candidates = equalPointTasks
        ).show(supportFragmentManager, BottomSheetTukarTugas.TAG)
    }

    private fun openCheckProof(task: Task) {
        startActivity(Intent(this, CekBuktiActivity::class.java).apply {
            putExtra(CekBuktiActivity.EXTRA_TASK_ID, task.id)
            putExtra(CekBuktiActivity.EXTRA_TASK_TITLE, task.title)
            putExtra(CekBuktiActivity.EXTRA_TASK_POINTS, task.points)
            putExtra(CekBuktiActivity.EXTRA_TASK_CRITERIA, task.completionCriteria)
            putExtra(CekBuktiActivity.EXTRA_SENDER_NAME, task.assigneeName)
            putExtra(CekBuktiActivity.EXTRA_PROOF_URL, task.proofUrl)
            putExtra(CekBuktiActivity.EXTRA_PROOF_NOTE, task.proofNote)
            putExtra(CekBuktiActivity.EXTRA_AI_SUMMARY, task.aiPreCheckSummary)
            putExtra(CekBuktiActivity.EXTRA_PROOF_IMAGE_BASE64, task.proofImageBase64)
            putExtra(CekBuktiActivity.EXTRA_PROOF_ATTACHMENT_NAME, task.proofAttachmentName)
            putExtra(CekBuktiActivity.EXTRA_PROOF_SUBMITTED_AT, task.submittedAt)
            putExtra(CekBuktiActivity.EXTRA_GROUP_NAME, binding.tvBoardTitle.text.toString())
        })
    }

    private fun takeoverTask(task: Task) {
        val takerName = sessionManager.getCachedUser().name.ifBlank { "Anggota Tim" }
        lifecycleScope.launch {
            runCatching { taskRepository.takeoverTask(task.id, takerName) }
                .onSuccess { Toast.makeText(this@TaskBoardActivity, "Berhasil ambil alih \"${task.title}\"", Toast.LENGTH_SHORT).show() }
                .onFailure { Toast.makeText(this@TaskBoardActivity, FirebaseErrorMapper.message(it, "Gagal mengambil alih"), Toast.LENGTH_LONG).show() }
        }
    }

    private suspend fun renderBoardState() {
        val currentUid = sessionManager.getUid()
        val myPoints = currentGroup.getMemberPoints(currentUid)
        val minTarget = currentGroup.getMinPointsPerMember()
        val progress = currentGroup.getProgressPercentage()

        binding.tvPersonalPoints.text = "Porsimu: $myPoints/${minTarget}p"
        binding.tvTeamProgress.text = "Progres Tim $progress%"

        if (minTarget > 0 && myPoints < minTarget) {
            binding.tvPersonalPointsStatus.text = "Kurang"
            binding.tvPersonalPointsStatus.setBackgroundResource(R.drawable.bg_badge_warning)
            binding.tvPersonalPointsStatus.setTextColor(ContextCompat.getColor(this, R.color.status_warning))
        } else {
            binding.tvPersonalPointsStatus.text = "Aman"
            binding.tvPersonalPointsStatus.setBackgroundResource(R.drawable.bg_badge_success)
            binding.tvPersonalPointsStatus.setTextColor(ContextCompat.getColor(this, R.color.status_success))
        }

        val members: List<MemberSummary> = currentGroup.memberDetails.values.toList()
        if (members.isEmpty()) {
            binding.rvMemberPoints.visibility = View.GONE
            binding.tvEmptyMemberPoints.visibility = View.VISIBLE
        } else {
            binding.rvMemberPoints.visibility = View.VISIBLE
            binding.tvEmptyMemberPoints.visibility = View.GONE
            val proMemberIds = currentGroup.memberDetails.values.mapNotNull { member ->
                runCatching { userRepository.getUser(member.uid) }.getOrNull()?.let { memberUser ->
                    if (subscriptionManager.hasProAccess(memberUser)) member.uid else null
                }
            }.filterNotNull().toSet()
            memberPillAdapter.submitList(members, minTarget, proMemberIds)
        }

        renderTaskList()
    }

    private fun renderTaskList() {
        val currentUid = sessionManager.getUid()
        val nowMillis = System.currentTimeMillis()
        val hasClaimedLightTask = allTasks.any { it.isAssignedTo(currentUid) && it.isLightTask() }

        val availableList = allTasks.filter { it.status == Task.STATUS_TERSEDIA }
        val mineList = allTasks.filter { it.isAssignedTo(currentUid) && it.status != Task.STATUS_SELESAI }
        val needsResponseList = allTasks.filter { it.canBeReviewedBy(currentUid) || it.canBeTakenOverBy(currentUid, nowMillis) }

        binding.chipFilterAll.text = "Semua (${allTasks.size})"
        binding.chipFilterAvailable.text = "Tersedia (${availableList.size})"
        binding.chipFilterMine.text = "Tugasmu (${mineList.size})"
        binding.chipFilterNeedsResponse.text = "Perlu Respon (${needsResponseList.size})"

        val filtered = when (selectedFilter) {
            BoardFilter.ALL -> allTasks
            BoardFilter.AVAILABLE -> availableList
            BoardFilter.MINE -> mineList
            BoardFilter.NEEDS_RESPONSE -> needsResponseList
        }

        taskBoardAdapter.submitList(filtered, hasClaimedLightTask, currentGroup.isLeader(currentUid))
        binding.rvTaskBoard.visibility = if (filtered.isEmpty()) View.GONE else View.VISIBLE
        binding.layoutEmptyTaskBoard.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }

    companion object {
        const val EXTRA_GROUP_ID = "extra_group_id"
        const val EXTRA_GROUP_NAME = "extra_group_name"
        const val EXTRA_COURSE_NAME = "extra_course_name"
        const val EXTRA_CLASS_NAME = "extra_class_name"
        const val EXTRA_INVITE_CODE = "extra_invite_code"
        const val EXTRA_LEADER_ID = "extra_leader_id"
    }
}

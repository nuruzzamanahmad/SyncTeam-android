package com.edutech.syncteam.ui.main

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.edutech.syncteam.R
import com.edutech.syncteam.data.model.ActivityLog
import com.edutech.syncteam.data.model.Group
import com.edutech.syncteam.data.model.SwapRequest
import com.edutech.syncteam.data.model.Task
import com.edutech.syncteam.data.repository.ActivityRepository
import com.edutech.syncteam.data.repository.GroupRepository
import com.edutech.syncteam.data.repository.SwapRequestRepository
import com.edutech.syncteam.data.repository.TaskRepository
import com.edutech.syncteam.data.repository.UserRepository
import com.edutech.syncteam.databinding.FragmentBerandaBinding
import com.edutech.syncteam.ui.dialog.BottomSheetAksiCepat
import com.edutech.syncteam.ui.group.CekBuktiActivity
import com.edutech.syncteam.ui.group.KirimBuktiActivity
import com.edutech.syncteam.ui.group.TaskBoardActivity
import com.edutech.syncteam.ui.main.adapter.CalendarDayAdapter
import com.edutech.syncteam.ui.main.adapter.CalendarDayItem
import com.edutech.syncteam.ui.main.adapter.QueueTaskAdapter
import com.edutech.syncteam.utils.FirebaseErrorMapper
import com.edutech.syncteam.utils.NotificationPrefs
import com.edutech.syncteam.utils.SessionManager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class BerandaFragment : Fragment() {

    private var _binding: FragmentBerandaBinding? = null
    private val binding get() = _binding!!

    private lateinit var sessionManager: SessionManager
    private lateinit var calendarAdapter: CalendarDayAdapter
    private lateinit var queueAdapter: QueueTaskAdapter

    private val groupRepository = GroupRepository()
    private val taskRepository = TaskRepository()
    private val userRepository = UserRepository()
    private val activityRepository = ActivityRepository()
    private val swapRequestRepository = SwapRequestRepository()
    private lateinit var notificationPrefs: NotificationPrefs

    private val allQueueTasks = mutableListOf<Task>()
    private var currentGroups: List<Group> = emptyList()
    private var latestActivities: List<ActivityLog> = emptyList()
    private var hasPendingSwapForMe = false
    private var selectedFilter: QueueFilter = QueueFilter.ALL

    private enum class QueueFilter { ALL, MINE, REVIEW, TAKEOVER }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentBerandaBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        sessionManager = SessionManager(requireContext())
        notificationPrefs = NotificationPrefs(requireContext())

        setupHeader()
        setupCalendarStrip()
        setupQueueRecyclerView()
        setupFilterChips()
        setupInteractions()
        observeFirestore()
    }

    private fun setupHeader() {
        val cachedUser = sessionManager.getCachedUser()
        val displayName = cachedUser.name.ifBlank { "Pengguna" }
        binding.tvGreeting.text = "Halo, $displayName"
    }

    private fun setupCalendarStrip() {
        calendarAdapter = CalendarDayAdapter { clickedDay ->
            calendarAdapter.submitList(buildCurrentWeekDays(clickedDay.timestampMillis))
        }
        binding.rvCalendarDays.apply {
            layoutManager = GridLayoutManager(requireContext(), 7)
            adapter = calendarAdapter
        }
        calendarAdapter.submitList(buildCurrentWeekDays(System.currentTimeMillis()))
    }

    private fun buildCurrentWeekDays(selectedTimestamp: Long): List<CalendarDayItem> {
        val selectedCal = Calendar.getInstance().apply { timeInMillis = selectedTimestamp }
        val weekCal = Calendar.getInstance().apply {
            firstDayOfWeek = Calendar.MONDAY
            set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
        }
        val dayLabels = listOf("Sen", "Sel", "Rab", "Kam", "Jum", "Sab", "Min")
        return dayLabels.mapIndexed { index, label ->
            val isSameDay = weekCal.get(Calendar.YEAR) == selectedCal.get(Calendar.YEAR) &&
                weekCal.get(Calendar.DAY_OF_YEAR) == selectedCal.get(Calendar.DAY_OF_YEAR)
            val item = CalendarDayItem(
                dayName = label,
                dayNumber = weekCal.get(Calendar.DAY_OF_MONTH).toString(),
                timestampMillis = weekCal.timeInMillis,
                isSelected = isSameDay
            )
            weekCal.add(Calendar.DAY_OF_MONTH, 1)
            item
        }
    }

    private fun setupQueueRecyclerView() {
        queueAdapter = QueueTaskAdapter(
            currentUserId = sessionManager.getUid(),
            onTaskActionClick = { task -> handleTaskAction(task) },
            onTaskCardClick = { task -> openTaskBoard(task) }
        )
        binding.rvQueueTasks.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = queueAdapter
        }
    }

    private fun setupFilterChips() {
        binding.chipQueueAll.setOnClickListener { selectFilter(QueueFilter.ALL) }
        binding.chipQueueMine.setOnClickListener { selectFilter(QueueFilter.MINE) }
        binding.chipQueueReview.setOnClickListener { selectFilter(QueueFilter.REVIEW) }
        binding.chipQueueTakeover.setOnClickListener { selectFilter(QueueFilter.TAKEOVER) }
    }

    private fun selectFilter(filter: QueueFilter) {
        selectedFilter = filter
        updateChipStyles()
        renderQueueList()
    }

    private fun updateChipStyles() {
        val chips = mapOf(
            QueueFilter.ALL to binding.chipQueueAll,
            QueueFilter.MINE to binding.chipQueueMine,
            QueueFilter.REVIEW to binding.chipQueueReview,
            QueueFilter.TAKEOVER to binding.chipQueueTakeover
        )
        chips.forEach { (filter, chipView) ->
            applyChipStyle(chipView, isSelected = filter == selectedFilter)
        }
    }

    private fun applyChipStyle(chip: TextView, isSelected: Boolean) {
        val context = requireContext()
        if (isSelected) {
            chip.setBackgroundResource(R.drawable.bg_chip_dark_selected)
            chip.setTextColor(ContextCompat.getColor(context, R.color.white))
        } else {
            chip.setBackgroundResource(R.drawable.bg_chip_unselected)
            chip.setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
        }
    }

    private fun setupInteractions() {
        binding.btnQuickAction.setOnClickListener {
            BottomSheetAksiCepat.newInstance().show(parentFragmentManager, BottomSheetAksiCepat.TAG)
        }
        binding.btnNotifications.setOnClickListener {
            startActivity(Intent(requireContext(), NotifikasiActivity::class.java))
        }
        binding.cardTargetPoin.setOnClickListener {
            (activity as? MainActivity)?.navigateToTab(R.id.nav_workspace)
        }
        binding.cardButuhRespon.setOnClickListener {
            (activity as? MainActivity)?.navigateToTab(R.id.nav_aktivitas)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeFirestore() {
        val uid = sessionManager.getUid().ifBlank { userRepository.currentUid().orEmpty() }
        if (uid.isBlank()) return

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    userRepository.observeUser(uid).collect { user ->
                        if (user != null && user.name.isNotBlank()) {
                            sessionManager.saveUserSession(user)
                            binding.tvGreeting.text = "Halo, ${user.name}"
                        }
                    }
                }

                launch {
                    groupRepository.observeMyGroups()
                        .flatMapLatest { groups ->
                            currentGroups = groups
                            if (groups.isEmpty()) {
                                flowOf(groups to emptyList())
                            } else {
                                taskRepository.observeTasksForGroups(groups.map { it.id })
                                    .map { tasks -> groups to tasks }
                            }
                        }
                        .collect { (groups, tasks) -> renderDashboard(groups, tasks) }
                }

                launch {
                    activityRepository.observeMyActivities().collect { logs ->
                        latestActivities = logs
                        updateNotificationDot()
                    }
                }

                launch {
                    swapRequestRepository.observeIncoming().collect { requests ->
                        hasPendingSwapForMe = requests.any {
                            it.status == SwapRequest.STATUS_PENDING && it.targetUserId == uid
                        }
                        updateNotificationDot()
                    }
                }
            }
        }
    }

    /**
     * Titik merah pada lonceng menyala bila ada permintaan tukar yang masih
     * PENDING untuk pengguna ini, atau ada aktivitas baru dari anggota lain
     * yang lebih baru dari waktu terakhir Notifikasi dibuka.
     */
    private fun updateNotificationDot() {
        if (_binding == null) return
        val uid = sessionManager.getUid()
        val lastSeen = notificationPrefs.getLastSeenNotifTimestamp()
        val hasNewActivity = latestActivities.any {
            it.actorId.isNotBlank() && it.actorId != uid && it.createdAt > lastSeen
        }
        binding.viewNotificationDot.visibility =
            if (hasPendingSwapForMe || hasNewActivity) View.VISIBLE else View.GONE
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null && ::sessionManager.isInitialized && ::notificationPrefs.isInitialized) {
            updateNotificationDot()
        }
    }

    private fun renderDashboard(groups: List<Group>, tasks: List<Task>) {
        currentGroups = groups
        allQueueTasks.clear()
        allQueueTasks.addAll(tasks)

        val monthYear = SimpleDateFormat("MMM yyyy", Locale("id", "ID")).format(Calendar.getInstance().time)
        binding.tvBerandaSubtitle.text = "$monthYear • ${groups.count { !it.isCompleted() }} Workspace Aktif"

        val activeGroups = groups.filter { !it.isCompleted() }
        binding.tvTeamPointsSummary.text = if (activeGroups.isEmpty()) {
            "Belum Ada Tim"
        } else {
            val totalTarget = activeGroups.sumOf { it.getMinPointsPerMember() }
            val earned = activeGroups.sumOf { it.getMemberPoints(sessionManager.getUid()) }
            "$earned / $totalTarget poin"
        }
        binding.tvTeamPointsSubtitle.text = if (activeGroups.isEmpty()) {
            "Buat atau gabung kelompok dulu"
        } else {
            "${activeGroups.size} kelompok aktif"
        }

        renderQueueList()
    }

    private fun handleTaskAction(task: Task) {
        val uid = sessionManager.getUid()
        when {
            task.status == Task.STATUS_TERSEDIA -> claimTask(task)
            task.canBeTakenOverBy(uid) -> {
                val cached = sessionManager.getCachedUser()
                viewLifecycleOwner.lifecycleScope.launch {
                    runCatching {
                        taskRepository.takeoverTask(
                            taskId = task.id,
                            takerName = cached.name.ifBlank { "Anggota Tim" }
                        )
                    }.onSuccess {
                        Toast.makeText(requireContext(), "Tugas \"${task.title}\" diambil alih", Toast.LENGTH_SHORT).show()
                    }.onFailure {
                        Toast.makeText(requireContext(), FirebaseErrorMapper.message(it, "Gagal mengambil alih tugas"), Toast.LENGTH_LONG).show()
                    }
                }
            }
            task.canBeReviewedBy(uid) -> openReviewScreen(task)
            task.isAssignedTo(uid) &&
                (task.status == Task.STATUS_DIKERJAKAN || task.status == Task.STATUS_PERLU_REVISI) ->
                openProofScreen(task)
            else -> openTaskBoard(task)
        }
    }

    /** Mengambil tugas TERSEDIA langsung dari Beranda tanpa membuka layar bukti. */
    private fun claimTask(task: Task) {
        val cached = sessionManager.getCachedUser()
        viewLifecycleOwner.lifecycleScope.launch {
            runCatching {
                taskRepository.claimTask(
                    taskId = task.id,
                    userName = cached.name.ifBlank { "Anggota Tim" }
                )
            }.onSuccess {
                Toast.makeText(requireContext(), "Tugas \"${task.title}\" berhasil diambil", Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(requireContext(), FirebaseErrorMapper.message(it, "Gagal mengambil tugas"), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun openProofScreen(task: Task) {
        startActivity(Intent(requireContext(), KirimBuktiActivity::class.java).apply {
            putExtra(KirimBuktiActivity.EXTRA_TASK_ID, task.id)
            putExtra(KirimBuktiActivity.EXTRA_TASK_TITLE, task.title)
            putExtra(KirimBuktiActivity.EXTRA_TASK_POINTS, task.points)
            putExtra(KirimBuktiActivity.EXTRA_TASK_DEADLINE, task.subDeadlineTimestamp)
            putExtra(KirimBuktiActivity.EXTRA_TASK_CRITERIA, task.completionCriteria)
            putExtra(KirimBuktiActivity.EXTRA_GROUP_NAME, task.groupName)
        })
    }

    private fun openReviewScreen(task: Task) {
        startActivity(Intent(requireContext(), CekBuktiActivity::class.java).apply {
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
            putExtra(CekBuktiActivity.EXTRA_GROUP_NAME, task.groupName)
        })
    }

    private fun openTaskBoard(task: Task) {
        val group = currentGroups.firstOrNull { it.id == task.groupId } ?: return
        startActivity(Intent(requireContext(), TaskBoardActivity::class.java).apply {
            putExtra(TaskBoardActivity.EXTRA_GROUP_ID, group.id)
            putExtra(TaskBoardActivity.EXTRA_GROUP_NAME, group.name)
            putExtra(TaskBoardActivity.EXTRA_COURSE_NAME, group.courseName)
            putExtra(TaskBoardActivity.EXTRA_CLASS_NAME, group.className)
            putExtra(TaskBoardActivity.EXTRA_INVITE_CODE, group.inviteCode)
            putExtra(TaskBoardActivity.EXTRA_LEADER_ID, group.leaderId)
        })
    }

    private fun renderQueueList() {
        val currentUid = sessionManager.getUid()
        val nowMillis = System.currentTimeMillis()

        val mineTasks = allQueueTasks.filter {
            it.isAssignedTo(currentUid) &&
                (it.status == Task.STATUS_DIKERJAKAN || it.status == Task.STATUS_PERLU_REVISI)
        }
        val reviewTasks = allQueueTasks.filter { it.canBeReviewedBy(currentUid) }
        val takeoverTasks = allQueueTasks.filter { it.canBeTakenOverBy(currentUid, nowMillis) }

        binding.chipQueueAll.text = "Semua (${allQueueTasks.size})"
        binding.chipQueueMine.text = "Tugasmu (${mineTasks.size})"
        binding.chipQueueReview.text = "Tinjauan (${reviewTasks.size})"
        binding.chipQueueTakeover.text = "Ambil Alih (${takeoverTasks.size})"

        binding.tvReviewCountBadge.text = "${reviewTasks.size} Tinjauan"
        binding.tvTakeoverCountBadge.text = "${takeoverTasks.size} Ambil Alih"

        val filtered = when (selectedFilter) {
            QueueFilter.ALL -> allQueueTasks
            QueueFilter.MINE -> mineTasks
            QueueFilter.REVIEW -> reviewTasks
            QueueFilter.TAKEOVER -> takeoverTasks
        }

        queueAdapter.submitList(filtered)
        binding.rvQueueTasks.visibility = if (filtered.isEmpty()) View.GONE else View.VISIBLE
        binding.layoutEmptyQueue.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

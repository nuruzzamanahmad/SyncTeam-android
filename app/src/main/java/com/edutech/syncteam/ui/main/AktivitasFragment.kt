package com.edutech.syncteam.ui.main

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.edutech.syncteam.R
import com.edutech.syncteam.data.model.ActivityLog
import com.edutech.syncteam.data.repository.ActivityRepository
import com.edutech.syncteam.data.repository.SwapRequestRepository
import com.edutech.syncteam.data.repository.TaskRepository
import com.edutech.syncteam.data.repository.UserRepository
import com.edutech.syncteam.databinding.FragmentAktivitasBinding
import com.edutech.syncteam.ui.group.CekBuktiActivity
import com.edutech.syncteam.ui.group.TaskBoardActivity
import com.edutech.syncteam.ui.main.adapter.ActivityAdapter
import com.edutech.syncteam.utils.FirebaseErrorMapper
import com.edutech.syncteam.utils.SessionManager
import kotlinx.coroutines.launch

class AktivitasFragment : Fragment() {

    private var _binding: FragmentAktivitasBinding? = null
    private val binding get() = _binding!!

    private lateinit var sessionManager: SessionManager
    private lateinit var activityAdapter: ActivityAdapter

    private val activityRepository = ActivityRepository()
    private val swapRepository = SwapRequestRepository()
    private val taskRepository = TaskRepository()
    private val userRepository = UserRepository()

    private val allActivities = mutableListOf<ActivityLog>()
    private val activeTaskIds = mutableSetOf<String>()
    private var showingHistory = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAktivitasBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        sessionManager = SessionManager(requireContext())

        setupRecyclerView()
        setupTabs()
        setupInteractions()
        observeActivities()
    }

    private fun setupRecyclerView() {
        activityAdapter = ActivityAdapter(
            onPrimaryAction = { log -> handlePrimaryAction(log) },
            onSecondaryAction = { log -> handleSecondaryAction(log) }
        )
        binding.rvActivities.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = activityAdapter
        }
    }

    private fun setupTabs() {
        binding.tabPerluTindakan.setOnClickListener {
            showingHistory = false
            updateTabIndicators()
            renderActivities()
        }
        binding.tabRiwayat.setOnClickListener {
            showingHistory = true
            updateTabIndicators()
            renderActivities()
        }
    }

    private fun updateTabIndicators() {
        val context = requireContext()
        if (!showingHistory) {
            binding.tvTabPerluTindakan.setTextColor(ContextCompat.getColor(context, R.color.indigo_primary))
            binding.indicatorPerluTindakan.setBackgroundColor(ContextCompat.getColor(context, R.color.indigo_primary))
            binding.tvTabRiwayat.setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            binding.indicatorRiwayat.setBackgroundColor(ContextCompat.getColor(context, R.color.transparent))
        } else {
            binding.tvTabPerluTindakan.setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            binding.indicatorPerluTindakan.setBackgroundColor(ContextCompat.getColor(context, R.color.transparent))
            binding.tvTabRiwayat.setTextColor(ContextCompat.getColor(context, R.color.indigo_primary))
            binding.indicatorRiwayat.setBackgroundColor(ContextCompat.getColor(context, R.color.indigo_primary))
        }
    }

    private fun setupInteractions() {
        binding.btnActivityNotifications.setOnClickListener {
            startActivity(Intent(requireContext(), NotifikasiActivity::class.java))
        }
    }

    private fun observeActivities() {
        val uid = sessionManager.getUid().ifBlank { userRepository.currentUid().orEmpty() }
        if (uid.isBlank()) return

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                activityRepository.observeMyActivities().collect { logs ->
                    allActivities.clear()
                    allActivities.addAll(logs)
                    val now = System.currentTimeMillis()
                    activeTaskIds.clear()
                    activeTaskIds.addAll(
                        logs.filter { it.isActionableFor(uid) && it.type == ActivityLog.TYPE_BUKTI_DIKIRIM && it.taskId.isNotBlank() }
                            .map { it.taskId }
                    )
                    // Tandai sebagai dibaca saat dibuka di tab riwayat/aktual
                    logs.filter { !it.isReadBy(uid) && !it.isActionableFor(uid) }.take(6).forEach { log ->
                        runCatching { activityRepository.markRead(log.id) }
                    }
                    renderActivities()
                }
            }
        }
    }

    private fun handlePrimaryAction(log: ActivityLog) {
        val uid = sessionManager.getUid()
        if (!log.isActionableFor(uid)) {
            openRelatedScreen(log)
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                when (log.type) {
                    ActivityLog.TYPE_TUKAR_TUGAS -> {
                        swapRepository.respondToSwap(log.swapRequestId, true)
                        activityRepository.resolveAction(log.id)
                        Toast.makeText(requireContext(), "Penawaran tukar diterima", Toast.LENGTH_SHORT).show()
                    }
                    ActivityLog.TYPE_BUKTI_DIKIRIM -> {
                        openReviewScreen(log)
                    }
                    else -> openRelatedScreen(log)
                }
            } catch (e: Exception) {
                Toast.makeText(requireContext(), FirebaseErrorMapper.message(e, "Gagal memproses aksi"), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun handleSecondaryAction(log: ActivityLog) {
        val uid = sessionManager.getUid()
        if (!log.isActionableFor(uid)) {
            Toast.makeText(requireContext(), "Tidak ada aksi untuk item ini", Toast.LENGTH_SHORT).show()
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                when (log.type) {
                    ActivityLog.TYPE_TUKAR_TUGAS -> {
                        swapRepository.respondToSwap(log.swapRequestId, false)
                        activityRepository.resolveAction(log.id)
                        Toast.makeText(requireContext(), "Penawaran tukar ditolak", Toast.LENGTH_SHORT).show()
                    }
                    else -> activityRepository.resolveAction(log.id)
                }
            } catch (e: Exception) {
                Toast.makeText(requireContext(), FirebaseErrorMapper.message(e, "Gagal menolak"), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun openReviewScreen(log: ActivityLog) {
        viewLifecycleOwner.lifecycleScope.launch {
            val task = runCatching { taskRepository.getTask(log.taskId) }.getOrNull()
            if (task == null) {
                Toast.makeText(requireContext(), "Tugas tidak ditemukan", Toast.LENGTH_SHORT).show()
                return@launch
            }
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
    }

    private fun openRelatedScreen(log: ActivityLog) {
        if (log.groupId.isBlank()) return
        startActivity(Intent(requireContext(), TaskBoardActivity::class.java).apply {
            putExtra(TaskBoardActivity.EXTRA_GROUP_ID, log.groupId)
            putExtra(TaskBoardActivity.EXTRA_GROUP_NAME, log.groupName)
        })
    }

    fun updateActivities(activities: List<ActivityLog>) {
        allActivities.clear()
        allActivities.addAll(activities)
        renderActivities()
    }

    private fun renderActivities() {
        val currentUid = sessionManager.getUid()
        val actionRequiredList = allActivities.filter { it.isActionableFor(currentUid) }
        val historyList = allActivities.filter { !it.isActionableFor(currentUid) }

        binding.tvTabPerluTindakan.text = "Perlu Tindakan (${actionRequiredList.size})"

        val displayed = if (showingHistory) historyList else actionRequiredList
        activityAdapter.submitList(displayed)

        binding.rvActivities.visibility = if (displayed.isEmpty()) View.GONE else View.VISIBLE
        binding.layoutEmptyActivity.visibility = if (displayed.isEmpty()) View.VISIBLE else View.GONE

        if (showingHistory) {
            binding.tvEmptyActivityTitle.text = "Belum ada riwayat aktivitas"
            binding.tvEmptyActivitySubtitle.text = "Seluruh catatan aktivitas tim yang telah selesai diproses akan tersimpan di sini."
        } else {
            binding.tvEmptyActivityTitle.text = "Belum ada tindakan tertunda"
            binding.tvEmptyActivitySubtitle.text = "Permintaan ACC bukti tugas dan penawaran tukar jobdesk akan tampil di sini."
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

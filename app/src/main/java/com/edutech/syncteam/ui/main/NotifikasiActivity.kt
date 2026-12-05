package com.edutech.syncteam.ui.main

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.edutech.syncteam.data.model.ActivityLog
import com.edutech.syncteam.data.repository.ActivityRepository
import com.edutech.syncteam.data.repository.SwapRequestRepository
import com.edutech.syncteam.data.repository.TaskRepository
import com.edutech.syncteam.data.repository.UserRepository
import com.edutech.syncteam.databinding.ActivityNotifikasiBinding
import com.edutech.syncteam.ui.group.CekBuktiActivity
import com.edutech.syncteam.ui.group.TaskBoardActivity
import com.edutech.syncteam.ui.main.adapter.ActivityAdapter
import com.edutech.syncteam.utils.FirebaseErrorMapper
import com.edutech.syncteam.utils.NotificationPrefs
import com.edutech.syncteam.utils.SessionManager
import kotlinx.coroutines.launch

class NotifikasiActivity : AppCompatActivity() {

    private lateinit var binding: ActivityNotifikasiBinding
    private lateinit var notificationAdapter: ActivityAdapter
    private lateinit var sessionManager: SessionManager

    private val activityRepository = ActivityRepository()
    private val swapRepository = SwapRequestRepository()
    private val taskRepository = TaskRepository()
    private val userRepository = UserRepository()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityNotifikasiBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sessionManager = SessionManager(this)
        NotificationPrefs(this).markNotificationsSeen()
        binding.btnBackNotifikasi.setOnClickListener { finish() }
        setupRecyclerView()
        observeNotifications()
    }

    private fun setupRecyclerView() {
        notificationAdapter = ActivityAdapter(
            onPrimaryAction = { item -> handlePrimary(item) },
            onSecondaryAction = { item -> handleSecondary(item) }
        )
        binding.rvNotifikasi.apply {
            layoutManager = LinearLayoutManager(this@NotifikasiActivity)
            adapter = notificationAdapter
        }
    }

    private fun observeNotifications() {
        val uid = sessionManager.getUid().ifBlank { userRepository.currentUid().orEmpty() }
        if (uid.isBlank()) {
            submitNotifications(emptyList())
            return
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                activityRepository.observeMyActivities().collect { logs ->
                    val actionable = logs.filter { it.isActionableFor(uid) || !it.isReadBy(uid) }
                    submitNotifications(actionable)
                    // mark non-actionable as read
                    logs.filter { !it.isActionableFor(uid) && !it.isReadBy(uid) }.take(10).forEach {
                        runCatching { activityRepository.markRead(it.id) }
                    }
                }
            }
        }
    }

    private fun handlePrimary(log: ActivityLog) {
        val uid = sessionManager.getUid()
        lifecycleScope.launch {
            try {
                when {
                    log.type == ActivityLog.TYPE_TUKAR_TUGAS && log.isActionableFor(uid) -> {
                        swapRepository.respondToSwap(log.swapRequestId, true)
                        activityRepository.resolveAction(log.id)
                        Toast.makeText(this@NotifikasiActivity, "Tukar tugas disetujui", Toast.LENGTH_SHORT).show()
                    }
                    log.type == ActivityLog.TYPE_BUKTI_DIKIRIM && log.isActionableFor(uid) -> openReview(log)
                    else -> {
                        activityRepository.markRead(log.id)
                        if (log.groupId.isNotBlank()) openGroup(log)
                    }
                }
            } catch (e: Exception) {
                Toast.makeText(this@NotifikasiActivity, FirebaseErrorMapper.message(e, "Gagal memproses"), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun handleSecondary(log: ActivityLog) {
        val uid = sessionManager.getUid()
        if (!log.isActionableFor(uid)) return
        lifecycleScope.launch {
            try {
                if (log.type == ActivityLog.TYPE_TUKAR_TUGAS) {
                    swapRepository.respondToSwap(log.swapRequestId, false)
                    activityRepository.resolveAction(log.id)
                    Toast.makeText(this@NotifikasiActivity, "Tukar tugas ditolak", Toast.LENGTH_SHORT).show()
                } else {
                    activityRepository.markRead(log.id)
                }
            } catch (e: Exception) {
                Toast.makeText(this@NotifikasiActivity, FirebaseErrorMapper.message(e, "Gagal memproses"), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun openReview(log: ActivityLog) {
        lifecycleScope.launch {
            val task = runCatching { taskRepository.getTask(log.taskId) }.getOrNull() ?: return@launch
            startActivity(Intent(this@NotifikasiActivity, CekBuktiActivity::class.java).apply {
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

    private fun openGroup(log: ActivityLog) {
        startActivity(Intent(this, TaskBoardActivity::class.java).apply {
            putExtra(TaskBoardActivity.EXTRA_GROUP_ID, log.groupId)
            putExtra(TaskBoardActivity.EXTRA_GROUP_NAME, log.groupName)
        })
    }

    fun submitNotifications(items: List<ActivityLog>) {
        notificationAdapter.submitList(items)
        binding.rvNotifikasi.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
        binding.layoutEmptyNotifikasi.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
    }
}

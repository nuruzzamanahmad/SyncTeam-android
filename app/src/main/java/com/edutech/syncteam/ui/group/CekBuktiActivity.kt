package com.edutech.syncteam.ui.group

import android.app.Dialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.view.View
import android.widget.ImageView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.edutech.syncteam.data.model.Task
import com.edutech.syncteam.data.model.TaskWeight
import com.edutech.syncteam.data.repository.TaskRepository
import com.edutech.syncteam.databinding.ActivityCekBuktiBinding
import com.edutech.syncteam.ui.dialog.DialogAlasanRevisi
import com.edutech.syncteam.utils.FirebaseErrorMapper
import com.edutech.syncteam.utils.SessionManager
import com.edutech.syncteam.utils.TaskBadgeStyler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CekBuktiActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCekBuktiBinding
    private lateinit var sessionManager: SessionManager
    private val taskRepository = TaskRepository()

    private var taskId: String = ""
    private var taskTitle: String = ""
    private var taskPoints: Int = TaskWeight.RINGAN.points
    private var senderName: String = ""
    private var currentTask: Task? = null
    private var proofBitmap: Bitmap? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCekBuktiBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sessionManager = SessionManager(this)
        taskId = intent.getStringExtra(EXTRA_TASK_ID).orEmpty()

        bindReviewData()
        setupInteractions()
        loadTaskFromFirestore()
    }

    private fun bindReviewData() {
        taskTitle = intent.getStringExtra(EXTRA_TASK_TITLE).orEmpty()
        taskPoints = intent.getIntExtra(EXTRA_TASK_POINTS, TaskWeight.RINGAN.points)
        senderName = intent.getStringExtra(EXTRA_SENDER_NAME).orEmpty()
        val groupName = intent.getStringExtra(EXTRA_GROUP_NAME).orEmpty()
        val criteria = intent.getStringExtra(EXTRA_TASK_CRITERIA).orEmpty()
        val proofUrl = intent.getStringExtra(EXTRA_PROOF_URL).orEmpty()
        val proofNote = intent.getStringExtra(EXTRA_PROOF_NOTE).orEmpty()
        val aiSummary = intent.getStringExtra(EXTRA_AI_SUMMARY).orEmpty()

        binding.tvCekSubtitle.text = groupName.ifBlank { "Tinjauan Kontribusi Tim" }
        binding.tvCekWeightBadge.let {
            TaskBadgeStyler.styleWeight(it, TaskWeight.fromPoints(taskPoints))
        }
        binding.tvCekTaskTitle.text = taskTitle.ifBlank { "Detail Bukti Tugas" }
        binding.tvCekSenderInitial.text = extractInitials(senderName)
        binding.tvCekSenderName.text = if (senderName.isNotBlank()) "Dikirim oleh $senderName" else "Dikirim oleh anggota tim"
        binding.tvCekCriteria.text = if (criteria.isNotBlank()) "Kriteria: $criteria" else "Kriteria penyelesaian tugas belum diatur."

        val submittedAt = intent.getLongExtra(EXTRA_PROOF_SUBMITTED_AT, 0L)
        binding.tvCekSubmittedAt.text = if (submittedAt > 0L) {
            "Dikirim: ${SimpleDateFormat("dd MMM yyyy · HH:mm", Locale("id", "ID")).format(Date(submittedAt))}"
        } else {
            "Bukti menunggu tinjauan"
        }

        if (aiSummary.isNotBlank()) {
            binding.cardAiPreCheckResult.visibility = View.VISIBLE
            binding.tvAiPreCheckTitle.text = "Pra-Cek AI: Sesuai Kriteria"
            binding.tvAiPreCheckSummary.text = aiSummary
        }

        bindProofPreview(
            intent.getStringExtra(EXTRA_PROOF_IMAGE_BASE64).orEmpty(),
            intent.getStringExtra(EXTRA_PROOF_ATTACHMENT_NAME).orEmpty()
        )
        bindProofLink(proofUrl)
        binding.tvCekSenderNote.text = if (proofNote.isNotBlank()) {
            "Catatan ${senderName.ifBlank { "pengirim" }}: $proofNote"
        } else {
            "Belum ada catatan tambahan dari pengirim."
        }
    }

    private fun loadTaskFromFirestore() {
        if (taskId.isBlank()) return
        lifecycleScope.launch {
            try {
                val task = withContext(Dispatchers.IO) { taskRepository.getTask(taskId) } ?: return@launch
                currentTask = task
                taskTitle = task.title.ifBlank { taskTitle }
                taskPoints = task.points
                senderName = task.assigneeName.ifBlank { senderName }

                binding.tvCekTaskTitle.text = taskTitle
                TaskBadgeStyler.styleWeight(
                    binding.tvCekWeightBadge,
                    TaskWeight.fromPoints(taskPoints)
                )
                binding.tvCekSenderName.text = "Dikirim oleh ${senderName.ifBlank { "anggota tim" }}"
                binding.tvCekSenderInitial.text = extractInitials(senderName)
                binding.tvCekCriteria.text = if (task.completionCriteria.isNotBlank()) "Kriteria: ${task.completionCriteria}" else "Kriteria penyelesaian tugas belum diatur."
                binding.tvCekSenderNote.text = if (task.proofNote.isNotBlank()) "Catatan ${senderName.ifBlank { "pengirim" }}: ${task.proofNote}" else "Belum ada catatan tambahan dari pengirim."
                if (task.submittedAt > 0L) {
                    binding.tvCekSubmittedAt.text = "Dikirim: ${SimpleDateFormat("dd MMM yyyy · HH:mm", Locale("id", "ID")).format(Date(task.submittedAt))}"
                }
                if (task.aiPreCheckSummary.isNotBlank()) {
                    binding.cardAiPreCheckResult.visibility = View.VISIBLE
                    binding.tvAiPreCheckTitle.text = if (task.aiPreCheckPassed) "Pra-Cek AI: Sesuai Kriteria" else "Pra-Cek AI: Perlu Perhatian"
                    binding.tvAiPreCheckSummary.text = task.aiPreCheckSummary
                }
                bindProofPreview(task.proofImageBase64, task.proofAttachmentName)
                bindProofLink(task.proofUrl)
            } catch (e: Exception) {
                // Data dari intent tetap dipakai jika Firestore gagal dimuat
                binding.tvCekSubmittedAt.text = FirebaseErrorMapper.message(e, "Gagal memuat data terbaru")
            }
        }
    }

    private fun bindProofPreview(base64: String, attachmentName: String) {
        if (base64.isBlank()) {
            proofBitmap = null
            binding.ivProofPreviewImage.visibility = View.GONE
            binding.layoutNoPreviewPlaceholder.visibility = View.VISIBLE
            binding.tvProofAttachmentLabel.text = attachmentName.ifBlank { "Tidak ada lampiran gambar" }
            binding.tvZoomProofHint.visibility = View.GONE
            binding.tvZoomProofHint.text = "Gunakan tautan bukti jika tersedia"
            return
        }
        val bitmap = runCatching {
            val bytes = Base64.decode(base64, Base64.NO_WRAP)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()

        if (bitmap != null) {
            proofBitmap = bitmap
            binding.ivProofPreviewImage.setImageBitmap(bitmap)
            binding.ivProofPreviewImage.visibility = View.VISIBLE
            binding.layoutNoPreviewPlaceholder.visibility = View.GONE
            binding.tvProofAttachmentLabel.text = attachmentName.ifBlank { "Bukti gambar" }
            binding.tvZoomProofHint.text = "Ketuk untuk memperbesar"
            binding.tvZoomProofHint.visibility = View.VISIBLE
        } else {
            proofBitmap = null
            binding.ivProofPreviewImage.visibility = View.GONE
            binding.layoutNoPreviewPlaceholder.visibility = View.VISIBLE
            binding.tvProofAttachmentLabel.text = attachmentName.ifBlank { "Lampiran tidak dapat ditampilkan" }
            binding.tvZoomProofHint.visibility = View.GONE
        }
    }

    private fun showProofPreview() {
        val bitmap = proofBitmap
        if (bitmap == null) {
            Toast.makeText(this, "Tidak ada gambar bukti untuk diperbesar", Toast.LENGTH_SHORT).show()
            return
        }
        val imageView = ImageView(this).apply {
            setImageBitmap(bitmap)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.BLACK)
        }
        val dialog = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        dialog.setContentView(imageView)
        imageView.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    private fun bindProofLink(proofUrl: String) {
        if (proofUrl.isNotBlank()) {
            binding.btnOpenProofLink.visibility = View.VISIBLE
            binding.tvProofLinkUrl.text = proofUrl
            binding.btnOpenProofLink.setOnClickListener {
                val normalized = if (proofUrl.startsWith("http")) proofUrl else "https://$proofUrl"
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(normalized))) }
                    .onFailure { Toast.makeText(this, "Tidak dapat membuka tautan", Toast.LENGTH_SHORT).show() }
            }
        } else {
            binding.btnOpenProofLink.visibility = View.GONE
        }
    }

    private fun setupInteractions() {
        binding.btnBackCekBukti.setOnClickListener { finish() }
        binding.cardProofAttachmentPreview.setOnClickListener { showProofPreview() }

        binding.btnRequestRevision.setOnClickListener {
            DialogAlasanRevisi.newInstance(
                taskTitle = taskTitle.ifBlank { "Tugas Tim" },
                taskPoints = taskPoints,
                senderName = senderName.ifBlank { "Anggota" }
            ) { reason -> requestRevision(reason) }.show(supportFragmentManager, DialogAlasanRevisi.TAG)
        }

        binding.btnApproveProof.setOnClickListener { approveProof() }
    }

    private fun approveProof() {
        if (taskId.isBlank()) {
            Toast.makeText(this, "ID tugas tidak valid", Toast.LENGTH_SHORT).show()
            return
        }
        setLoading(true)
        val reviewerName = sessionManager.getCachedUser().name.ifBlank { "Peninjau" }
        lifecycleScope.launch {
            try {
                taskRepository.approveProof(taskId, reviewerName)
                Toast.makeText(this@CekBuktiActivity, "Bukti disetujui. +${taskPoints}p untuk ${senderName.ifBlank { "anggota" }}.", Toast.LENGTH_LONG).show()
                finish()
            } catch (e: Exception) {
                Toast.makeText(this@CekBuktiActivity, FirebaseErrorMapper.message(e, "Gagal menyetujui bukti"), Toast.LENGTH_LONG).show()
            } finally {
                setLoading(false)
            }
        }
    }

    private fun requestRevision(reason: String) {
        if (taskId.isBlank()) {
            Toast.makeText(this, "ID tugas tidak valid", Toast.LENGTH_SHORT).show()
            return
        }
        setLoading(true)
        val reviewerName = sessionManager.getCachedUser().name.ifBlank { "Peninjau" }
        lifecycleScope.launch {
            try {
                taskRepository.requestRevision(taskId, reviewerName, reason)
                Toast.makeText(this@CekBuktiActivity, "Catatan revisi dikirim ke ${senderName.ifBlank { "anggota" }}.", Toast.LENGTH_LONG).show()
                finish()
            } catch (e: Exception) {
                Toast.makeText(this@CekBuktiActivity, FirebaseErrorMapper.message(e, "Gagal mengirim revisi"), Toast.LENGTH_LONG).show()
            } finally {
                setLoading(false)
            }
        }
    }

    private fun setLoading(loading: Boolean) {
        binding.btnApproveProof.isEnabled = !loading
        binding.btnRequestRevision.isEnabled = !loading
        binding.btnApproveProof.alpha = if (loading) 0.6f else 1f
    }

    private fun extractInitials(name: String): String {
        val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return when {
            parts.isEmpty() -> "--"
            parts.size == 1 -> parts[0].take(2).uppercase()
            else -> "${parts.first().first()}${parts.last().first()}".uppercase()
        }
    }

    companion object {
        const val EXTRA_TASK_ID = "extra_task_id"
        const val EXTRA_TASK_TITLE = "extra_task_title"
        const val EXTRA_TASK_POINTS = "extra_task_points"
        const val EXTRA_TASK_CRITERIA = "extra_task_criteria"
        const val EXTRA_SENDER_NAME = "extra_sender_name"
        const val EXTRA_PROOF_URL = "extra_proof_url"
        const val EXTRA_PROOF_NOTE = "extra_proof_note"
        const val EXTRA_AI_SUMMARY = "extra_ai_summary"
        const val EXTRA_GROUP_NAME = "extra_group_name"
        const val EXTRA_PROOF_IMAGE_BASE64 = "extra_proof_image_base64"
        const val EXTRA_PROOF_ATTACHMENT_NAME = "extra_proof_attachment_name"
        const val EXTRA_PROOF_SUBMITTED_AT = "extra_proof_submitted_at"
    }
}

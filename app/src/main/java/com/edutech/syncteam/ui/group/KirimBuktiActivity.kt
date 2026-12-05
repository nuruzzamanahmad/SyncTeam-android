package com.edutech.syncteam.ui.group

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.Base64
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.edutech.syncteam.data.model.TaskWeight
import com.edutech.syncteam.data.repository.TaskRepository
import com.edutech.syncteam.databinding.ActivityKirimBuktiBinding
import com.edutech.syncteam.utils.FirebaseErrorMapper
import com.edutech.syncteam.utils.SessionManager
import com.edutech.syncteam.utils.TaskBadgeStyler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class KirimBuktiActivity : AppCompatActivity() {

    private lateinit var binding: ActivityKirimBuktiBinding
    private lateinit var sessionManager: SessionManager
    private val taskRepository = TaskRepository()

    private var selectedProofUri: Uri? = null
    private var selectedMimeType: String? = null
    private var selectedDisplayName: String = ""
    private var taskId: String = ""

    private val openProofLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            selectedProofUri = uri
            selectedMimeType = contentResolver.getType(uri)
            selectedDisplayName = resolveFileName(uri)
            binding.tvSelectedProofFileName.text = resolveFileDisplay(uri)
            binding.layoutSelectedProofFile.visibility = View.VISIBLE
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityKirimBuktiBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sessionManager = SessionManager(this)
        taskId = intent.getStringExtra(EXTRA_TASK_ID).orEmpty()

        bindTaskInfo()
        setupInteractions()
    }

    private fun bindTaskInfo() {
        val taskTitle = intent.getStringExtra(EXTRA_TASK_TITLE).orEmpty()
        val groupName = intent.getStringExtra(EXTRA_GROUP_NAME).orEmpty()
        val points = intent.getIntExtra(EXTRA_TASK_POINTS, TaskWeight.RINGAN.points)
        val deadline = intent.getLongExtra(EXTRA_TASK_DEADLINE, 0L)
        val criteria = intent.getStringExtra(EXTRA_TASK_CRITERIA).orEmpty()

        binding.tvKirimSubtitle.text = groupName.ifBlank { "Lampirkan hasil pengerjaan tugas" }
        binding.tvKirimTaskTitle.text = taskTitle.ifBlank { "Detail Tugas" }
        binding.tvKirimWeightBadge.let {
            TaskBadgeStyler.styleWeight(it, TaskWeight.fromPoints(points))
        }
        binding.tvKirimDeadline.text = if (deadline > 0L) {
            SimpleDateFormat("dd MMM, HH:mm", Locale("id", "ID")).format(Date(deadline))
        } else {
            "Tanpa tenggat"
        }
        binding.tvKirimCriteria.text = if (criteria.isNotBlank()) {
            "Kriteria: $criteria"
        } else {
            "Kriteria selesai belum ditentukan."
        }
    }

    private fun setupInteractions() {
        binding.btnBackKirimBukti.setOnClickListener { finish() }

        binding.btnUploadProofDropzone.setOnClickListener {
            openProofLauncher.launch(arrayOf("image/*", "application/pdf"))
        }

        binding.btnRemoveProofFile.setOnClickListener {
            clearSelectedFile()
        }

        binding.btnSubmitProof.setOnClickListener {
            submitProof()
        }
    }

    private fun submitProof() {
        val proofLink = binding.etProofLink.text?.toString()?.trim().orEmpty()
        val proofNote = binding.etProofNote.text?.toString()?.trim().orEmpty()

        if (taskId.isBlank()) {
            Toast.makeText(this, "ID tugas tidak valid", Toast.LENGTH_SHORT).show()
            return
        }
        if (selectedProofUri == null && proofLink.isEmpty()) {
            Toast.makeText(this, "Lampirkan tangkapan layar/PDF atau isi tautan hasil kerja terlebih dahulu", Toast.LENGTH_SHORT).show()
            return
        }
        if (proofNote.isEmpty()) {
            binding.etProofNote.error = "Catatan pengerjaan wajib diisi"
            binding.etProofNote.requestFocus()
            return
        }

        setLoading(true)
        lifecycleScope.launch {
            try {
                val (base64, attachmentName) = withContext(Dispatchers.IO) {
                    encodeAttachment(selectedProofUri, selectedMimeType, selectedDisplayName)
                }
                val actorName = sessionManager.getCachedUser().name.ifBlank { "Anggota" }
                val aiSummary = buildSimpleAiSummary(proofNote, attachmentName, proofLink)

                taskRepository.submitProof(
                    taskId = taskId,
                    proofImageBase64 = base64,
                    proofAttachmentName = attachmentName,
                    proofLink = proofLink,
                    proofNote = proofNote,
                    aiSummary = aiSummary,
                    aiPassed = true,
                    actorName = actorName
                )

                Toast.makeText(this@KirimBuktiActivity, "Bukti berhasil dikirim. Menunggu tinjauan teman.", Toast.LENGTH_LONG).show()
                finish()
            } catch (e: Exception) {
                Toast.makeText(this@KirimBuktiActivity, FirebaseErrorMapper.message(e, "Gagal mengirim bukti"), Toast.LENGTH_LONG).show()
            } finally {
                setLoading(false)
            }
        }
    }

    private fun buildSimpleAiSummary(note: String, attachmentName: String, link: String): String {
        val parts = mutableListOf<String>()
        if (attachmentName.isNotBlank()) parts.add("Lampiran: $attachmentName")
        if (link.isNotBlank()) parts.add("Tautan disertakan")
        parts.add("Catatan: ${note.take(120)}")
        return "Pra-cek lokal: " + parts.joinToString(" · ")
    }

    private fun encodeAttachment(uri: Uri?, mimeType: String?, displayName: String): Pair<String, String> {
        if (uri == null) return "" to ""
        val name = displayName.ifBlank { "lampiran" }
        val isImage = mimeType?.startsWith("image/") == true || name.lowercase().matches(Regex(""".*\.(jpg|jpeg|png|webp|heic)$"""))

        if (!isImage) {
            // PDF/other: jangan simpan bytes besar ke Firestore (batas 1 MiB). Simpan nama saja.
            return "" to name
        }

        val input = contentResolver.openInputStream(uri) ?: return "" to name
        val original = input.use { BitmapFactory.decodeStream(it) } ?: return "" to name

        // Resize & compress agar aman di Firestore (limit dokumen 1 MiB)
        var bitmap = scaleDown(original, 1280)
        var quality = 80
        var bytes: ByteArray
        do {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            bytes = out.toByteArray()
            quality -= 10
        } while (bytes.size > 700_000 && quality >= 30)

        if (bytes.size > 900_000) {
            // masih terlalu besar, kecilkan lagi
            bitmap = scaleDown(bitmap, 960)
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 50, out)
            bytes = out.toByteArray()
        }

        if (!bitmap.isRecycled) bitmap.recycle()
        if (original != bitmap && !original.isRecycled) original.recycle()

        if (bytes.size > 950_000) {
            throw IllegalStateException("Gambar terlalu besar untuk disimpan di Firestore. Gunakan gambar lebih kecil atau kirim lewat tautan.")
        }

        val base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        val safeName = if (name.contains('.')) name.substringBeforeLast('.') + ".jpg" else "$name.jpg"
        return base64 to safeName
    }

    private fun scaleDown(src: Bitmap, maxDim: Int): Bitmap {
        val w = src.width
        val h = src.height
        val maxSide = maxOf(w, h)
        if (maxSide <= maxDim) return src
        val scale = maxDim.toFloat() / maxSide.toFloat()
        val nw = (w * scale).toInt().coerceAtLeast(1)
        val nh = (h * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, nw, nh, true)
    }

    private fun clearSelectedFile() {
        selectedProofUri = null
        selectedMimeType = null
        selectedDisplayName = ""
        binding.layoutSelectedProofFile.visibility = View.GONE
    }

    private fun setLoading(loading: Boolean) {
        binding.btnSubmitProof.isEnabled = !loading
        binding.btnUploadProofDropzone.isEnabled = !loading
        binding.btnRemoveProofFile.isEnabled = !loading
        binding.btnSubmitProof.text = if (loading) "Mengirim..." else "Kirim Bukti untuk Ditinjau"
    }

    private fun resolveFileDisplay(uri: Uri): String {
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (cursor.moveToFirst()) {
                val name = if (nameIdx >= 0) cursor.getString(nameIdx) else "Lampiran"
                val sizeBytes = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                return if (sizeBytes > 0L) {
                    val sizeMb = sizeBytes / (1024f * 1024f)
                    if (sizeMb >= 0.1f) {
                        String.format(Locale.US, "%s · %.1f MB", name, sizeMb)
                    } else {
                        String.format(Locale.US, "%s · %d KB", name, (sizeBytes / 1024L).coerceAtLeast(1L))
                    }
                } else {
                    name
                }
            }
        }
        return uri.lastPathSegment ?: "Lampiran terpilih"
    }

    private fun resolveFileName(uri: Uri): String {
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (cursor.moveToFirst() && nameIdx >= 0) return cursor.getString(nameIdx)
        }
        return uri.lastPathSegment ?: "lampiran"
    }

    companion object {
        const val EXTRA_TASK_ID = "extra_task_id"
        const val EXTRA_TASK_TITLE = "extra_task_title"
        const val EXTRA_TASK_POINTS = "extra_task_points"
        const val EXTRA_TASK_DEADLINE = "extra_task_deadline"
        const val EXTRA_TASK_CRITERIA = "extra_task_criteria"
        const val EXTRA_GROUP_NAME = "extra_group_name"
    }
}

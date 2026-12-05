package com.edutech.syncteam.ui.group

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.Base64
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.edutech.syncteam.data.model.TaskDraft
import com.edutech.syncteam.data.repository.GroupRepository
import com.edutech.syncteam.data.repository.TaskRepository
import com.edutech.syncteam.databinding.ActivityTambahTugasBinding
import com.edutech.syncteam.ui.dialog.BottomSheetUpgradePro
import com.edutech.syncteam.ui.dialog.DialogEditDrafAI
import com.edutech.syncteam.ui.group.adapter.TaskDraftAdapter
import com.edutech.syncteam.utils.AiDraftParser
import com.edutech.syncteam.utils.FirebaseErrorMapper
import com.edutech.syncteam.utils.SessionManager
import com.edutech.syncteam.utils.SubscriptionManager
import com.google.android.material.snackbar.Snackbar
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.firestore.FirebaseFirestore
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class TambahTugasActivity : AppCompatActivity() {

    private lateinit var binding: ActivityTambahTugasBinding
    private lateinit var draftAdapter: TaskDraftAdapter
    private lateinit var sessionManager: SessionManager

    private val groupRepository = GroupRepository()
    private val taskRepository = TaskRepository()
    private val subscriptionManager = SubscriptionManager()

    private val aiHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(90, TimeUnit.SECONDS)
            .build()
    }

    private val drafts = mutableListOf<TaskDraft>()
    private var selectedFileUri: Uri? = null
    private var groupId: String = ""
    private var groupName: String = ""
    private var sourceTaskId: String = ""

    private val openDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            selectedFileUri = uri
            binding.tvAttachSourceLabel.text = resolveFileName(uri)
            binding.btnClearSourceFile.visibility = View.VISIBLE
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityTambahTugasBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sessionManager = SessionManager(this)
        groupId = intent.getStringExtra(EXTRA_GROUP_ID).orEmpty()
        groupName = intent.getStringExtra(EXTRA_GROUP_NAME).orEmpty()
        sourceTaskId = intent.getStringExtra(EXTRA_SOURCE_TASK_ID).orEmpty()
        prefillSplitSource()
        binding.tvTambahTugasSubtitle.text = groupName.ifBlank { "Pilih kelompok dulu dari Workspace" }

        setupDraftList()
        setupInteractions()
        renderDraftSummary()
        observeGroupsIfNeeded()
    }

    private fun prefillSplitSource() {
        if (sourceTaskId.isBlank()) return
        val prefillTitle = intent.getStringExtra(EXTRA_PREFILL_TITLE).orEmpty().trim()
        val prefillDesc = intent.getStringExtra(EXTRA_PREFILL_DESC).orEmpty().trim()
        if (prefillTitle.isBlank() && prefillDesc.isBlank()) return
        binding.etLecturerInstructions.setText(
            buildString {
                append("Pecah tugas berikut menjadi beberapa sub-tugas yang adil untuk anggota tim:\n")
                if (prefillTitle.isNotBlank()) append("Judul tugas: $prefillTitle\n")
                if (prefillDesc.isNotBlank()) append("Deskripsi tugas: $prefillDesc\n")
                append("Pastikan setiap sub-tugas punya kriteria selesai yang jelas.")
            }
        )
        binding.etLecturerInstructions.setSelection(binding.etLecturerInstructions.text?.length ?: 0)
    }

    private fun observeGroupsIfNeeded() {
        if (groupId.isNotBlank()) return
        // fallback: ambil grup pertama user agar halaman tetap bisa dipakai dari quick action
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                groupRepository.observeMyGroups().collect { groups ->
                    val first = groups.firstOrNull { !it.isCompleted() }
                    if (first != null && groupId.isBlank()) {
                        groupId = first.id
                        groupName = first.courseName.ifBlank { first.name }
                        binding.tvTambahTugasSubtitle.text = groupName
                    } else if (first == null && groupId.isBlank()) {
                        binding.tvTambahTugasSubtitle.text = "Belum ada kelompok aktif. Buat/gabung dulu."
                    }
                }
            }
        }
    }

    private fun setupDraftList() {
        draftAdapter = TaskDraftAdapter(
            onEditDraft = { draft ->
                DialogEditDrafAI.newInstance(
                    draftId = draft.draftId,
                    title = draft.title,
                    points = draft.points,
                    subDeadlineTimestamp = draft.subDeadlineTimestamp,
                    completionCriteria = draft.completionCriteria
                ) { updatedDeadline, updatedCriteria ->
                    val index = drafts.indexOfFirst { it.draftId == draft.draftId }
                    if (index != -1) {
                        drafts[index] = drafts[index].copy(
                            subDeadlineTimestamp = updatedDeadline,
                            completionCriteria = updatedCriteria
                        )
                        renderDraftSummary()
                    }
                }.show(supportFragmentManager, DialogEditDrafAI.TAG)
            },
            onDeleteDraft = { draft ->
                drafts.removeAll { it.draftId == draft.draftId }
                renderDraftSummary()
            }
        )
        binding.rvTaskDrafts.apply {
            layoutManager = LinearLayoutManager(this@TambahTugasActivity)
            adapter = draftAdapter
        }
    }

    private fun setupInteractions() {
        binding.btnBackTambahTugas.setOnClickListener { finish() }

        binding.btnAttachSourceFile.setOnClickListener {
            openDocumentLauncher.launch(arrayOf("application/pdf", "image/*", "text/plain"))
        }
        binding.btnClearSourceFile.setOnClickListener {
            selectedFileUri = null
            binding.tvAttachSourceLabel.text = "Lampirkan PDF / Foto"
            binding.btnClearSourceFile.visibility = View.GONE
        }

        binding.btnGenerateDrafts.setOnClickListener { generateDraftsWithAi() }
        binding.btnPublishTasks.setOnClickListener { publishDrafts() }
    }

    private fun generateDraftsWithAi() {
        val promptText = binding.etLecturerInstructions.text?.toString()?.trim().orEmpty()
        if (promptText.isEmpty() && selectedFileUri == null) {
            binding.etLecturerInstructions.error = "Masukkan instruksi dosen atau lampirkan berkas terlebih dahulu"
            return
        }
        if (promptText.length < 20 && selectedFileUri == null) {
            binding.etLecturerInstructions.error = "Instruksi terlalu singkat. Jelaskan tugas/proyek lebih detail."
            return
        }

        setGenerating(true)
        lifecycleScope.launch {
            try {
                val user = sessionManager.getCachedUser()
                val group = if (groupId.isNotBlank()) groupRepository.getGroup(groupId) else null
                val aiUsedCount = group?.aiUsageCount ?: 0
                val hasPro = subscriptionManager.hasProAccess(user)
                binding.tvAiQuotaIndicator.text = if (hasPro) {
                    "Akses AI Tanpa Batas (Pro)"
                } else {
                    "Sisa kuota AI gratis: ${SubscriptionManager.MAX_FREE_AI_PER_PROJECT - aiUsedCount}/${SubscriptionManager.MAX_FREE_AI_PER_PROJECT} untuk proyek ini"
                }
                binding.tvAiQuotaIndicator.visibility = View.VISIBLE

                if (!hasPro && aiUsedCount >= SubscriptionManager.MAX_FREE_AI_PER_PROJECT) {
                    BottomSheetUpgradePro.newInstance("Kuota 3x AI gratis pada proyek ini sudah habis")
                        .show(supportFragmentManager, BottomSheetUpgradePro.TAG)
                    return@launch
                }

                val attachment = prepareAttachmentForAi()
                val memberCount = resolveMemberCount()
                val fullPrompt = buildAiPrompt(promptText, attachment != null, memberCount)
                val generated = generateTaskDrafts(fullPrompt, attachment)
                if (generated.isEmpty()) {
                    throw IllegalStateException("AI tidak mengembalikan draf tugas yang valid.")
                }

                drafts.clear()
                drafts.addAll(generated)
                if (groupId.isNotBlank()) {
                    runCatching { groupRepository.updateAiUsageCount(groupId) }
                }
                renderDraftSummary()
                Snackbar.make(
                    binding.root,
                    "${generated.size} draf AI siap dikurasi. Periksa tenggat & kriteria sebelum publikasi.",
                    Snackbar.LENGTH_LONG
                ).show()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showAiError(e)
            } finally {
                setGenerating(false)
            }
        }
    }

    private suspend fun generateTaskDrafts(
        fullPrompt: String,
        attachment: AiAttachment?
    ): List<TaskDraft> {
        if (isNetworkAvailable()) {
            val ai = Firebase.ai(backend = GenerativeBackend.googleAI())
            for (modelName in GEMINI_MODEL_CANDIDATES) {
                try {
                    val model = ai.generativeModel(
                        modelName = modelName,
                        generationConfig = generationConfig {
                            responseMimeType = "application/json"
                            temperature = 0.4f
                        },
                        systemInstruction = content { text(AI_SYSTEM_INSTRUCTION) }
                    )

                    val response = if (attachment != null) {
                        model.generateContent(
                            content {
                                text(fullPrompt)
                                inlineData(attachment.bytes, attachment.mimeType)
                            }
                        )
                    } else {
                        model.generateContent(fullPrompt)
                    }

                    val parsed = AiDraftParser.parseDrafts(response.text.orEmpty())
                    if (parsed.isNotEmpty()) return parsed
                    throw IllegalStateException("AI tidak mengembalikan draf tugas yang valid.")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(
                        "AI_GEMINI_PRIMARY",
                        "Gagal model $modelName: ${e.javaClass.simpleName} - ${e.message}",
                        e
                    )
                }
            }
        } else {
            Log.e(
                "AI_GEMINI_PRIMARY",
                "Semua model Gemini dilewati: perangkat sedang offline.",
                null
            )
        }

        return try {
            generateWithOpenRouter(fullPrompt, attachment)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(
                "AI_OPENROUTER_FALLBACK",
                "Gagal OpenRouter: ${e.javaClass.simpleName} - ${e.message}",
                e
            )
            throw e
        }
    }

    private suspend fun generateWithOpenRouter(
        fullPrompt: String,
        attachment: AiAttachment?
    ): List<TaskDraft> {
        val config = FirebaseFirestore.getInstance()
            .collection("config")
            .document("ai_provider")
            .get()
            .await()

        val apiKey = config.getString("openrouter_api_key").orEmpty().trim()
        if (apiKey.isBlank()) {
            throw IllegalStateException("Kunci layanan AI cadangan belum diatur oleh admin.")
        }
        val model = config.getString("openrouter_model").orEmpty().trim()
            .ifBlank { OPENROUTER_DEFAULT_MODEL }

        if (attachment != null) {
            try {
                return requestOpenRouter(apiKey, model, fullPrompt, attachment)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(
                    "AI_OPENROUTER_FALLBACK",
                    "Gagal mengirim gambar via OpenRouter, mencoba mode teks: ${e.javaClass.simpleName} - ${e.message}",
                    e
                )
            }
        }
        return requestOpenRouter(apiKey, model, fullPrompt, null)
    }

    private suspend fun requestOpenRouter(
        apiKey: String,
        model: String,
        fullPrompt: String,
        attachment: AiAttachment?
    ): List<TaskDraft> = withContext(Dispatchers.IO) {
        val messages = JSONArray().apply {
            put(
                JSONObject()
                    .put("role", "system")
                    .put("content", AI_SYSTEM_INSTRUCTION)
            )
            val userContent: Any = if (attachment != null) {
                val dataUrl = "data:${attachment.mimeType};base64," +
                    Base64.encodeToString(attachment.bytes, Base64.NO_WRAP)
                JSONArray().apply {
                    put(JSONObject().put("type", "text").put("text", fullPrompt))
                    put(
                        JSONObject()
                            .put("type", "image_url")
                            .put("image_url", JSONObject().put("url", dataUrl))
                    )
                }
            } else {
                fullPrompt
            }
            put(JSONObject().put("role", "user").put("content", userContent))
        }

        val payload = JSONObject()
            .put("model", model)
            .put("messages", messages)
            .put("temperature", 0.4)

        val request = Request.Builder()
            .url(OPENROUTER_ENDPOINT)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .addHeader("HTTP-Referer", "https://syncteam.app")
            .addHeader("X-Title", "SyncTeam")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        aiHttpClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException(
                    "Layanan AI cadangan menolak permintaan (${response.code})."
                )
            }
            val text = runCatching {
                JSONObject(body)
                    .optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?.optString("content")
                    .orEmpty()
            }.getOrDefault("")
            if (text.isBlank()) {
                throw IllegalStateException("Layanan AI cadangan tidak mengembalikan jawaban.")
            }
            AiDraftParser.parseDrafts(text)
        }
    }

    private suspend fun prepareAttachmentForAi(): AiAttachment? {
        val uri = selectedFileUri ?: return null
        val mimeType = contentResolver.getType(uri).orEmpty()
        if (!mimeType.startsWith("image/")) return null

        return withContext(Dispatchers.IO) {
            val original = contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            } ?: return@withContext null

            val scaled = if (original.width > AI_IMAGE_MAX_WIDTH) {
                val targetHeight = (original.height.toFloat() *
                    AI_IMAGE_MAX_WIDTH.toFloat() / original.width.toFloat())
                    .toInt()
                    .coerceAtLeast(1)
                Bitmap.createScaledBitmap(original, AI_IMAGE_MAX_WIDTH, targetHeight, true)
            } else {
                original
            }

            val output = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, AI_IMAGE_JPEG_QUALITY, output)
            if (scaled !== original) original.recycle()
            scaled.recycle()
            AiAttachment(mimeType = "image/jpeg", bytes = output.toByteArray())
        }
    }

    private fun isNetworkAvailable(): Boolean {
        val manager = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private suspend fun resolveMemberCount(): Int {
        if (groupId.isBlank()) return 1
        return runCatching { groupRepository.getGroup(groupId)?.getMemberCount() ?: 1 }
            .getOrDefault(1)
    }

    private fun buildAiPrompt(
        instructions: String,
        hasImageAttachment: Boolean,
        memberCount: Int
    ): String {
        val attachmentNote = selectedFileUri?.let { uri ->
            val name = resolveFileName(uri)
            if (hasImageAttachment) {
                "Lampiran gambar: $name. Analisis isi gambar sebagai konteks tambahan."
            } else {
                "Lampiran sumber (nama berkas saja, isi tidak dikirim): $name. Gunakan nama ini sebagai konteks bila relevan."
            }
        } ?: "Tidak ada lampiran sumber."

        return """
            Buat draf pembagian tugas proyek akademik dari instruksi berikut.
            $attachmentNote
            Jumlah anggota tim: $memberCount orang. Sesuaikan jumlah dan pembagian tugas agar adil untuk $memberCount anggota.

            Instruksi dosen / konteks tim:
            $instructions

            Kembalikan hanya JSON array (tanpa markdown) dengan 3 sampai 6 item.
            Setiap item wajib punya field:
            - title (string, singkat, jelas, maks 70 karakter)
            - description (string, detail pekerjaan)
            - weightCategory (string, salah satu: RINGAN, SEDANG, BERAT)
            - points (integer, wajib sesuai bobot: RINGAN=10, SEDANG=25, BERAT=50)
            - completionCriteria (string, kriteria selesai yang bisa dicek)
            - suggestedDeadlineDays (integer, 1-30, estimasi hari dari sekarang)

            Aturan penting:
            - Pecah jadi tugas yang adil dan bisa dikerjakan paralel sesuai jumlah anggota ($memberCount orang).
            - Gunakan bahasa Indonesia.
            - Jangan tambahkan field lain.
            - Jangan kembalikan teks di luar JSON.
        """.trimIndent()
    }

    private fun showAiError(error: Exception) {
        val message = error.message.orEmpty()
        val friendly = when {
            !isNetworkAvailable() ->
                "Tidak ada koneksi internet. Sambungkan perangkat lalu coba lagi."
            message.contains("kunci layanan ai cadangan", ignoreCase = true) ->
                "Layanan AI belum dikonfigurasi. Hubungi admin untuk mengaktifkannya."
            AiDraftParser.isModelUnavailableError(error) ->
                "Model AI yang dipilih belum tersedia. Coba lagi nanti."
            message.contains("429") || message.contains("quota", ignoreCase = true) || message.contains("rate", ignoreCase = true) ->
                "Batas pemakaian AI tercapai. Coba lagi beberapa saat."
            message.contains("API key", ignoreCase = true) || message.contains("permission", ignoreCase = true) || message.contains("App Check", ignoreCase = true) ||
                message.contains("401") || message.contains("403") ->
                "Layanan AI belum siap digunakan. Coba lagi nanti atau hubungi admin."
            message.contains("network", ignoreCase = true) || message.contains("Unable to resolve host", ignoreCase = true) || message.contains("timeout", ignoreCase = true) ->
                "Koneksi internet bermasalah. Periksa jaringan lalu coba lagi."
            else -> "Gagal membuat draf AI. Silakan coba lagi."
        }
        Snackbar.make(binding.root, friendly, Snackbar.LENGTH_LONG).show()
    }

    private fun publishDrafts() {
        if (drafts.isEmpty()) {
            Toast.makeText(this, "Belum ada draf tugas untuk dipublikasikan", Toast.LENGTH_SHORT).show()
            return
        }
        if (groupId.isBlank()) {
            Toast.makeText(this, "Pilih/buka halaman ini dari kelompok yang valid", Toast.LENGTH_LONG).show()
            return
        }
        val actor = sessionManager.getCachedUser().name.ifBlank { "Ketua" }
        setPublishing(true)
        lifecycleScope.launch {
            try {
                taskRepository.publishDrafts(
                    groupId = groupId,
                    groupName = groupName.ifBlank { "Kelompok" },
                    actorName = actor,
                    drafts = drafts.toList(),
                    sourceTaskId = sourceTaskId
                )
                val message = if (sourceTaskId.isNotBlank()) {
                    "${drafts.size} sub-tugas dipublikasikan. Tugas asal telah dipindahkan."
                } else {
                    "${drafts.size} tugas dipublikasikan"
                }
                Toast.makeText(this@TambahTugasActivity, message, Toast.LENGTH_SHORT).show()
                finish()
            } catch (e: Exception) {
                Toast.makeText(this@TambahTugasActivity, FirebaseErrorMapper.message(e, "Gagal mempublikasikan tugas"), Toast.LENGTH_LONG).show()
            } finally {
                setPublishing(false)
            }
        }
    }

    private fun setPublishing(loading: Boolean) {
        binding.btnPublishTasks.isEnabled = !loading
        binding.btnGenerateDrafts.isEnabled = !loading
        binding.btnPublishTasks.text = if (loading) "Menyimpan..." else "Publikasikan ${drafts.size} Tugas ke Tim"
    }

    private fun setGenerating(loading: Boolean) {
        binding.btnGenerateDrafts.isEnabled = !loading
        binding.btnPublishTasks.isEnabled = !loading
        binding.btnAttachSourceFile.isEnabled = !loading
        binding.etLecturerInstructions.isEnabled = !loading
        binding.progressGenerateDrafts.visibility = if (loading) View.VISIBLE else View.GONE
        binding.ivGenerateDrafts.visibility = if (loading) View.GONE else View.VISIBLE
        binding.tvGenerateDraftsLabel.text = if (loading) "Membuat Draf..." else "Buat Draf"
    }

    private fun renderDraftSummary() {
        val totalPoints = drafts.sumOf { it.points }
        binding.tvDraftSummaryHeader.text = "Kurasi Draf (${drafts.size} Tugas · ${totalPoints}p)"
        binding.btnPublishTasks.text = "Publikasikan ${drafts.size} Tugas ke Tim"

        draftAdapter.submitList(drafts)
        binding.rvTaskDrafts.visibility = if (drafts.isEmpty()) View.GONE else View.VISIBLE
        binding.layoutEmptyDrafts.visibility = if (drafts.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun resolveFileName(uri: Uri): String {
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (cursor.moveToFirst() && nameIndex >= 0) {
                return cursor.getString(nameIndex)
            }
        }
        return uri.lastPathSegment ?: "Lampiran terpilih"
    }

    private data class AiAttachment(val mimeType: String, val bytes: ByteArray)

    companion object {
        const val EXTRA_GROUP_ID = "extra_group_id"
        const val EXTRA_GROUP_NAME = "extra_group_name"
        const val EXTRA_SOURCE_TASK_ID = "extra_source_task_id"
        const val EXTRA_PREFILL_TITLE = "extra_prefill_title"
        const val EXTRA_PREFILL_DESC = "extra_prefill_desc"

        private const val OPENROUTER_ENDPOINT = "https://openrouter.ai/api/v1/chat/completions"
        private const val OPENROUTER_DEFAULT_MODEL = "openrouter/free"
        private const val AI_IMAGE_MAX_WIDTH = 800
        private const val AI_IMAGE_JPEG_QUALITY = 70

        private val GEMINI_MODEL_CANDIDATES = listOf(
            "gemini-2.5-flash",
            "gemini-2.5-flash-lite",
            "gemini-2.0-flash",
            "gemini-3-flash-preview"
        )

        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        private const val AI_SYSTEM_INSTRUCTION = """
Kamu adalah asisten akademik untuk SyncTeam yang membantu ketua kelompok memecah instruksi dosen menjadi draf tugas proyek.
Tugasmu: hasilkan pembagian tugas yang adil, spesifik, dan bisa langsung dipakai.
Aturan output:
- Kembalikan HANYA JSON array valid (tanpa markdown, tanpa penjelasan).
- Setiap item berisi: title, description, weightCategory, points, completionCriteria, suggestedDeadlineDays.
- weightCategory hanya: RINGAN, SEDANG, atau BERAT.
- Mapping poin wajib: RINGAN=10, SEDANG=25, BERAT=50. Nilai points harus konsisten dengan weightCategory.
- suggestedDeadlineDays adalah bilangan bulat 1-30.
- WAJIB: Seluruh isi JSON pada field title, description, dan completionCriteria harus ditulis dalam bahasa Indonesia yang alami, jelas, dan sesuai konteks tugas kuliah/sekolah.
- Gunakan istilah akademik yang relevan dengan konteks instruksi (mis. laporan, presentasi, riset, revisi), bukan terjemahan kaku.
"""
    }
}

package com.edutech.syncteam.ui.group

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.edutech.syncteam.R
import com.edutech.syncteam.data.model.Group
import com.edutech.syncteam.data.repository.GroupRepository
import com.edutech.syncteam.databinding.ActivityBuatKelompokBinding
import com.edutech.syncteam.ui.dialog.BottomSheetUpgradePro
import com.edutech.syncteam.utils.FirebaseErrorMapper
import com.edutech.syncteam.utils.SessionManager
import com.edutech.syncteam.utils.SubscriptionManager
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class BuatKelompokActivity : AppCompatActivity() {

    private lateinit var binding: ActivityBuatKelompokBinding
    private lateinit var sessionManager: SessionManager
    private val groupRepository = GroupRepository()
    private val subscriptionManager = SubscriptionManager()

    private var generatedInviteCode: String = Group.generateInviteCode()
    private var selectedDeadlineTimestamp: Long = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBuatKelompokBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sessionManager = SessionManager(this)
        renderInviteCode()
        setupInteractions()
    }

    private fun renderInviteCode() {
        binding.tvGeneratedInviteCode.text = generatedInviteCode
        binding.tvGeneratedInviteLink.text = Group.buildInviteLink(generatedInviteCode)
    }

    private fun setupInteractions() {
        binding.btnBackBuatKelompok.setOnClickListener { finish() }

        binding.btnPickProjectDeadline.setOnClickListener { openDeadlinePicker() }

        binding.btnCopyInviteCode.setOnClickListener {
            copyToClipboard("Kode Undangan", generatedInviteCode)
            Toast.makeText(this, "Kode undangan berhasil disalin", Toast.LENGTH_SHORT).show()
        }

        binding.btnCopyInviteLink.setOnClickListener {
            copyToClipboard("Tautan Undangan", Group.buildInviteLink(generatedInviteCode))
            Toast.makeText(this, "Tautan undangan berhasil disalin", Toast.LENGTH_SHORT).show()
        }

        binding.btnCreateGroupNow.setOnClickListener { submitCreateGroup() }
    }

    private fun copyToClipboard(label: String, value: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
    }

    private fun submitCreateGroup() {
        val courseName = binding.etCourseName.text?.toString()?.trim().orEmpty()
        val normalizedClass = Group.normalizeClassName(binding.etClassName.text?.toString().orEmpty())
        val groupName = binding.etGroupName.text?.toString()?.trim().orEmpty()
        val description = "Dibuat oleh ${sessionManager.getCachedUser().name.ifBlank { "ketua" }}"

        when {
            courseName.isEmpty() -> {
                binding.etCourseName.error = "Nama mata kuliah / proyek wajib diisi"
                binding.etCourseName.requestFocus()
            }
            normalizedClass.isEmpty() -> {
                binding.etClassName.error = "Kelas wajib diisi"
                binding.etClassName.requestFocus()
            }
            groupName.isEmpty() -> {
                binding.etGroupName.error = "Nama kelompok wajib diisi"
                binding.etGroupName.requestFocus()
            }
            selectedDeadlineTimestamp <= 0L -> {
                Toast.makeText(this, "Pilih tenggat akhir proyek terlebih dahulu", Toast.LENGTH_SHORT).show()
            }
            else -> {
                binding.etClassName.setText(normalizedClass)
                val user = sessionManager.getCachedUser()
                if (user.uid.isBlank()) {
                    Toast.makeText(this, "Sesi pengguna tidak ditemukan. Silakan masuk ulang.", Toast.LENGTH_LONG).show()
                    return
                }
                val selectedMemberLimit = resolveSelectedMemberLimit()
                val isPro = subscriptionManager.hasProAccess(user)
                if (!isPro && selectedMemberLimit > SubscriptionManager.MAX_FREE_GROUP_MEMBERS) {
                    BottomSheetUpgradePro.newInstance().show(supportFragmentManager, BottomSheetUpgradePro.TAG)
                    return
                }
                setLoading(true)
                lifecycleScope.launch {
                    try {
                        val currentUser = sessionManager.getCachedUser()
                        val myGroups = runCatching { groupRepository.getMyGroups() }.getOrNull() ?: emptyList()
                        val activeCount = myGroups.count { !it.isCompleted() }
                        if (!subscriptionManager.canCreateOrJoinGroup(currentUser, activeCount)) {
                            BottomSheetUpgradePro.newInstance("Kuota 2 kelompok gratis sudah penuh")
                                .show(supportFragmentManager, BottomSheetUpgradePro.TAG)
                            return@launch
                        }
                        val group = groupRepository.createGroup(
                            name = groupName,
                            courseName = courseName,
                            className = normalizedClass,
                            description = description,
                            deadlineTimestamp = selectedDeadlineTimestamp,
                            leaderName = user.name.ifBlank { "Ketua" },
                            leaderNimNis = user.nimNis,
                            maxMembers = if (isPro) selectedMemberLimit else SubscriptionManager.MAX_FREE_GROUP_MEMBERS
                        )
                        Toast.makeText(
                            this@BuatKelompokActivity,
                            "Kelompok \"${group.name}\" dibuat. Kode: ${group.inviteCode}",
                            Toast.LENGTH_LONG
                        ).show()
                        finish()
                    } catch (e: Exception) {
                        Toast.makeText(this@BuatKelompokActivity, FirebaseErrorMapper.message(e, "Gagal membuat kelompok"), Toast.LENGTH_LONG).show()
                    } finally {
                        setLoading(false)
                    }
                }
            }
        }
    }

    private fun resolveSelectedMemberLimit(): Int {
        val checkedId = binding.rgGroupMemberLimit.checkedRadioButtonId
        return when (checkedId) {
            R.id.rbMember10 -> 10
            R.id.rbMember15 -> 15
            R.id.rbMember20 -> 20
            else -> 5
        }
    }

    private fun setLoading(loading: Boolean) {
        binding.btnCreateGroupNow.isEnabled = !loading
        binding.btnCreateGroupNow.text = if (loading) "Menyimpan..." else "Buat Kelompok Sekarang"
    }

    private fun openDeadlinePicker() {
        val cal = Calendar.getInstance()
        DatePickerDialog(
            this,
            { _, year, month, dayOfMonth ->
                cal.set(Calendar.YEAR, year)
                cal.set(Calendar.MONTH, month)
                cal.set(Calendar.DAY_OF_MONTH, dayOfMonth)
                TimePickerDialog(
                    this,
                    { _, hourOfDay, minute ->
                        cal.set(Calendar.HOUR_OF_DAY, hourOfDay)
                        cal.set(Calendar.MINUTE, minute)
                        cal.set(Calendar.SECOND, 0)
                        selectedDeadlineTimestamp = cal.timeInMillis
                        binding.tvProjectDeadline.text = SimpleDateFormat(
                            "EEE, dd MMM yyyy · HH:mm",
                            Locale("id", "ID")
                        ).format(Date(selectedDeadlineTimestamp))
                        binding.tvProjectDeadline.setTextColor(
                            ContextCompat.getColor(this, R.color.text_primary)
                        )
                    },
                    23,
                    59,
                    true
                ).show()
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }
}

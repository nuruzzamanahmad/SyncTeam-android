package com.edutech.syncteam.ui.dialog

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.edutech.syncteam.data.model.Group
import com.edutech.syncteam.data.model.Task
import com.edutech.syncteam.data.repository.GroupRepository
import com.edutech.syncteam.data.repository.TaskRepository
import com.edutech.syncteam.databinding.BottomSheetPengaturanKelompokBinding
import com.edutech.syncteam.utils.FirebaseErrorMapper
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class BottomSheetPengaturanKelompok : BottomSheetDialogFragment() {

    private var _binding: BottomSheetPengaturanKelompokBinding? = null
    private val binding get() = _binding!!

    private val groupRepository = GroupRepository()
    private val taskRepository = TaskRepository()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetPengaturanKelompokBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val groupId = arguments?.getString(ARG_GROUP_ID).orEmpty()
        val groupTitle = arguments?.getString(ARG_GROUP_TITLE).orEmpty()
        val groupSubtitle = arguments?.getString(ARG_GROUP_SUBTITLE).orEmpty()
        val inviteCode = arguments?.getString(ARG_INVITE_CODE).orEmpty().ifBlank { "GRP-XXX" }
        var deadlineTimestamp = arguments?.getLong(ARG_DEADLINE) ?: 0L
        val isLeader = arguments?.getBoolean(ARG_IS_LEADER) ?: false

        binding.tvGroupSettingsSubtitle.text = listOfNotNull(
            groupTitle.takeIf { it.isNotBlank() },
            groupSubtitle.takeIf { it.isNotBlank() }
        ).joinToString(" · ").ifBlank { "Kelola akses dan status proyek" }

        binding.tvCopyInviteSubtitle.text = "$inviteCode · Bagikan kode ke anggota susulan"
        binding.tvCopyInviteLinkSubtitle.text = Group.buildInviteLink(inviteCode)
        binding.tvCurrentProjectDeadline.text = if (deadlineTimestamp > 0L) {
            "Saat ini: ${formatDate(deadlineTimestamp)}"
        } else {
            "Belum ada tenggat proyek"
        }

        binding.rowEditProjectDeadline.visibility = if (isLeader) View.VISIBLE else View.GONE
        binding.rowMarkGroupComplete.visibility = if (isLeader) View.VISIBLE else View.GONE
        // Ketua tidak bisa keluar dari kelompok yang dipimpinnya.
        binding.rowLeaveGroup.visibility = if (isLeader) View.GONE else View.VISIBLE

        binding.rowCopyGroupInvite.setOnClickListener {
            copyToClipboard("Kode Undangan", inviteCode)
            Toast.makeText(requireContext(), "Kode undangan berhasil disalin", Toast.LENGTH_SHORT).show()
            dismiss()
        }

        binding.rowCopyGroupInviteLink.setOnClickListener {
            copyToClipboard("Tautan Undangan", Group.buildInviteLink(inviteCode))
            Toast.makeText(requireContext(), "Tautan undangan berhasil disalin", Toast.LENGTH_SHORT).show()
            dismiss()
        }

        binding.rowEditProjectDeadline.setOnClickListener {
            openDeadlinePicker { newDeadline ->
                deadlineTimestamp = newDeadline
                binding.tvCurrentProjectDeadline.text = "Saat ini: ${formatDate(newDeadline)}"
                if (groupId.isBlank()) {
                    Toast.makeText(requireContext(), "ID kelompok tidak tersedia", Toast.LENGTH_SHORT).show()
                    return@openDeadlinePicker
                }
                viewLifecycleOwner.lifecycleScope.launch {
                    runCatching { groupRepository.updateDeadline(groupId, newDeadline) }
                        .onSuccess { Toast.makeText(requireContext(), "Tenggat proyek diperbarui", Toast.LENGTH_SHORT).show() }
                        .onFailure { Toast.makeText(requireContext(), FirebaseErrorMapper.message(it, "Gagal menyimpan tenggat"), Toast.LENGTH_LONG).show() }
                }
            }
        }

        binding.rowMarkGroupComplete.setOnClickListener {
            if (groupId.isBlank()) {
                Toast.makeText(requireContext(), "ID kelompok tidak tersedia", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            viewLifecycleOwner.lifecycleScope.launch {
                val unfinished = runCatching {
                    taskRepository.getTasksByGroup(groupId)
                        .count { it.status != Task.STATUS_SELESAI }
                }.getOrDefault(0)

                if (unfinished > 0) {
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle("Selesaikan Proyek?")
                        .setMessage(
                            "Masih ada $unfinished tugas yang belum selesai. " +
                                "Tetap tandai proyek ini selesai dan pindahkan ke Arsip?"
                        )
                        .setNegativeButton("Batal", null)
                        .setPositiveButton("Ya, Selesaikan") { _, _ ->
                            markGroupComplete(groupId)
                        }
                        .show()
                } else {
                    markGroupComplete(groupId)
                }
            }
        }

        binding.rowLeaveGroup.setOnClickListener {
            if (groupId.isBlank()) {
                Toast.makeText(requireContext(), "ID kelompok tidak tersedia", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            viewLifecycleOwner.lifecycleScope.launch {
                runCatching { groupRepository.leaveGroup(groupId) }
                    .onSuccess {
                        Toast.makeText(requireContext(), "Keluar dari kelompok", Toast.LENGTH_SHORT).show()
                        dismiss()
                    }
                    .onFailure { Toast.makeText(requireContext(), FirebaseErrorMapper.message(it, "Gagal keluar kelompok"), Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun markGroupComplete(groupId: String) {
        viewLifecycleOwner.lifecycleScope.launch {
            runCatching { groupRepository.markGroupCompleted(groupId) }
                .onSuccess {
                    Toast.makeText(requireContext(), "Proyek ditandai selesai", Toast.LENGTH_SHORT).show()
                    dismiss()
                }
                .onFailure {
                    Toast.makeText(
                        requireContext(),
                        FirebaseErrorMapper.message(it, "Gagal menyelesaikan proyek"),
                        Toast.LENGTH_LONG
                    ).show()
                }
        }
    }

    private fun copyToClipboard(label: String, value: String) {
        val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
    }

    private fun openDeadlinePicker(onSelected: (Long) -> Unit) {
        val cal = Calendar.getInstance()
        if (arguments?.getLong(ARG_DEADLINE, 0L) ?: 0L > 0L) {
            cal.timeInMillis = arguments?.getLong(ARG_DEADLINE, 0L) ?: System.currentTimeMillis()
        }
        DatePickerDialog(
            requireContext(),
            { _, year, month, dayOfMonth ->
                cal.set(Calendar.YEAR, year)
                cal.set(Calendar.MONTH, month)
                cal.set(Calendar.DAY_OF_MONTH, dayOfMonth)
                TimePickerDialog(
                    requireContext(),
                    { _, hourOfDay, minute ->
                        cal.set(Calendar.HOUR_OF_DAY, hourOfDay)
                        cal.set(Calendar.MINUTE, minute)
                        cal.set(Calendar.SECOND, 0)
                        onSelected(cal.timeInMillis)
                    },
                    cal.get(Calendar.HOUR_OF_DAY),
                    cal.get(Calendar.MINUTE),
                    true
                ).show()
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    private fun formatDate(timestamp: Long): String =
        SimpleDateFormat("EEE, dd MMM yyyy · HH:mm", Locale("id", "ID")).format(Date(timestamp))

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "BottomSheetPengaturanKelompok"
        private const val ARG_GROUP_ID = "arg_group_id"
        private const val ARG_GROUP_TITLE = "arg_group_title"
        private const val ARG_GROUP_SUBTITLE = "arg_group_subtitle"
        private const val ARG_INVITE_CODE = "arg_invite_code"
        private const val ARG_DEADLINE = "arg_deadline"
        private const val ARG_IS_LEADER = "arg_is_leader"

        fun newInstance(
            groupId: String,
            groupTitle: String,
            groupSubtitle: String,
            inviteCode: String,
            deadlineTimestamp: Long,
            isLeader: Boolean
        ): BottomSheetPengaturanKelompok = BottomSheetPengaturanKelompok().apply {
            arguments = Bundle().apply {
                putString(ARG_GROUP_ID, groupId)
                putString(ARG_GROUP_TITLE, groupTitle)
                putString(ARG_GROUP_SUBTITLE, groupSubtitle)
                putString(ARG_INVITE_CODE, inviteCode)
                putLong(ARG_DEADLINE, deadlineTimestamp)
                putBoolean(ARG_IS_LEADER, isLeader)
            }
        }
    }
}

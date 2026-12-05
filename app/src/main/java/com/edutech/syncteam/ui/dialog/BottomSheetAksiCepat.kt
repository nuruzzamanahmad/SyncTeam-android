package com.edutech.syncteam.ui.dialog

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.edutech.syncteam.data.model.Group
import com.edutech.syncteam.data.repository.GroupRepository
import com.edutech.syncteam.databinding.BottomSheetAksiCepatBinding
import com.edutech.syncteam.ui.group.BuatKelompokActivity
import com.edutech.syncteam.ui.group.TambahTugasActivity
import com.edutech.syncteam.utils.FirebaseErrorMapper
import com.edutech.syncteam.utils.SessionManager
import com.edutech.syncteam.utils.SubscriptionManager
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.launch

class BottomSheetAksiCepat : BottomSheetDialogFragment() {

    private var _binding: BottomSheetAksiCepatBinding? = null
    private val binding get() = _binding!!

    private val groupRepository = GroupRepository()
    private lateinit var sessionManager: SessionManager
    private val subscriptionManager = SubscriptionManager()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetAksiCepatBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        sessionManager = SessionManager(requireContext())

        binding.cardQuickCreateTask.setOnClickListener {
            dismiss()
            startActivity(Intent(requireContext(), TambahTugasActivity::class.java))
        }

        binding.cardQuickCreateGroup.setOnClickListener {
            viewLifecycleOwner.lifecycleScope.launch {
                val user = sessionManager.getCachedUser()
                val activeGroups = runCatching { groupRepository.getMyGroups() }.getOrNull() ?: emptyList()
                val activeCount = activeGroups.count { !it.isCompleted() }
                val canProceed = user.uid.isNotBlank() && subscriptionManager.canCreateOrJoinGroup(user, activeCount)
                if (!canProceed) {
                    BottomSheetUpgradePro.newInstance(
                        limitReason = "Kuota 2 kelompok gratis sudah penuh"
                    ).show(parentFragmentManager, BottomSheetUpgradePro.TAG)
                } else {
                    dismiss()
                    startActivity(Intent(requireContext(), BuatKelompokActivity::class.java))
                }
            }
        }

        binding.btnQuickJoinGroup.setOnClickListener {
            val normalizedCode = Group.normalizeInviteCodeInput(
                binding.etQuickJoinCode.text?.toString().orEmpty()
            )
            if (normalizedCode.isEmpty()) {
                binding.etQuickJoinCode.error = "Masukkan kode kelompok"
                return@setOnClickListener
            }
            val user = sessionManager.getCachedUser()
            if (user.uid.isBlank()) {
                Toast.makeText(requireContext(), "Sesi pengguna tidak ditemukan", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            viewLifecycleOwner.lifecycleScope.launch {
                val activeGroups = runCatching { groupRepository.getMyGroups() }.getOrNull() ?: emptyList()
                val activeCount = activeGroups.count { !it.isCompleted() }
                if (!subscriptionManager.canCreateOrJoinGroup(user, activeCount)) {
                    BottomSheetUpgradePro.newInstance(
                        limitReason = "Kuota 2 kelompok gratis sudah penuh"
                    ).show(parentFragmentManager, BottomSheetUpgradePro.TAG)
                    return@launch
                }
                binding.btnQuickJoinGroup.isEnabled = false
                try {
                    val group = groupRepository.joinGroupByInviteCode(
                        rawCode = normalizedCode,
                        memberName = user.name.ifBlank { "Anggota" },
                        memberNimNis = user.nimNis
                    )
                    Toast.makeText(
                        requireContext(),
                        "Berhasil bergabung ke ${group.courseName.ifBlank { group.name }}",
                        Toast.LENGTH_LONG
                    ).show()
                    dismiss()
                } catch (e: Exception) {
                    Toast.makeText(requireContext(), FirebaseErrorMapper.message(e, "Gagal bergabung ke kelompok"), Toast.LENGTH_LONG).show()
                } finally {
                    if (isAdded) binding.btnQuickJoinGroup.isEnabled = true
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "BottomSheetAksiCepat"
        fun newInstance(): BottomSheetAksiCepat = BottomSheetAksiCepat()
    }
}

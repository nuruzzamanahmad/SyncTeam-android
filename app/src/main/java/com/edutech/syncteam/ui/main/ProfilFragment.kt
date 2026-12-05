package com.edutech.syncteam.ui.main

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edutech.syncteam.R
import com.edutech.syncteam.data.model.Task
import com.edutech.syncteam.data.model.User
import com.edutech.syncteam.data.repository.GroupRepository
import com.edutech.syncteam.data.repository.TaskRepository
import com.edutech.syncteam.data.repository.UserRepository
import com.edutech.syncteam.databinding.FragmentProfilBinding
import com.edutech.syncteam.ui.auth.LoginActivity
import com.edutech.syncteam.ui.dialog.BottomSheetUpgradePro
import com.edutech.syncteam.ui.dialog.DialogEditProfil
import com.edutech.syncteam.ui.dialog.DialogUbahSandi
import com.edutech.syncteam.utils.ProfilePhotoCodec
import com.edutech.syncteam.utils.SessionManager
import com.edutech.syncteam.utils.SubscriptionManager
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class ProfilFragment : Fragment() {

    private var _binding: FragmentProfilBinding? = null
    private val binding get() = _binding!!

    private lateinit var sessionManager: SessionManager
    private val userRepository = UserRepository()
    private val groupRepository = GroupRepository()
    private val taskRepository = TaskRepository()

    private var latestUser: User? = null
    private var completedTasksCount: Int? = null
    private var completedProjectsCount: Int? = null
    private var onTimePercentage: Int = 0
    private var activeGroupCount: Int = 0
    private val subscriptionManager = SubscriptionManager()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentProfilBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        sessionManager = SessionManager(requireContext())

        bindUserProfile(sessionManager.getCachedUser())
        setupMenuInteractions()
        observeProfile()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeProfile() {
        val uid = sessionManager.getUid().ifBlank { userRepository.currentUid().orEmpty() }
        if (uid.isBlank()) return
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    userRepository.observeUser(uid)
                        .catch { e -> if (e !is FirebaseFirestoreException) throw e }
                        .collect { user ->
                            if (user != null) {
                                sessionManager.saveUserSession(user)
                                bindUserProfile(user)
                            }
                        }
                }
                launch {
                    groupRepository.observeMyGroups()
                        .flatMapLatest { groups ->
                            if (groups.isEmpty()) {
                                flowOf(groups to emptyList())
                            } else {
                                taskRepository.observeTasksForGroups(groups.map { it.id })
                                    .map { tasks -> groups to tasks }
                            }
                        }
                        .catch { e -> if (e !is FirebaseFirestoreException) throw e }
                        .collect { (groups, tasks) ->
                            activeGroupCount = groups.count { !it.isCompleted() }
                            val myCompletedTasks = tasks.filter {
                                it.assigneeId == uid && it.status == Task.STATUS_SELESAI
                            }
                            completedTasksCount = myCompletedTasks.size
                            completedProjectsCount = groups.count { it.isCompleted() }
                            val tasksWithDeadline = myCompletedTasks.filter {
                                it.subDeadlineTimestamp > 0L && it.completedAt > 0L
                            }
                            onTimePercentage = if (tasksWithDeadline.isEmpty()) {
                                0
                            } else {
                                tasksWithDeadline.count { it.completedAt <= it.subDeadlineTimestamp } *
                                    100 / tasksWithDeadline.size
                            }
                            renderProfile()
                        }
                }
            }
        }
    }

    fun bindUserProfile(user: User) {
        latestUser = user
        renderProfile()
    }

    private fun renderProfile() {
        val user = latestUser ?: return
        if (user.name.isBlank()) {
            binding.tvProfileInitials.text = "--"
            binding.tvProfileName.text = "Pengguna SyncTeam"
        } else {
            binding.tvProfileInitials.text = user.getInitials()
            binding.tvProfileName.text = user.name
        }
        binding.tvProfileNimInfo.text = if (user.nimNis.isNotBlank()) "NIM / NIS ${user.nimNis}" else "NIM / NIS belum diatur"
        binding.tvProfileInstitution.text = user.institution.ifBlank { "Asal Institusi" }
        binding.tvStatProjects.text = (completedProjectsCount ?: user.completedProjectsCount).toString()
        binding.tvStatTasksDone.text = (completedTasksCount ?: user.completedTasksCount).toString()
        binding.tvStatOnTime.text = "$onTimePercentage%"

        val isPro = subscriptionManager.hasProAccess(user)
        renderAvatar(user, isPro)

        binding.cardProStatus.visibility = View.VISIBLE
        binding.cardProStatus.setStrokeColor(
            ColorStateList.valueOf(
                ContextCompat.getColor(requireContext(), R.color.border_card)
            )
        )
        binding.cardProStatus.setStrokeWidth(1)
        binding.tvProStatusBadge.text = when (user.plan) {
            User.PLAN_TRIAL -> "Uji Coba Pro (7 Hari)"
            User.PLAN_PRO -> "SyncTeam Pro"
            else -> "Paket Gratis"
        }
        if (user.plan == User.PLAN_FREE) {
            binding.tvProStatusQuota.text =
                "${activeGroupCount.coerceAtMost(SubscriptionManager.MAX_FREE_ACTIVE_GROUPS)}/${SubscriptionManager.MAX_FREE_ACTIVE_GROUPS} Kelompok Aktif"
            binding.tvProStatusDescription.text = "Maks. 2 kelompok aktif & 3x pecah tugas AI per proyek."
            binding.btnUpgradePro.visibility = View.VISIBLE
            binding.btnLihatDetailPaket.visibility = View.GONE
        } else {
            val expiryText = subscriptionManager.formatExpiryDate(user.subscriptionExpiresAt)
            binding.tvProStatusQuota.text = "Aktif hingga $expiryText"
            binding.tvProStatusDescription.text = "Aktif hingga $expiryText"
            binding.btnUpgradePro.visibility = View.GONE
            binding.btnLihatDetailPaket.visibility = View.VISIBLE
        }

        binding.btnUpgradePro.setOnClickListener {
            BottomSheetUpgradePro.newInstance().show(parentFragmentManager, BottomSheetUpgradePro.TAG)
        }
        binding.btnLihatDetailPaket.setOnClickListener {
            BottomSheetUpgradePro.newInstance().show(parentFragmentManager, BottomSheetUpgradePro.TAG)
        }
    }

    /**
     * Foto profil (hasil decode Base64) atau inisial, dengan bingkai gradasi + lencana bintang
     * di sudut kanan bawah bila pengguna Pro; bingkai netral tanpa lencana bila Gratis.
     */
    private fun renderAvatar(user: User, isPro: Boolean) {
        val photo = ProfilePhotoCodec.decodeToCircularDrawable(resources, user.photoBase64)
        if (photo != null) {
            binding.ivProfilePhoto.setImageDrawable(photo)
            binding.ivProfilePhoto.visibility = View.VISIBLE
            binding.tvProfileInitials.visibility = View.GONE
        } else {
            binding.ivProfilePhoto.setImageDrawable(null)
            binding.ivProfilePhoto.visibility = View.GONE
            binding.tvProfileInitials.visibility = View.VISIBLE
        }

        binding.flProfileRing.setBackgroundResource(
            if (isPro) R.drawable.bg_avatar_ring_pro else R.drawable.bg_avatar_ring_neutral
        )
        binding.badgeProCorner.visibility = if (isPro) View.VISIBLE else View.GONE
    }

    private fun setupMenuInteractions() {
        binding.menuPortfolio.setOnClickListener {
            startActivity(Intent(requireContext(), ArsipProyekActivity::class.java))
        }

        binding.menuEditProfile.setOnClickListener { showEditProfileDialog() }
        binding.menuChangePassword.setOnClickListener { showUbahSandiDialog() }
        binding.menuNotificationSettings.setOnClickListener {
            startActivity(Intent(requireContext(), PengaturanNotifikasiActivity::class.java))
        }

        binding.btnLogout.setOnClickListener {
            // Hentikan semua listener sebelum sesi dihapus dan keluar dari Firebase.
            (activity as? MainActivity)?.stopNotifListener()
            sessionManager.clearCachedSession()
            runCatching { FirebaseAuth.getInstance().signOut() }
            val intent = Intent(requireContext(), LoginActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            startActivity(intent)
            requireActivity().finish()
        }
    }

    private fun showEditProfileDialog() {
        val current = latestUser ?: sessionManager.getCachedUser()
        DialogEditProfil.newInstance(current) { updated ->
            // Pertahankan data langganan & statistik; hanya timpa field profil yang diedit.
            val base = latestUser ?: current
            bindUserProfile(
                base.copy(
                    name = updated.name,
                    nimNis = updated.nimNis,
                    institution = updated.institution,
                    photoBase64 = updated.photoBase64 ?: base.photoBase64
                )
            )
        }.show(parentFragmentManager, DialogEditProfil.TAG)
    }

    private fun showUbahSandiDialog() {
        DialogUbahSandi.newInstance()
            .show(parentFragmentManager, DialogUbahSandi.TAG)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

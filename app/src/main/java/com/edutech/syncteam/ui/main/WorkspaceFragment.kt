package com.edutech.syncteam.ui.main

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.edutech.syncteam.R
import com.edutech.syncteam.data.model.Group
import com.edutech.syncteam.data.repository.GroupRepository
import com.edutech.syncteam.databinding.FragmentWorkspaceBinding
import com.edutech.syncteam.ui.dialog.BottomSheetAksiCepat
import com.edutech.syncteam.ui.dialog.BottomSheetPengaturanKelompok
import com.edutech.syncteam.ui.group.TambahTugasActivity
import com.edutech.syncteam.ui.group.TaskBoardActivity
import com.edutech.syncteam.ui.main.adapter.WorkspaceGroupAdapter
import com.edutech.syncteam.utils.SessionManager
import kotlinx.coroutines.launch

class WorkspaceFragment : Fragment() {

    private var _binding: FragmentWorkspaceBinding? = null
    private val binding get() = _binding!!

    private lateinit var sessionManager: SessionManager
    private lateinit var groupAdapter: WorkspaceGroupAdapter
    private val groupRepository = GroupRepository()

    private val allGroups = mutableListOf<Group>()
    private var showingCompleted = false
    private var searchQuery = ""

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentWorkspaceBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        sessionManager = SessionManager(requireContext())
        setupRecyclerView()
        setupTabsAndSearch()
        setupInteractions()
        observeGroups()
    }

    private fun setupRecyclerView() {
        groupAdapter = WorkspaceGroupAdapter(
            currentUserId = sessionManager.getUid(),
            onGroupClick = { group -> openGroup(group) },
            onGroupLongClick = { group ->
                BottomSheetPengaturanKelompok.newInstance(
                    groupId = group.id,
                    groupTitle = group.courseName.ifBlank { group.name },
                    groupSubtitle = group.getFormattedClassAndCourse(),
                    inviteCode = group.inviteCode,
                    deadlineTimestamp = group.deadlineTimestamp,
                    isLeader = group.isLeader(sessionManager.getUid())
                ).show(parentFragmentManager, BottomSheetPengaturanKelompok.TAG)
            },
            onEmptyActionClick = { group ->
                startActivity(Intent(requireContext(), TambahTugasActivity::class.java).apply {
                    putExtra(TambahTugasActivity.EXTRA_GROUP_ID, group.id)
                    putExtra(TambahTugasActivity.EXTRA_GROUP_NAME, group.courseName.ifBlank { group.name })
                })
            }
        )
        binding.rvWorkspaceGroups.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = groupAdapter
        }
    }

    private fun openGroup(group: Group) {
        startActivity(Intent(requireContext(), TaskBoardActivity::class.java).apply {
            putExtra(TaskBoardActivity.EXTRA_GROUP_ID, group.id)
            putExtra(TaskBoardActivity.EXTRA_GROUP_NAME, group.name)
            putExtra(TaskBoardActivity.EXTRA_COURSE_NAME, group.courseName)
            putExtra(TaskBoardActivity.EXTRA_CLASS_NAME, group.className)
            putExtra(TaskBoardActivity.EXTRA_INVITE_CODE, group.inviteCode)
            putExtra(TaskBoardActivity.EXTRA_LEADER_ID, group.leaderId)
        })
    }

    private fun setupTabsAndSearch() {
        binding.tabWorkspaceAktif.setOnClickListener {
            showingCompleted = false
            updateTabStyles()
            renderGroups()
        }
        binding.tabWorkspaceSelesai.setOnClickListener {
            showingCompleted = true
            updateTabStyles()
            renderGroups()
        }
        binding.btnSearchWorkspace.setOnClickListener {
            val isVisible = binding.layoutWorkspaceSearch.visibility == View.VISIBLE
            binding.layoutWorkspaceSearch.visibility = if (isVisible) View.GONE else View.VISIBLE
            if (isVisible) binding.etSearchWorkspace.text?.clear() else binding.etSearchWorkspace.requestFocus()
        }
        binding.etSearchWorkspace.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString()?.trim().orEmpty()
                renderGroups()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
    }

    private fun updateTabStyles() {
        val context = requireContext()
        if (!showingCompleted) {
            binding.tabWorkspaceAktif.setBackgroundResource(R.drawable.bg_button_primary)
            binding.tabWorkspaceAktif.setTextColor(ContextCompat.getColor(context, R.color.white))
            binding.tabWorkspaceSelesai.setBackgroundResource(R.drawable.bg_chip_unselected)
            binding.tabWorkspaceSelesai.setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
        } else {
            binding.tabWorkspaceAktif.setBackgroundResource(R.drawable.bg_chip_unselected)
            binding.tabWorkspaceAktif.setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            binding.tabWorkspaceSelesai.setBackgroundResource(R.drawable.bg_button_primary)
            binding.tabWorkspaceSelesai.setTextColor(ContextCompat.getColor(context, R.color.white))
        }
    }

    private fun setupInteractions() {
        binding.btnWorkspaceNotifications.setOnClickListener {
            startActivity(Intent(requireContext(), NotifikasiActivity::class.java))
        }
        binding.cardJoinOrCreateWorkspace.setOnClickListener {
            BottomSheetAksiCepat.newInstance().show(parentFragmentManager, BottomSheetAksiCepat.TAG)
        }
    }

    private fun observeGroups() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                groupRepository.observeMyGroups().collect { groups ->
                    allGroups.clear()
                    allGroups.addAll(groups)
                    renderGroups()
                }
            }
        }
    }

    private fun renderGroups() {
        val activeGroups = allGroups.filter { !it.isCompleted() }
        val completedGroups = allGroups.filter { it.isCompleted() }

        binding.tvWorkspaceSubtitle.text = "${activeGroups.size} Kelompok Aktif"
        binding.tabWorkspaceAktif.text = "Aktif (${activeGroups.size})"
        binding.tabWorkspaceSelesai.text = "Selesai (${completedGroups.size})"

        val baseList = if (showingCompleted) completedGroups else activeGroups
        val filtered = if (searchQuery.isBlank()) baseList else baseList.filter {
            it.name.contains(searchQuery, true) ||
                it.courseName.contains(searchQuery, true) ||
                it.inviteCode.contains(searchQuery, true)
        }

        groupAdapter.submitList(filtered)
        binding.rvWorkspaceGroups.visibility = if (filtered.isEmpty()) View.GONE else View.VISIBLE
        binding.layoutEmptyWorkspace.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE

        if (showingCompleted) {
            binding.tvEmptyWorkspaceTitle.text = "Belum ada proyek selesai"
            binding.tvEmptyWorkspaceSubtitle.text = "Kelompok yang ditandai selesai akan tersimpan sebagai arsip di sini."
        } else {
            binding.tvEmptyWorkspaceTitle.text = "Belum ada kelompok aktif"
            binding.tvEmptyWorkspaceSubtitle.text = "Buat workspace baru atau gabung dengan kode undangan dari ketua kelompok."
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

package com.edutech.syncteam.ui.main

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.edutech.syncteam.data.model.Group
import com.edutech.syncteam.data.repository.GroupRepository
import com.edutech.syncteam.databinding.ActivityArsipProyekBinding
import com.edutech.syncteam.ui.dialog.BottomSheetPengaturanKelompok
import com.edutech.syncteam.ui.group.TaskBoardActivity
import com.edutech.syncteam.ui.main.adapter.WorkspaceGroupAdapter
import com.edutech.syncteam.utils.SessionManager
import kotlinx.coroutines.launch

class ArsipProyekActivity : AppCompatActivity() {

    private lateinit var binding: ActivityArsipProyekBinding
    private lateinit var sessionManager: SessionManager
    private lateinit var archiveAdapter: WorkspaceGroupAdapter
    private val groupRepository = GroupRepository()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityArsipProyekBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sessionManager = SessionManager(this)
        binding.btnBackArsip.setOnClickListener { finish() }

        setupRecyclerView()
        observeArchivedGroups()
    }

    private fun setupRecyclerView() {
        archiveAdapter = WorkspaceGroupAdapter(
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
                ).show(supportFragmentManager, BottomSheetPengaturanKelompok.TAG)
            },
            onEmptyActionClick = { group -> openGroup(group) }
        )
        binding.rvArsipProyek.apply {
            layoutManager = LinearLayoutManager(this@ArsipProyekActivity)
            adapter = archiveAdapter
        }
    }

    private fun openGroup(group: Group) {
        startActivity(Intent(this, TaskBoardActivity::class.java).apply {
            putExtra(TaskBoardActivity.EXTRA_GROUP_ID, group.id)
            putExtra(TaskBoardActivity.EXTRA_GROUP_NAME, group.name)
            putExtra(TaskBoardActivity.EXTRA_COURSE_NAME, group.courseName)
            putExtra(TaskBoardActivity.EXTRA_CLASS_NAME, group.className)
            putExtra(TaskBoardActivity.EXTRA_INVITE_CODE, group.inviteCode)
            putExtra(TaskBoardActivity.EXTRA_LEADER_ID, group.leaderId)
        })
    }

    private fun observeArchivedGroups() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                groupRepository.observeMyGroups().collect { groups ->
                    submitArchivedGroups(groups.filter { it.isCompleted() })
                }
            }
        }
    }

    fun submitArchivedGroups(groups: List<Group>) {
        archiveAdapter.submitList(groups)
        binding.rvArsipProyek.visibility = if (groups.isEmpty()) View.GONE else View.VISIBLE
        binding.layoutEmptyArsip.visibility = if (groups.isEmpty()) View.VISIBLE else View.GONE
    }
}

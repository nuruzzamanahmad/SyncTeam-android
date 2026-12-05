package com.edutech.syncteam.ui.dialog

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.edutech.syncteam.data.model.Task
import com.edutech.syncteam.data.model.TaskWeight
import com.edutech.syncteam.data.repository.GroupRepository
import com.edutech.syncteam.data.repository.SwapRequestRepository
import com.edutech.syncteam.data.repository.TaskRepository
import com.edutech.syncteam.databinding.BottomSheetTukarTugasBinding
import com.edutech.syncteam.utils.FirebaseErrorMapper
import com.edutech.syncteam.utils.SessionManager
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.launch

class BottomSheetTukarTugas : BottomSheetDialogFragment() {

    private var _binding: BottomSheetTukarTugasBinding? = null
    private val binding get() = _binding!!

    private var candidateTasks: List<Task> = emptyList()

    private val groupRepository = GroupRepository()
    private val swapRepository = SwapRequestRepository()
    private val taskRepository = TaskRepository()
    private lateinit var sessionManager: SessionManager

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetTukarTugasBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        sessionManager = SessionManager(requireContext())

        val groupId = arguments?.getString(ARG_GROUP_ID).orEmpty()
        val groupName = arguments?.getString(ARG_GROUP_NAME).orEmpty()
        val myTaskId = arguments?.getString(ARG_MY_TASK_ID).orEmpty()
        val myTaskTitle = arguments?.getString(ARG_MY_TASK_TITLE).orEmpty()
        val taskPoints = arguments?.getInt(ARG_TASK_POINTS) ?: TaskWeight.SEDANG.points

        binding.tvSwapSubtitle.text =
            "Tukar \"${myTaskTitle.ifBlank { "tugasmu" }}\" (${TaskWeight.fromPoints(taskPoints).label}) dengan tugas teman yang setara"

        val swapAdapter = SwapTaskAdapter { targetTask -> proposeSwap(groupId, groupName, myTaskId, targetTask) }

        binding.rvSwapCandidates.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = swapAdapter
        }
        swapAdapter.submitList(candidateTasks)

        binding.rvSwapCandidates.visibility = if (candidateTasks.isEmpty()) View.GONE else View.VISIBLE
        binding.layoutEmptySwap.visibility = if (candidateTasks.isEmpty()) View.VISIBLE else View.GONE
        binding.btnCancelSwap.setOnClickListener { dismiss() }
    }

    private fun proposeSwap(
        groupId: String,
        groupName: String,
        myTaskId: String,
        targetTask: Task
    ) {
        if (groupId.isBlank()) {
            Toast.makeText(requireContext(), "ID kelompok tidak tersedia", Toast.LENGTH_SHORT).show()
            return
        }
        val me = sessionManager.getCachedUser()
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val myTask = taskRepository.getTask(myTaskId)
                    ?: error("Tugas kamu tidak ditemukan")
                val group = groupRepository.getGroup(groupId)
                    ?: error("Kelompok tidak ditemukan")
                val targetMember = group.memberDetails[targetTask.assigneeId]
                    ?: error("Anggota target tidak ditemukan")
                swapRepository.createSwapRequest(
                    groupId = groupId,
                    groupName = groupName.ifBlank { group.courseName.ifBlank { group.name } },
                    requesterName = me.name.ifBlank { "Anggota" },
                    myTask = myTask,
                    targetUser = targetMember,
                    targetTask = targetTask
                )
                Toast.makeText(
                    requireContext(),
                    "Penawaran tukar dikirim ke ${targetMember.name}",
                    Toast.LENGTH_SHORT
                ).show()
                dismiss()
            } catch (e: Exception) {
                Toast.makeText(requireContext(), FirebaseErrorMapper.message(e, "Gagal mengirim penawaran tukar"), Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "BottomSheetTukarTugas"
        private const val ARG_GROUP_ID = "arg_group_id"
        private const val ARG_GROUP_NAME = "arg_group_name"
        private const val ARG_MY_TASK_ID = "arg_my_task_id"
        private const val ARG_MY_TASK_TITLE = "arg_my_task_title"
        private const val ARG_TASK_POINTS = "arg_task_points"

        fun newInstance(
            groupId: String,
            groupName: String,
            myTaskId: String,
            myTaskTitle: String,
            taskPoints: Int,
            candidates: List<Task>
        ): BottomSheetTukarTugas = BottomSheetTukarTugas().apply {
            this.candidateTasks = candidates
            arguments = Bundle().apply {
                putString(ARG_GROUP_ID, groupId)
                putString(ARG_GROUP_NAME, groupName)
                putString(ARG_MY_TASK_ID, myTaskId)
                putString(ARG_MY_TASK_TITLE, myTaskTitle)
                putInt(ARG_TASK_POINTS, taskPoints)
            }
        }
    }
}

package com.edutech.syncteam.ui.group.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.edutech.syncteam.R
import com.edutech.syncteam.data.model.Task
import com.edutech.syncteam.databinding.ItemTaskBoardBinding
import com.edutech.syncteam.utils.TaskBadgeStyler
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class TaskBoardAdapter(
    private val currentUserId: String,
    private val onClaimClick: (Task) -> Unit,
    private val onSubmitProofClick: (Task) -> Unit,
    private val onSwapClick: (Task) -> Unit,
    private val onCheckProofClick: (Task) -> Unit,
    private val onTakeoverClick: (Task) -> Unit,
    private val onSplitWithAiClick: (Task) -> Unit
) : RecyclerView.Adapter<TaskBoardAdapter.TaskBoardViewHolder>() {

    private val items = mutableListOf<Task>()
    private var userHasClaimedLightTask: Boolean = false
    private var isLeader: Boolean = false

    fun submitList(newItems: List<Task>, hasClaimedLightTask: Boolean, isGroupLeader: Boolean) {
        items.clear()
        items.addAll(newItems)
        userHasClaimedLightTask = hasClaimedLightTask
        isLeader = isGroupLeader
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TaskBoardViewHolder {
        val binding = ItemTaskBoardBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return TaskBoardViewHolder(binding)
    }

    override fun onBindViewHolder(holder: TaskBoardViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class TaskBoardViewHolder(
        private val binding: ItemTaskBoardBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(task: Task) {
            val context = binding.root.context
            val nowMillis = System.currentTimeMillis()
            val isLocked = task.isLockedForUser(userHasClaimedLightTask)
            val isOverdueTakeover = task.canBeTakenOverBy(currentUserId, nowMillis)
            val isMine = task.isAssignedTo(currentUserId)

            binding.tvTaskTitle.text = task.title
            TaskBadgeStyler.styleWeight(binding.tvTaskWeightBadge, task.getTaskWeight())
            binding.tvTaskDeadline.text = formatDeadline(task.subDeadlineTimestamp)
            binding.tvTaskDeadline.setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            binding.cardTaskBoardItem.setBackgroundResource(R.drawable.bg_card_surface)
            binding.btnTaskSecondary.visibility = View.GONE
            binding.btnTaskSecondary.text = "Tukar"
            binding.btnTaskSecondary.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_swap, 0, 0, 0)
            binding.btnTaskSecondary.compoundDrawablePadding = 6
            binding.btnTaskSecondary.setBackgroundResource(R.drawable.bg_button_outlined)
            binding.btnTaskSecondary.setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            binding.btnTaskPrimary.setCompoundDrawablesWithIntrinsicBounds(0, 0, 0, 0)
            binding.btnTaskPrimary.isEnabled = true

            // Ketua bisa memecah tugas yang masih tersedia menjadi sub-tugas dengan AI.
            if (isLeader && task.status == Task.STATUS_TERSEDIA) {
                binding.btnTaskSecondary.visibility = View.VISIBLE
                binding.btnTaskSecondary.text = "Pecah dengan AI"
                binding.btnTaskSecondary.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_sparkle, 0, 0, 0)
                binding.btnTaskSecondary.setTextColor(ContextCompat.getColor(context, R.color.indigo_primary))
                binding.btnTaskSecondary.setOnClickListener { onSplitWithAiClick(task) }
            }

            when {
                isOverdueTakeover -> {
                    binding.cardTaskBoardItem.setBackgroundResource(R.drawable.bg_card_danger_soft)
                    TaskBadgeStyler.styleStatus(
                        binding.tvTaskStatusBadge,
                        "TERLAMBAT",
                        TaskBadgeStyler.StatusStyle.RED
                    )
                    binding.tvTaskDeadline.text = "Lewat batas waktu"
                    binding.tvTaskDeadline.setTextColor(ContextCompat.getColor(context, R.color.status_danger))

                    binding.tvTaskAssigneeAvatar.visibility = View.VISIBLE
                    binding.tvTaskAssigneeAvatar.text = extractInitials(task.assigneeName)
                    binding.tvTaskAssigneeInfo.text = "${task.assigneeName} · Terbengkalai"

                    binding.btnTaskPrimary.text = "Ambil Alih +${task.points}p"
                    binding.btnTaskPrimary.setBackgroundResource(R.drawable.bg_button_danger_solid)
                    binding.btnTaskPrimary.setTextColor(ContextCompat.getColor(context, R.color.white))
                    binding.btnTaskPrimary.setOnClickListener { onTakeoverClick(task) }
                }
                isLocked -> {
                    TaskBadgeStyler.styleStatus(
                        binding.tvTaskStatusBadge,
                        "TERKUNCI",
                        TaskBadgeStyler.StatusStyle.GRAY
                    )

                    binding.tvTaskAssigneeAvatar.visibility = View.GONE
                    binding.tvTaskAssigneeInfo.text = "Kuota ringanmu penuh"

                    binding.btnTaskPrimary.text = "Ambil Sedang/Berat"
                    binding.btnTaskPrimary.setBackgroundResource(R.drawable.bg_button_outlined)
                    binding.btnTaskPrimary.setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                    binding.btnTaskPrimary.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_lock, 0, 0, 0)
                    binding.btnTaskPrimary.compoundDrawablePadding = 6
                    binding.btnTaskPrimary.isEnabled = false
                }
                task.status == Task.STATUS_TERSEDIA -> {
                    TaskBadgeStyler.styleStatus(
                        binding.tvTaskStatusBadge,
                        "TERSEDIA",
                        TaskBadgeStyler.StatusStyle.INDIGO
                    )

                    binding.tvTaskAssigneeAvatar.visibility = View.GONE
                    binding.tvTaskAssigneeInfo.text = "Belum diklaim"

                    binding.btnTaskPrimary.text = "Klaim Tugas"
                    binding.btnTaskPrimary.setBackgroundResource(R.drawable.bg_button_primary)
                    binding.btnTaskPrimary.setTextColor(ContextCompat.getColor(context, R.color.white))
                    binding.btnTaskPrimary.setOnClickListener { onClaimClick(task) }
                }
                task.status == Task.STATUS_BUTUH_REVIEW -> {
                    TaskBadgeStyler.styleStatus(
                        binding.tvTaskStatusBadge,
                        "BUTUH REVIEW",
                        TaskBadgeStyler.StatusStyle.AMBER
                    )

                    binding.tvTaskAssigneeAvatar.visibility = View.VISIBLE
                    binding.tvTaskAssigneeAvatar.text = extractInitials(task.assigneeName)
                    binding.tvTaskAssigneeInfo.text = if (isMine) {
                        "Menunggu tinjauan teman"
                    } else {
                        "${task.assigneeName} · Bukti siap dicek"
                    }

                    if (isMine) {
                        binding.btnTaskPrimary.text = "Menunggu ACC"
                        binding.btnTaskPrimary.setBackgroundResource(R.drawable.bg_button_outlined)
                        binding.btnTaskPrimary.setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                        binding.btnTaskPrimary.isEnabled = false
                    } else {
                        binding.btnTaskPrimary.text = "Cek Bukti"
                        binding.btnTaskPrimary.setBackgroundResource(R.drawable.bg_button_secondary)
                        binding.btnTaskPrimary.setTextColor(ContextCompat.getColor(context, R.color.indigo_primary))
                        binding.btnTaskPrimary.setOnClickListener { onCheckProofClick(task) }
                    }
                }
                task.status == Task.STATUS_SELESAI -> {
                    TaskBadgeStyler.styleStatus(
                        binding.tvTaskStatusBadge,
                        "SELESAI",
                        TaskBadgeStyler.StatusStyle.SUCCESS
                    )

                    binding.tvTaskAssigneeAvatar.visibility = View.VISIBLE
                    binding.tvTaskAssigneeAvatar.text = extractInitials(task.assigneeName)
                    binding.tvTaskAssigneeInfo.text = "${task.assigneeName} · Telah ACC"

                    binding.btnTaskPrimary.text = "Selesai"
                    binding.btnTaskPrimary.setBackgroundResource(R.drawable.bg_badge_success)
                    binding.btnTaskPrimary.setTextColor(ContextCompat.getColor(context, R.color.status_success))
                    binding.btnTaskPrimary.isEnabled = false
                }
                isMine -> {
                    val isRevision = task.status == Task.STATUS_PERLU_REVISI
                    TaskBadgeStyler.styleStatus(
                        binding.tvTaskStatusBadge,
                        if (isRevision) "PERLU REVISI" else "TUGASMU",
                        if (isRevision) TaskBadgeStyler.StatusStyle.RED else TaskBadgeStyler.StatusStyle.TEAL
                    )

                    binding.tvTaskAssigneeAvatar.visibility = View.VISIBLE
                    binding.tvTaskAssigneeAvatar.text = extractInitials(task.assigneeName)
                    binding.tvTaskAssigneeInfo.text = if (isRevision) "Perlu revisi" else "Tugasmu"

                    binding.btnTaskSecondary.visibility = View.VISIBLE
                    binding.btnTaskSecondary.setOnClickListener { onSwapClick(task) }

                    binding.btnTaskPrimary.text = "Kirim Bukti"
                    binding.btnTaskPrimary.setBackgroundResource(R.drawable.bg_button_primary)
                    binding.btnTaskPrimary.setTextColor(ContextCompat.getColor(context, R.color.white))
                    binding.btnTaskPrimary.setOnClickListener { onSubmitProofClick(task) }
                }
                else -> {
                    TaskBadgeStyler.styleStatus(
                        binding.tvTaskStatusBadge,
                        "DIKERJAKAN",
                        TaskBadgeStyler.StatusStyle.INFO
                    )

                    binding.tvTaskAssigneeAvatar.visibility = View.VISIBLE
                    binding.tvTaskAssigneeAvatar.text = extractInitials(task.assigneeName)
                    binding.tvTaskAssigneeInfo.text = "${task.assigneeName} · Dikerjakan"

                    binding.btnTaskPrimary.text = "Dikerjakan"
                    binding.btnTaskPrimary.setBackgroundResource(R.drawable.bg_button_outlined)
                    binding.btnTaskPrimary.setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                    binding.btnTaskPrimary.isEnabled = false
                }
            }
        }

        private fun formatDeadline(timestamp: Long): String {
            if (timestamp <= 0L) return "Tanpa tenggat"
            return SimpleDateFormat("dd MMM, HH:mm", Locale("id", "ID")).format(Date(timestamp))
        }

        private fun extractInitials(name: String): String {
            val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            return when {
                parts.isEmpty() -> "--"
                parts.size == 1 -> parts[0].take(2).uppercase()
                else -> "${parts.first().first()}${parts.last().first()}".uppercase()
            }
        }
    }
}

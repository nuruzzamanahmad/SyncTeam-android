package com.edutech.syncteam.ui.main.adapter

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.edutech.syncteam.R
import com.edutech.syncteam.data.model.Task
import com.edutech.syncteam.databinding.ItemQueueTaskBinding
import com.edutech.syncteam.utils.TaskBadgeStyler
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class QueueTaskAdapter(
    private val currentUserId: String,
    private val onTaskActionClick: (Task) -> Unit,
    private val onTaskCardClick: (Task) -> Unit
) : RecyclerView.Adapter<QueueTaskAdapter.QueueViewHolder>() {

    private val items = mutableListOf<Task>()

    fun submitList(newItems: List<Task>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): QueueViewHolder {
        val binding = ItemQueueTaskBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return QueueViewHolder(binding)
    }

    override fun onBindViewHolder(holder: QueueViewHolder, position: Int) {
        holder.bind(items[position], isLast = position == items.lastIndex)
    }

    override fun getItemCount(): Int = items.size

    inner class QueueViewHolder(
        private val binding: ItemQueueTaskBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(task: Task, isLast: Boolean) {
            val context = binding.root.context
            val nowMillis = System.currentTimeMillis()
            val isTakeover = task.canBeTakenOverBy(currentUserId, nowMillis)
            val isReview = task.canBeReviewedBy(currentUserId)

            binding.timelineLine.visibility = if (isLast) View.INVISIBLE else View.VISIBLE
            binding.tvQueueTaskTitle.text = task.title
            binding.btnQueueAction.visibility = View.VISIBLE
            TaskBadgeStyler.styleWeight(binding.tvQueueWeightBadge, task.getTaskWeight())

            val timeText = formatDeadline(task.subDeadlineTimestamp)
            val metaPrefix = when {
                isTakeover -> "Lewat batas waktu"
                isReview -> "Menunggu ACC"
                else -> timeText
            }
            binding.tvQueueMetaHeader.text = if (task.groupName.isNotBlank()) {
                "$metaPrefix • ${task.groupName}"
            } else {
                metaPrefix
            }

            when {
                isTakeover -> {
                    binding.timelineDot.backgroundTintList =
                        ColorStateList.valueOf(ContextCompat.getColor(context, R.color.status_danger))
                    binding.tvQueueMetaHeader.setTextColor(ContextCompat.getColor(context, R.color.status_danger))
                    binding.cardQueueTask.setBackgroundResource(R.drawable.bg_card_danger_soft)

                    val ownerLabel = if (task.assigneeName.isNotBlank()) " • MILIK ${task.assigneeName.uppercase()}" else ""
                    TaskBadgeStyler.styleStatus(
                        binding.tvQueueStatusBadge,
                        "SIAP DIAMBIL ALIH$ownerLabel",
                        TaskBadgeStyler.StatusStyle.RED
                    )

                    binding.btnQueueAction.text = "Ambil Alih +${task.points}p"
                    binding.btnQueueAction.setBackgroundResource(R.drawable.bg_button_danger)
                    binding.btnQueueAction.setTextColor(ContextCompat.getColor(context, R.color.status_danger))
                }
                isReview -> {
                    binding.timelineDot.backgroundTintList =
                        ColorStateList.valueOf(ContextCompat.getColor(context, R.color.status_warning))
                    binding.tvQueueMetaHeader.setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                    binding.cardQueueTask.setBackgroundResource(R.drawable.bg_card_surface)

                    val senderLabel = if (task.assigneeName.isNotBlank()) " • DARI ${task.assigneeName.uppercase()}" else ""
                    TaskBadgeStyler.styleStatus(
                        binding.tvQueueStatusBadge,
                        "BUTUH REVIEW$senderLabel",
                        TaskBadgeStyler.StatusStyle.AMBER
                    )

                    binding.btnQueueAction.text = "Cek Bukti"
                    binding.btnQueueAction.setBackgroundResource(R.drawable.bg_button_secondary)
                    binding.btnQueueAction.setTextColor(ContextCompat.getColor(context, R.color.indigo_primary))
                }
                else -> {
                    binding.timelineDot.backgroundTintList =
                        ColorStateList.valueOf(ContextCompat.getColor(context, R.color.indigo_primary))
                    binding.tvQueueMetaHeader.setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                    binding.cardQueueTask.setBackgroundResource(R.drawable.bg_card_surface)

                    val isMineActive = task.assigneeId == currentUserId &&
                        (task.status == Task.STATUS_DIKERJAKAN || task.status == Task.STATUS_PERLU_REVISI)
                    when {
                        task.status == Task.STATUS_TERSEDIA -> {
                            TaskBadgeStyler.styleStatus(
                                binding.tvQueueStatusBadge,
                                "TERSEDIA",
                                TaskBadgeStyler.StatusStyle.INDIGO
                            )
                            binding.btnQueueAction.text = "Ambil Tugas"
                            binding.btnQueueAction.setBackgroundResource(R.drawable.bg_button_primary)
                            binding.btnQueueAction.setTextColor(ContextCompat.getColor(context, R.color.white))
                        }
                        isMineActive -> {
                            val isRevision = task.status == Task.STATUS_PERLU_REVISI
                            TaskBadgeStyler.styleStatus(
                                binding.tvQueueStatusBadge,
                                if (isRevision) "PERLU REVISI" else "TUGASMU",
                                if (isRevision) TaskBadgeStyler.StatusStyle.RED else TaskBadgeStyler.StatusStyle.TEAL
                            )
                            binding.btnQueueAction.text = "Kirim Bukti"
                            binding.btnQueueAction.setBackgroundResource(R.drawable.bg_button_primary)
                            binding.btnQueueAction.setTextColor(ContextCompat.getColor(context, R.color.white))
                        }
                        task.status == Task.STATUS_SELESAI -> {
                            TaskBadgeStyler.styleStatus(
                                binding.tvQueueStatusBadge,
                                "SELESAI",
                                TaskBadgeStyler.StatusStyle.SUCCESS
                            )
                            binding.btnQueueAction.visibility = View.GONE
                        }
                        else -> {
                            val ownerLabel = if (task.assigneeName.isNotBlank()) {
                                " • ${task.assigneeName.uppercase()}"
                            } else {
                                ""
                            }
                            TaskBadgeStyler.styleStatus(
                                binding.tvQueueStatusBadge,
                                "DIKERJAKAN$ownerLabel",
                                TaskBadgeStyler.StatusStyle.GRAY
                            )
                            // Bukan tugas pengguna aktif dan belum bisa diambil alih.
                            binding.btnQueueAction.visibility = View.GONE
                        }
                    }
                }
            }

            binding.btnQueueAction.setOnClickListener { onTaskActionClick(task) }
            binding.cardQueueTask.setOnClickListener { onTaskCardClick(task) }
        }

        private fun formatDeadline(timestamp: Long): String {
            if (timestamp <= 0L) return "Belum ada tenggat"
            val formatter = SimpleDateFormat("dd MMM, HH:mm", Locale("id", "ID"))
            return formatter.format(Date(timestamp))
        }
    }
}

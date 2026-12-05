package com.edutech.syncteam.ui.group.adapter

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.edutech.syncteam.R
import com.edutech.syncteam.data.model.TaskDraft
import com.edutech.syncteam.data.model.TaskWeight
import com.edutech.syncteam.databinding.ItemTaskDraftBinding
import com.edutech.syncteam.utils.TaskBadgeStyler
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class TaskDraftAdapter(
    private val onEditDraft: (TaskDraft) -> Unit,
    private val onDeleteDraft: (TaskDraft) -> Unit
) : RecyclerView.Adapter<TaskDraftAdapter.DraftViewHolder>() {

    private val items = mutableListOf<TaskDraft>()

    fun submitList(newItems: List<TaskDraft>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DraftViewHolder {
        val binding = ItemTaskDraftBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return DraftViewHolder(binding)
    }

    override fun onBindViewHolder(holder: DraftViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class DraftViewHolder(
        private val binding: ItemTaskDraftBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(draft: TaskDraft) {
            val context = binding.root.context
            val weight = draft.getTaskWeight()

            binding.tvDraftTitle.text = draft.title
            TaskBadgeStyler.styleWeight(binding.tvDraftWeightLabel, weight)
            binding.tvDraftDeadline.text = if (draft.subDeadlineTimestamp > 0L) {
                SimpleDateFormat("EEE, dd MMM · HH:mm", Locale("id", "ID"))
                    .format(Date(draft.subDeadlineTimestamp))
            } else {
                "Atur tenggat"
            }

            val tintColor = when (weight) {
                TaskWeight.BERAT -> R.color.badge_weight_heavy_text
                TaskWeight.SEDANG -> R.color.badge_weight_medium_text
                TaskWeight.RINGAN -> R.color.badge_weight_light_text
            }
            binding.ivDraftLock.imageTintList = ColorStateList.valueOf(
                ContextCompat.getColor(context, tintColor)
            )

            binding.btnEditDraft.setOnClickListener { onEditDraft(draft) }
            binding.btnDeleteDraft.setOnClickListener { onDeleteDraft(draft) }
        }
    }
}

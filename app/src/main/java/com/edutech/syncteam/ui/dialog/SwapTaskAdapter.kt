package com.edutech.syncteam.ui.dialog

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.edutech.syncteam.data.model.Task
import com.edutech.syncteam.databinding.ItemSwapTaskBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SwapTaskAdapter(
    private val onProposeSwap: (Task) -> Unit
) : RecyclerView.Adapter<SwapTaskAdapter.SwapViewHolder>() {

    private val items = mutableListOf<Task>()

    fun submitList(newItems: List<Task>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SwapViewHolder {
        val binding = ItemSwapTaskBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return SwapViewHolder(binding)
    }

    override fun onBindViewHolder(holder: SwapViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class SwapViewHolder(
        private val binding: ItemSwapTaskBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(task: Task) {
            binding.tvSwapCandidateWeight.text = task.getTaskWeight().badgeLabel
            binding.tvSwapCandidateDeadline.text = if (task.subDeadlineTimestamp > 0L) {
                "Maks. ${SimpleDateFormat("EEE, dd MMM", Locale("id", "ID")).format(Date(task.subDeadlineTimestamp))}"
            } else {
                "Tanpa tenggat"
            }
            binding.tvSwapCandidateTitle.text = task.title
            binding.tvSwapCandidateAvatar.text = extractInitials(task.assigneeName)
            binding.tvSwapCandidateOwner.text = "${task.assigneeName} · Sedang Dikerjakan"
            binding.btnProposeSwap.setOnClickListener { onProposeSwap(task) }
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

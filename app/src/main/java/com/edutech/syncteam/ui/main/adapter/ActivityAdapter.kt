package com.edutech.syncteam.ui.main.adapter

import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.edutech.syncteam.R
import com.edutech.syncteam.data.model.ActivityLog
import com.edutech.syncteam.databinding.ItemActivityBinding

class ActivityAdapter(
    private val onPrimaryAction: (ActivityLog) -> Unit,
    private val onSecondaryAction: (ActivityLog) -> Unit
) : RecyclerView.Adapter<ActivityAdapter.ActivityViewHolder>() {

    private val items = mutableListOf<ActivityLog>()

    fun submitList(newItems: List<ActivityLog>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ActivityViewHolder {
        val binding = ItemActivityBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return ActivityViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ActivityViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class ActivityViewHolder(
        private val binding: ItemActivityBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: ActivityLog) {
            val context = binding.root.context

            binding.tvActivityAvatar.text = extractInitials(item.actorName)
            binding.tvActivityTitle.text = item.title
            binding.tvActivityDetail.text = item.message
            binding.tvActivityGroupMeta.text = item.groupName
            binding.tvActivityTime.text = formatRelativeTime(item.createdAt)

            if (item.type == ActivityLog.TYPE_TUGAS_TAKEOVER && item.isPendingAction()) {
                binding.layoutActivityRoot.setBackgroundColor(
                    ContextCompat.getColor(context, R.color.status_danger_soft)
                )
                binding.tvActivityTime.setTextColor(ContextCompat.getColor(context, R.color.status_danger))
            } else {
                binding.layoutActivityRoot.setBackgroundColor(
                    ContextCompat.getColor(context, R.color.surface_card)
                )
                binding.tvActivityTime.setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            }

            if (!item.isPendingAction()) {
                binding.layoutActivityActions.visibility = View.GONE
            } else {
                binding.layoutActivityActions.visibility = View.VISIBLE
                when (item.type) {
                    ActivityLog.TYPE_BUKTI_DIKIRIM -> {
                        binding.btnActivitySecondary.visibility = View.GONE
                        binding.btnActivityPrimary.text = "Cek Bukti"
                        binding.btnActivityPrimary.setBackgroundResource(R.drawable.bg_button_primary)
                        binding.btnActivityPrimary.setTextColor(ContextCompat.getColor(context, R.color.white))
                    }
                    ActivityLog.TYPE_TUKAR_TUGAS -> {
                        binding.btnActivitySecondary.visibility = View.VISIBLE
                        binding.btnActivitySecondary.text = "Tolak"
                        binding.btnActivityPrimary.text = "Terima"
                        binding.btnActivityPrimary.setBackgroundResource(R.drawable.bg_button_primary)
                        binding.btnActivityPrimary.setTextColor(ContextCompat.getColor(context, R.color.white))
                    }
                    ActivityLog.TYPE_TUGAS_TAKEOVER -> {
                        binding.btnActivitySecondary.visibility = View.GONE
                        binding.btnActivityPrimary.text = "Ambil Alih"
                        binding.btnActivityPrimary.setBackgroundResource(R.drawable.bg_button_danger)
                        binding.btnActivityPrimary.setTextColor(ContextCompat.getColor(context, R.color.status_danger))
                    }
                    else -> {
                        binding.layoutActivityActions.visibility = View.GONE
                    }
                }
            }

            binding.btnActivityPrimary.setOnClickListener { onPrimaryAction(item) }
            binding.btnActivitySecondary.setOnClickListener { onSecondaryAction(item) }
        }

        private fun extractInitials(name: String): String {
            val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            return when {
                parts.isEmpty() -> "ST"
                parts.size == 1 -> parts[0].take(2).uppercase()
                else -> "${parts.first().first()}${parts.last().first()}".uppercase()
            }
        }

        private fun formatRelativeTime(createdAt: Long): String {
            if (createdAt <= 0L) return ""
            return DateUtils.getRelativeTimeSpanString(
                createdAt,
                System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS,
                DateUtils.FORMAT_ABBREV_RELATIVE
            ).toString()
        }
    }
}

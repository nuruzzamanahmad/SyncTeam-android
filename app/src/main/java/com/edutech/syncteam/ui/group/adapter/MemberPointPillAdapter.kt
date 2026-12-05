package com.edutech.syncteam.ui.group.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.edutech.syncteam.R
import com.edutech.syncteam.data.model.MemberSummary
import com.edutech.syncteam.databinding.ItemMemberPointPillBinding

class MemberPointPillAdapter : RecyclerView.Adapter<MemberPointPillAdapter.MemberPillViewHolder>() {

    private val items = mutableListOf<MemberSummary>()
    private var minTargetPoints: Int = 0
    private var proMemberIds: Set<String> = emptySet()

    fun submitList(members: List<MemberSummary>, targetPointsPerMember: Int, proMemberIds: Set<String> = emptySet()) {
        items.clear()
        items.addAll(members)
        minTargetPoints = targetPointsPerMember
        this.proMemberIds = proMemberIds
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MemberPillViewHolder {
        val binding = ItemMemberPointPillBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return MemberPillViewHolder(binding)
    }

    override fun onBindViewHolder(holder: MemberPillViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class MemberPillViewHolder(
        private val binding: ItemMemberPointPillBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(member: MemberSummary) {
            val context = binding.root.context
            binding.tvMemberPillInitial.text = extractInitials(member.name)
            binding.tvMemberPillPoints.text = "${member.earnedPoints}p"

            binding.tvMemberPillProBadge.visibility =
                if (member.uid in proMemberIds) View.VISIBLE else View.GONE

            when {
                minTargetPoints > 0 && member.earnedPoints >= minTargetPoints -> {
                    binding.pillMemberContainer.setBackgroundResource(R.drawable.bg_pill_member_green)
                    binding.tvMemberPillInitial.setTextColor(ContextCompat.getColor(context, R.color.status_success))
                    binding.tvMemberPillPoints.setTextColor(ContextCompat.getColor(context, R.color.status_success))
                }
                member.earnedPoints > 0 -> {
                    binding.pillMemberContainer.setBackgroundResource(R.drawable.bg_pill_member_amber)
                    binding.tvMemberPillInitial.setTextColor(ContextCompat.getColor(context, R.color.status_warning))
                    binding.tvMemberPillPoints.setTextColor(ContextCompat.getColor(context, R.color.status_warning))
                }
                else -> {
                    binding.pillMemberContainer.setBackgroundResource(R.drawable.bg_pill_member_red)
                    binding.tvMemberPillInitial.setTextColor(ContextCompat.getColor(context, R.color.status_danger))
                    binding.tvMemberPillPoints.setTextColor(ContextCompat.getColor(context, R.color.status_danger))
                }
            }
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

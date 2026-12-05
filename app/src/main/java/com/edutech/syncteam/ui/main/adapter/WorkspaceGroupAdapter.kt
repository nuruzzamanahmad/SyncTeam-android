package com.edutech.syncteam.ui.main.adapter

import android.content.Context
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.edutech.syncteam.R
import com.edutech.syncteam.data.model.Group
import com.edutech.syncteam.databinding.ItemWorkspaceGroupBinding

class WorkspaceGroupAdapter(
    private val currentUserId: String,
    private val onGroupClick: (Group) -> Unit,
    private val onGroupLongClick: (Group) -> Unit,
    private val onEmptyActionClick: (Group) -> Unit
) : RecyclerView.Adapter<WorkspaceGroupAdapter.GroupViewHolder>() {

    private val items = mutableListOf<Group>()

    fun submitList(newItems: List<Group>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): GroupViewHolder {
        val binding = ItemWorkspaceGroupBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return GroupViewHolder(binding)
    }

    override fun onBindViewHolder(holder: GroupViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class GroupViewHolder(
        private val binding: ItemWorkspaceGroupBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(group: Group) {
            val context = binding.root.context
            val progress = group.getProgressPercentage()
            val isLeader = group.isLeader(currentUserId)

            val courseBadge = if (group.className.isNotBlank()) {
                "${group.inviteCode} • ${Group.normalizeClassName(group.className)}"
            } else {
                group.inviteCode.ifBlank { "KELOMPOK" }
            }
            binding.tvGroupCodeBadge.text = courseBadge

            if (isLeader) {
                binding.tvGroupRoleBadge.text = "Ketua"
                binding.tvGroupRoleBadge.setBackgroundResource(R.drawable.bg_badge_warning)
                binding.tvGroupRoleBadge.setTextColor(ContextCompat.getColor(context, R.color.status_warning))
            } else {
                binding.tvGroupRoleBadge.text = "Anggota"
                binding.tvGroupRoleBadge.setBackgroundResource(R.drawable.bg_badge_locked)
                binding.tvGroupRoleBadge.setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            }

            binding.tvGroupTitle.text = group.courseName.ifBlank { group.name }
            binding.tvGroupSubtitle.text = if (group.totalPoints <= 0) {
                "${group.name} • Belum ada jobdesk"
            } else {
                group.name
            }

            binding.progressGroupRing.progress = progress
            binding.tvGroupProgressPercent.text = "$progress%"

            renderMemberAvatars(context, group)

            if (group.totalPoints <= 0) {
                binding.tvGroupPointStatus.visibility = View.GONE
                binding.btnGroupEmptyAction.visibility = View.VISIBLE
                binding.btnGroupEmptyAction.setOnClickListener { onEmptyActionClick(group) }
            } else {
                binding.btnGroupEmptyAction.visibility = View.GONE
                binding.tvGroupPointStatus.visibility = View.VISIBLE
                val earned = group.getMemberPoints(currentUserId)
                val target = group.getMinPointsPerMember()
                binding.tvGroupPointStatus.text = "Porsimu: $earned/${target}p"
            }

            binding.root.setOnClickListener { onGroupClick(group) }
            binding.root.setOnLongClickListener {
                onGroupLongClick(group)
                true
            }
        }

        private fun renderMemberAvatars(context: Context, group: Group) {
            binding.layoutGroupMembers.removeAllViews()
            val sizePx = (28 * context.resources.displayMetrics.density).toInt()
            val overlapPx = (-6 * context.resources.displayMetrics.density).toInt()

            val members = group.memberDetails.values.take(4)
            if (members.isEmpty()) {
                val badge = createInitialCircle(context, "--", sizePx, 0)
                binding.layoutGroupMembers.addView(badge)
                return
            }

            members.forEachIndexed { index, member ->
                val initials = member.name.trim()
                    .split(Regex("\\s+"))
                    .filter { it.isNotEmpty() }
                    .let { parts ->
                        when {
                            parts.isEmpty() -> "--"
                            parts.size == 1 -> parts[0].take(2).uppercase()
                            else -> "${parts.first().first()}${parts.last().first()}".uppercase()
                        }
                    }
                val marginStart = if (index == 0) 0 else overlapPx
                binding.layoutGroupMembers.addView(createInitialCircle(context, initials, sizePx, marginStart))
            }
        }

        private fun createInitialCircle(
            context: Context,
            initials: String,
            sizePx: Int,
            marginStartPx: Int
        ): TextView {
            return TextView(context).apply {
                layoutParams = LinearLayout.LayoutParams(sizePx, sizePx).apply {
                    marginStart = marginStartPx
                }
                setBackgroundResource(R.drawable.bg_avatar_circle)
                gravity = Gravity.CENTER
                text = initials
                textSize = 10f
                setTextColor(ContextCompat.getColor(context, R.color.indigo_primary))
                paint.isFakeBoldText = true
            }
        }
    }
}

package com.edutech.syncteam.ui.main.adapter

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.edutech.syncteam.R
import com.edutech.syncteam.databinding.ItemCalendarDayBinding

data class CalendarDayItem(
    val dayName: String,
    val dayNumber: String,
    val timestampMillis: Long,
    val isSelected: Boolean = false,
    val dotColors: List<Int> = emptyList()
)

class CalendarDayAdapter(
    private val onDaySelected: (CalendarDayItem) -> Unit
) : RecyclerView.Adapter<CalendarDayAdapter.DayViewHolder>() {

    private val items = mutableListOf<CalendarDayItem>()

    fun submitList(newItems: List<CalendarDayItem>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DayViewHolder {
        val binding = ItemCalendarDayBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return DayViewHolder(binding)
    }

    override fun onBindViewHolder(holder: DayViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class DayViewHolder(
        private val binding: ItemCalendarDayBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: CalendarDayItem) {
            val context = binding.root.context
            binding.tvDayName.text = item.dayName
            binding.tvDayNumber.text = item.dayNumber

            if (item.isSelected) {
                binding.containerCalendarDay.setBackgroundResource(R.drawable.bg_calendar_day_selected)
                binding.tvDayName.setTextColor(ContextCompat.getColor(context, R.color.white))
                binding.tvDayNumber.setTextColor(ContextCompat.getColor(context, R.color.white))
            } else {
                binding.containerCalendarDay.background = null
                binding.tvDayName.setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                binding.tvDayNumber.setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            }

            if (item.dotColors.isNotEmpty()) {
                binding.dotPrimary.visibility = View.VISIBLE
                val firstColor = if (item.isSelected) {
                    ContextCompat.getColor(context, R.color.white)
                } else {
                    ContextCompat.getColor(context, item.dotColors[0])
                }
                binding.dotPrimary.backgroundTintList = ColorStateList.valueOf(firstColor)
            } else {
                binding.dotPrimary.visibility = View.INVISIBLE
            }

            if (item.dotColors.size > 1) {
                binding.dotSecondary.visibility = View.VISIBLE
                val secondColor = if (item.isSelected) {
                    ContextCompat.getColor(context, R.color.indigo_border)
                } else {
                    ContextCompat.getColor(context, item.dotColors[1])
                }
                binding.dotSecondary.backgroundTintList = ColorStateList.valueOf(secondColor)
            } else {
                binding.dotSecondary.visibility = View.GONE
            }

            binding.root.setOnClickListener { onDaySelected(item) }
        }
    }
}

package com.edutech.syncteam.utils

import android.widget.TextView
import androidx.core.content.ContextCompat
import com.edutech.syncteam.R
import com.edutech.syncteam.data.model.TaskWeight

/**
 * Penyeragaman warna pil (badge) bobot dan status tugas agar tidak monoton.
 * Semua warna mengikuti palet Indigo pada desain terbaru.
 */
object TaskBadgeStyler {

    enum class StatusStyle {
        TEAL,
        AMBER,
        INDIGO,
        RED,
        GRAY,
        SUCCESS,
        INFO
    }

    fun styleWeight(textView: TextView, weight: TaskWeight) {
        val background: Int
        val textColor: Int
        when (weight) {
            TaskWeight.RINGAN -> {
                background = R.drawable.bg_pill_weight_light
                textColor = R.color.badge_weight_light_text
            }
            TaskWeight.SEDANG -> {
                background = R.drawable.bg_pill_weight_medium
                textColor = R.color.badge_weight_medium_text
            }
            TaskWeight.BERAT -> {
                background = R.drawable.bg_pill_weight_heavy
                textColor = R.color.badge_weight_heavy_text
            }
        }
        textView.text = weight.badgeLabel
        textView.setBackgroundResource(background)
        textView.setTextColor(ContextCompat.getColor(textView.context, textColor))
    }

    fun styleStatus(textView: TextView, label: String, style: StatusStyle) {
        val background: Int
        val textColor: Int
        when (style) {
            StatusStyle.TEAL -> {
                background = R.drawable.bg_pill_status_teal
                textColor = R.color.badge_status_teal_text
            }
            StatusStyle.AMBER -> {
                background = R.drawable.bg_pill_status_amber
                textColor = R.color.badge_status_amber_text
            }
            StatusStyle.INDIGO -> {
                background = R.drawable.bg_pill_status_indigo
                textColor = R.color.badge_status_indigo_text
            }
            StatusStyle.RED -> {
                background = R.drawable.bg_pill_status_red
                textColor = R.color.badge_status_red_text
            }
            StatusStyle.GRAY -> {
                background = R.drawable.bg_pill_status_gray
                textColor = R.color.badge_status_gray_text
            }
            StatusStyle.SUCCESS -> {
                background = R.drawable.bg_pill_status_success
                textColor = R.color.status_success
            }
            StatusStyle.INFO -> {
                background = R.drawable.bg_pill_status_info
                textColor = R.color.status_info
            }
        }
        textView.text = label.ifBlank { "TUGAS" }
        textView.setBackgroundResource(background)
        textView.setTextColor(ContextCompat.getColor(textView.context, textColor))
    }
}

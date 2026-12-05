package com.edutech.syncteam.ui.dialog

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.core.content.ContextCompat
import androidx.fragment.app.DialogFragment
import com.edutech.syncteam.R
import com.edutech.syncteam.data.model.TaskWeight
import com.edutech.syncteam.databinding.DialogEditDrafAiBinding
import com.edutech.syncteam.utils.TaskBadgeStyler
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class DialogEditDrafAI : DialogFragment() {

    private var _binding: DialogEditDrafAiBinding? = null
    private val binding get() = _binding!!

    private var selectedDeadlineMillis: Long = 0L
    private var onSaveListener: ((Long, String) -> Unit)? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = DialogEditDrafAiBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(
                (resources.displayMetrics.widthPixels * 0.92f).toInt(),
                WindowManager.LayoutParams.WRAP_CONTENT
            )
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val title = arguments?.getString(ARG_TITLE).orEmpty()
        val points = arguments?.getInt(ARG_POINTS) ?: TaskWeight.RINGAN.points
        selectedDeadlineMillis = arguments?.getLong(ARG_DEADLINE) ?: 0L
        val criteria = arguments?.getString(ARG_CRITERIA).orEmpty()

        val weight = TaskWeight.fromPoints(points)
        binding.tvDialogDraftTitle.text = title
        binding.tvDialogDraftWeight.text = weight.badgeLabel
        binding.etDialogDraftCriteria.setText(criteria)

        applyWeightBadgeStyle(weight)
        renderDeadlineText()

        binding.btnPickDraftDeadline.setOnClickListener { openDateTimePicker() }
        binding.btnCloseEditDraftDialog.setOnClickListener { dismiss() }
        binding.btnCancelEditDraft.setOnClickListener { dismiss() }

        binding.btnSaveEditDraft.setOnClickListener {
            val updatedCriteria = binding.etDialogDraftCriteria.text?.toString()?.trim().orEmpty()
            onSaveListener?.invoke(selectedDeadlineMillis, updatedCriteria)
            dismiss()
        }
    }

    private fun applyWeightBadgeStyle(weight: TaskWeight) {
        val context = requireContext()
        TaskBadgeStyler.styleWeight(binding.tvDialogDraftWeight, weight)
        val tintColor = when (weight) {
            TaskWeight.BERAT -> R.color.badge_weight_heavy_text
            TaskWeight.SEDANG -> R.color.badge_weight_medium_text
            TaskWeight.RINGAN -> R.color.badge_weight_light_text
        }
        binding.ivDialogDraftLock.imageTintList = ColorStateList.valueOf(
            ContextCompat.getColor(context, tintColor)
        )
    }

    private fun renderDeadlineText() {
        binding.tvDialogDraftDeadline.text = if (selectedDeadlineMillis > 0L) {
            SimpleDateFormat("EEE, dd MMM yyyy · HH:mm", Locale("id", "ID"))
                .format(Date(selectedDeadlineMillis))
        } else {
            "Pilih tanggal & jam sub-tenggat"
        }
    }

    private fun openDateTimePicker() {
        val cal = Calendar.getInstance().apply {
            if (selectedDeadlineMillis > 0L) timeInMillis = selectedDeadlineMillis
        }
        DatePickerDialog(
            requireContext(),
            { _, year, month, dayOfMonth ->
                cal.set(Calendar.YEAR, year)
                cal.set(Calendar.MONTH, month)
                cal.set(Calendar.DAY_OF_MONTH, dayOfMonth)
                TimePickerDialog(
                    requireContext(),
                    { _, hourOfDay, minute ->
                        cal.set(Calendar.HOUR_OF_DAY, hourOfDay)
                        cal.set(Calendar.MINUTE, minute)
                        cal.set(Calendar.SECOND, 0)
                        selectedDeadlineMillis = cal.timeInMillis
                        renderDeadlineText()
                    },
                    cal.get(Calendar.HOUR_OF_DAY),
                    cal.get(Calendar.MINUTE),
                    true
                ).show()
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "DialogEditDrafAI"
        private const val ARG_DRAFT_ID = "arg_draft_id"
        private const val ARG_TITLE = "arg_title"
        private const val ARG_POINTS = "arg_points"
        private const val ARG_DEADLINE = "arg_deadline"
        private const val ARG_CRITERIA = "arg_criteria"

        fun newInstance(
            draftId: String,
            title: String,
            points: Int,
            subDeadlineTimestamp: Long,
            completionCriteria: String,
            onSave: (Long, String) -> Unit
        ): DialogEditDrafAI {
            return DialogEditDrafAI().apply {
                this.onSaveListener = onSave
                arguments = Bundle().apply {
                    putString(ARG_DRAFT_ID, draftId)
                    putString(ARG_TITLE, title)
                    putInt(ARG_POINTS, points)
                    putLong(ARG_DEADLINE, subDeadlineTimestamp)
                    putString(ARG_CRITERIA, completionCriteria)
                }
            }
        }
    }
}

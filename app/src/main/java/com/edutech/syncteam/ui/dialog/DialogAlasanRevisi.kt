package com.edutech.syncteam.ui.dialog

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.fragment.app.DialogFragment
import com.edutech.syncteam.data.model.TaskWeight
import com.edutech.syncteam.databinding.DialogAlasanRevisiBinding
import com.edutech.syncteam.utils.TaskBadgeStyler

class DialogAlasanRevisi : DialogFragment() {

    private var _binding: DialogAlasanRevisiBinding? = null
    private val binding get() = _binding!!

    private var onSubmitListener: ((String) -> Unit)? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = DialogAlasanRevisiBinding.inflate(inflater, container, false)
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

        val taskTitle = arguments?.getString(ARG_TASK_TITLE).orEmpty()
        val taskPoints = arguments?.getInt(ARG_TASK_POINTS) ?: TaskWeight.RINGAN.points
        val senderName = arguments?.getString(ARG_SENDER_NAME).orEmpty()

        TaskBadgeStyler.styleWeight(
            binding.tvRevisionWeightBadge,
            TaskWeight.fromPoints(taskPoints)
        )
        binding.tvRevisionTaskTitle.text = taskTitle
        binding.tvRevisionSender.text = if (senderName.isNotBlank()) {
            "Dikirim oleh $senderName"
        } else {
            "Dikirim oleh anggota tim"
        }
        binding.tvRevisionInfoHint.text = if (senderName.isNotBlank()) {
            "Status tugas akan kembali ke daftar $senderName beserta catatan revisi ini."
        } else {
            "Status tugas akan kembali ke daftar anggota beserta catatan revisi ini."
        }

        binding.btnCloseRevisionDialog.setOnClickListener { dismiss() }
        binding.btnCancelRevision.setOnClickListener { dismiss() }

        binding.btnSubmitRevision.setOnClickListener {
            val reason = binding.etRevisionReason.text?.toString()?.trim().orEmpty()
            if (reason.isEmpty()) {
                binding.etRevisionReason.error = "Catatan revisi wajib diisi"
                binding.etRevisionReason.requestFocus()
                return@setOnClickListener
            }
            onSubmitListener?.invoke(reason)
            dismiss()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "DialogAlasanRevisi"
        private const val ARG_TASK_TITLE = "arg_task_title"
        private const val ARG_TASK_POINTS = "arg_task_points"
        private const val ARG_SENDER_NAME = "arg_sender_name"

        fun newInstance(
            taskTitle: String,
            taskPoints: Int,
            senderName: String,
            onSubmitRevision: (String) -> Unit
        ): DialogAlasanRevisi {
            return DialogAlasanRevisi().apply {
                this.onSubmitListener = onSubmitRevision
                arguments = Bundle().apply {
                    putString(ARG_TASK_TITLE, taskTitle)
                    putInt(ARG_TASK_POINTS, taskPoints)
                    putString(ARG_SENDER_NAME, senderName)
                }
            }
        }
    }
}

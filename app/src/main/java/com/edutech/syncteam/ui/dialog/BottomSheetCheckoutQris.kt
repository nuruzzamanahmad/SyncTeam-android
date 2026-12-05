package com.edutech.syncteam.ui.dialog

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.edutech.syncteam.data.model.User
import com.edutech.syncteam.data.remote.FirestoreCollections
import com.edutech.syncteam.databinding.BottomSheetCheckoutQrisBinding
import com.edutech.syncteam.utils.SessionManager
import com.edutech.syncteam.utils.SubscriptionManager
import com.edutech.syncteam.data.repository.UserRepository
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BottomSheetCheckoutQris : BottomSheetDialogFragment() {

    private var _binding: BottomSheetCheckoutQrisBinding? = null
    private val binding get() = _binding!!

    private val subscriptionManager = SubscriptionManager()
    private val userRepository = UserRepository()
    private val firestore = FirebaseFirestore.getInstance()

    private var packageSummary: String = ""
    private var packagePrice: String = ""
    private var validDays: Int = 30

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetCheckoutQrisBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        packageSummary = arguments?.getString(ARG_PACKAGE_SUMMARY)
            ?: "Bulanan · Rp15.000"
        packagePrice = arguments?.getString(ARG_PACKAGE_PRICE) ?: "Rp15.000"
        validDays = arguments?.getInt(ARG_VALID_DAYS) ?: 30

        binding.tvCheckoutPackageSummary.text = packageSummary
        binding.btnKonfirmasiPembayaran.setOnClickListener { confirmPayment() }
    }

    private fun confirmPayment() {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val uid = SessionManager(requireContext()).getUid()
                val expiresAt = System.currentTimeMillis() + validDays * 24L * 60L * 60L * 1000L

                firestore.collection(FirestoreCollections.TRANSACTIONS)
                    .document()
                    .set(
                        mapOf(
                            "uid" to uid,
                            "plan" to User.PLAN_PRO,
                            "package" to packageSummary.substringBefore(" · "),
                            "amount" to packagePrice,
                            "status" to "SIMULASI",
                            "createdAt" to System.currentTimeMillis()
                        )
                    ).await()

                userRepository.updateSubscriptionState(
                    plan = User.PLAN_PRO,
                    subscriptionExpiresAt = expiresAt,
                    hasUsedTrial = true
                )

                if (isAdded) dismiss()

                MaterialAlertDialogBuilder(requireContext())
                    .setTitle("SyncTeam Pro Aktif!")
                    .setMessage(
                        "Selamat! Paket SyncTeam Pro kamu sudah aktif hingga " +
                            SimpleDateFormat("d MMM yyyy", Locale("id", "ID")).format(
                                Date(expiresAt)
                            )
                    )
                    .setPositiveButton("Mulai Gunakan Fitur Pro") { _, _ ->
                        if (isAdded) dismiss()
                    }
                    .show()
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "Pembayaran gagal diproses. Silakan coba lagi.", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "BottomSheetCheckoutQris"

        private const val ARG_PACKAGE_SUMMARY = "arg_package_summary"
        private const val ARG_PACKAGE_PRICE = "arg_package_price"
        private const val ARG_VALID_DAYS = "arg_valid_days"

        fun newInstance(
            packageSummary: String,
            price: String,
            validDays: Int
        ): BottomSheetCheckoutQris = BottomSheetCheckoutQris().apply {
            arguments = Bundle().apply {
                putString(ARG_PACKAGE_SUMMARY, packageSummary)
                putString(ARG_PACKAGE_PRICE, price)
                putInt(ARG_VALID_DAYS, validDays)
            }
        }
    }
}

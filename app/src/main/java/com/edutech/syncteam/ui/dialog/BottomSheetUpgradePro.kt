package com.edutech.syncteam.ui.dialog

import android.graphics.Typeface
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import com.edutech.syncteam.data.model.User
import com.edutech.syncteam.R
import com.edutech.syncteam.databinding.BottomSheetUpgradeProBinding
import com.edutech.syncteam.utils.SessionManager
import com.edutech.syncteam.utils.SubscriptionManager
import com.edutech.syncteam.data.repository.UserRepository
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BottomSheetUpgradePro : BottomSheetDialogFragment() {

    private var _binding: BottomSheetUpgradeProBinding? = null
    private val binding get() = _binding!!

    private val subscriptionManager = SubscriptionManager()
    private val userRepository = UserRepository()
    private val firestore = FirebaseFirestore.getInstance()

    private var limitReason: String? = null
    private var selectedPackage: String = "semester"

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetUpgradeProBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onStart() {
        super.onStart()
        // Buka penuh agar kartu paket dan semua tombol aksi tidak terpotong di bagian bawah.
        (dialog as? BottomSheetDialog)?.behavior?.apply {
            skipCollapsed = true
            state = BottomSheetBehavior.STATE_EXPANDED
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Sisakan ruang untuk bar navigasi/gesture sistem agar tombol bawah tetap terlihat utuh.
        val basePaddingBottom = binding.root.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.updatePadding(bottom = basePaddingBottom + bars.bottom)
            insets
        }

        limitReason = arguments?.getString(ARG_LIMIT_REASON)
        val user = SessionManager(requireContext()).getCachedUser()
        val proAccess = subscriptionManager.hasProAccess(user)
        val trialActive = subscriptionManager.isTrialActive(user)

        binding.layoutProQuotaWarning.visibility =
            if (limitReason.isNullOrBlank()) View.GONE else View.VISIBLE
        binding.tvProQuotaWarning.text = limitReason.orEmpty()

        if (proAccess || trialActive) {
            showPackageDetail(user)
        } else {
            showUpgradeOffer(user)
        }
    }

    private fun showUpgradeOffer(user: User) {
        binding.layoutProContent.visibility = View.VISIBLE
        binding.layoutProDetail.visibility = View.GONE

        binding.tvProSheetTitle.text = "Tingkatkan ke SyncTeam Pro"
        binding.tvProSheetSubtitle.text = "Buka akses kolaborasi tim dan AI tanpa batas untuk seluruh proyek kuliahmu."

        binding.btnUjiCobaGratis.visibility =
            if (subscriptionManager.canStartTrial(user)) View.VISIBLE else View.GONE
        binding.btnLanjutPembayaran.setOnClickListener { showPaymentInDevelopmentMessage() }
        binding.btnUjiCobaGratis.setOnClickListener { startTrial() }
        binding.cardPackageBulanan.setOnClickListener { selectPackage("bulanan") }
        binding.cardPackageSemester.setOnClickListener { selectPackage("semester") }
        applyPackageVisuals()
    }

    private fun selectPackage(packageId: String) {
        selectedPackage = packageId
        applyPackageVisuals()
    }

    /** Menukar gaya kartu (latar, border, warna teks) sesuai paket yang dipilih. */
    private fun applyPackageVisuals() {
        stylePackageCard(
            card = binding.cardPackageBulanan,
            title = binding.tvPackageTitleBulanan,
            price = binding.tvPackagePriceBulanan,
            period = binding.tvPackagePerBulanan,
            selected = selectedPackage == "bulanan"
        )
        stylePackageCard(
            card = binding.cardPackageSemester,
            title = binding.tvPackageTitleSemester,
            price = binding.tvPackagePriceSemester,
            period = binding.tvPackagePerSemester,
            selected = selectedPackage == "semester"
        )
    }

    private fun stylePackageCard(
        card: View,
        title: TextView,
        price: TextView,
        period: TextView,
        selected: Boolean
    ) {
        val context = requireContext()
        card.setBackgroundResource(
            if (selected) R.drawable.bg_package_card_selected else R.drawable.bg_package_card_default
        )
        card.isSelected = selected

        val indigo = ContextCompat.getColor(context, R.color.indigo_primary)
        title.setTextColor(if (selected) indigo else ContextCompat.getColor(context, R.color.text_secondary))
        title.typeface = if (selected) {
            Typeface.DEFAULT_BOLD
        } else {
            Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        price.setTextColor(if (selected) indigo else ContextCompat.getColor(context, R.color.text_primary))
        period.setTextColor(
            ContextCompat.getColor(
                context,
                if (selected) R.color.pkg_sub_selected else R.color.text_secondary
            )
        )
    }

    private fun showPackageDetail(user: User) {
        binding.layoutProContent.visibility = View.GONE
        binding.layoutProDetail.visibility = View.VISIBLE

        val expiresAt = user.subscriptionExpiresAt ?: 0L
        val expiryText = subscriptionManager.formatExpiryDate(expiresAt)

        if (subscriptionManager.isTrialActive(user)) {
            binding.tvProSheetTitle.text = "Uji Coba 7 Hari Aktif!"
            binding.tvProDetailMessage.text = "Aktif hingga $expiryText"
        } else {
            binding.tvProSheetTitle.text = "SyncTeam Pro Aktif!"
            binding.tvProDetailMessage.text = "Aktif hingga $expiryText"
        }
        binding.btnKembaliGratis.setOnClickListener { resetToFreePlan() }
    }

    /**
     * Pembayaran otomatis belum tersedia: tampilkan umpan balik jelas dan arahkan
     * pengguna ke Uji Coba Gratis 7 Hari (tanpa membuka layar QRIS).
     */
    private fun showPaymentInDevelopmentMessage() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.pembayaran_belum_tersedia_judul)
            .setMessage(R.string.pembayaran_belum_tersedia_pesan)
            .setPositiveButton(R.string.pembayaran_mengerti, null)
            .show()
    }

    private fun startTrial() {
        val user = SessionManager(requireContext()).getCachedUser()
        val expiresAt = System.currentTimeMillis() + SubscriptionManager.TRIAL_DURATION_DAYS * 24L * 60L * 60L * 1000L
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                userRepository.updateSubscriptionState(
                    plan = User.PLAN_TRIAL,
                    subscriptionExpiresAt = expiresAt,
                    hasUsedTrial = true
                )
                if (isAdded) {
                    dismiss()
                }
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle("Uji Coba 7 Hari Aktif!")
                    .setMessage(
                        "Selamat! Uji coba 7 hari kamu sudah aktif hingga " +
                            SimpleDateFormat("d MMM yyyy", Locale("id", "ID")).format(
                                Date(expiresAt)
                            )
                    )
                    .setPositiveButton("Mulai Gunakan Fitur Pro") { _, _ ->
                        if (isAdded) dismiss()
                    }
                    .show()
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "Gagal memulai uji coba. Silakan coba lagi.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun resetToFreePlan() {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                userRepository.updateSubscriptionState(
                    plan = User.PLAN_FREE,
                    subscriptionExpiresAt = null,
                    hasUsedTrial = false
                )
                if (isAdded) dismiss()
                Toast.makeText(requireContext(), "Berhasil kembali ke Paket Gratis", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "Gagal mereset paket. Silakan coba lagi.", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "BottomSheetUpgradePro"

        private const val ARG_LIMIT_REASON = "arg_limit_reason"

        fun newInstance(limitReason: String? = null): BottomSheetUpgradePro = BottomSheetUpgradePro().apply {
            arguments = Bundle().apply {
                putString(ARG_LIMIT_REASON, limitReason)
            }
        }
    }
}

package com.edutech.syncteam.ui.dialog

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.Toast
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import com.edutech.syncteam.R
import com.edutech.syncteam.databinding.DialogUbahSandiBinding
import com.edutech.syncteam.utils.FirebaseErrorMapper
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * Dialog kustom "Ubah Kata Sandi".
 * Memvalidasi input, memastikan akun memakai provider Email/Password,
 * lalu melakukan re-autentikasi sebelum memperbarui kata sandi.
 */
class DialogUbahSandi : DialogFragment() {

    private var _binding: DialogUbahSandiBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = DialogUbahSandiBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            val horizontalMargin = (40 * resources.displayMetrics.density).toInt()
            val width = (resources.displayMetrics.widthPixels - horizontalMargin)
                .coerceAtLeast((280 * resources.displayMetrics.density).toInt())
            setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupPasswordToggle(binding.etSandiSaatIni, binding.ivToggleSandiSaatIni)
        setupPasswordToggle(binding.etSandiBaru, binding.ivToggleSandiBaru)
        setupPasswordToggle(binding.etKonfirmasiSandiBaru, binding.ivToggleKonfirmasiSandiBaru)

        binding.btnCloseUbahSandi.setOnClickListener { dismiss() }
        binding.btnBatalUbahSandi.setOnClickListener { dismiss() }
        binding.btnSimpanSandi.setOnClickListener { savePassword() }
    }

    private fun setupPasswordToggle(editText: EditText, toggle: ImageView) {
        var visible = false
        toggle.setOnClickListener {
            visible = !visible
            editText.inputType = if (visible) {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            } else {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
            editText.setSelection(editText.text?.length ?: 0)
            toggle.setImageResource(
                if (visible) R.drawable.ic_visibility else R.drawable.ic_visibility_off
            )
        }
    }

    private fun savePassword() {
        val current = binding.etSandiSaatIni.text?.toString().orEmpty()
        val newPassword = binding.etSandiBaru.text?.toString().orEmpty()
        val confirmation = binding.etKonfirmasiSandiBaru.text?.toString().orEmpty()

        if (current.isBlank() || newPassword.isBlank() || confirmation.isBlank()) {
            Toast.makeText(
                requireContext(),
                "Semua kolom kata sandi wajib diisi",
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        if (newPassword.length < 6) {
            binding.etSandiBaru.error = "Kata sandi baru minimal 6 karakter"
            binding.etSandiBaru.requestFocus()
            return
        }
        if (newPassword != confirmation) {
            binding.etKonfirmasiSandiBaru.error = "Konfirmasi kata sandi tidak cocok"
            binding.etKonfirmasiSandiBaru.requestFocus()
            return
        }

        val auth = FirebaseAuth.getInstance()
        val user = auth.currentUser
        if (user == null) {
            Toast.makeText(
                requireContext(),
                "Sesi pengguna tidak ditemukan. Silakan masuk ulang",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val usesEmailProvider = user.providerData.any {
            it.providerId == EmailAuthProvider.PROVIDER_ID || it.providerId == "password"
        }
        if (!usesEmailProvider) {
            Toast.makeText(
                requireContext(),
                "Akun Google tidak menggunakan kata sandi lokal",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val email = user.email
        if (email.isNullOrBlank()) {
            Toast.makeText(
                requireContext(),
                "Email akun tidak tersedia untuk verifikasi",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        binding.btnSimpanSandi.isEnabled = false
        binding.btnSimpanSandi.text = "Menyimpan..."

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val credential = EmailAuthProvider.getCredential(email, current)
                user.reauthenticate(credential).await()
                user.updatePassword(newPassword).await()
                Toast.makeText(
                    requireContext(),
                    "Kata sandi berhasil diperbarui",
                    Toast.LENGTH_SHORT
                ).show()
                dismiss()
            } catch (e: FirebaseAuthInvalidCredentialsException) {
                restoreButton()
                Toast.makeText(requireContext(), "Kata sandi saat ini salah", Toast.LENGTH_LONG).show()
            } catch (e: FirebaseAuthWeakPasswordException) {
                restoreButton()
                Toast.makeText(requireContext(), "Kata sandi baru terlalu lemah", Toast.LENGTH_LONG).show()
            } catch (e: FirebaseAuthRecentLoginRequiredException) {
                restoreButton()
                Toast.makeText(
                    requireContext(),
                    "Sesi kedaluwarsa. Silakan masuk ulang lalu coba lagi",
                    Toast.LENGTH_LONG
                ).show()
            } catch (e: Exception) {
                restoreButton()
                Toast.makeText(
                    requireContext(),
                    FirebaseErrorMapper.message(e, "Gagal mengubah kata sandi"),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun restoreButton() {
        _binding?.btnSimpanSandi?.isEnabled = true
        _binding?.btnSimpanSandi?.text = "Simpan Sandi"
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "DialogUbahSandi"

        fun newInstance(): DialogUbahSandi = DialogUbahSandi()
    }
}

package com.edutech.syncteam.ui.dialog

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import com.edutech.syncteam.data.model.User
import com.edutech.syncteam.data.repository.UserRepository
import com.edutech.syncteam.databinding.DialogEditProfilBinding
import com.edutech.syncteam.utils.FirebaseErrorMapper
import com.edutech.syncteam.utils.ProfilePhotoCodec
import com.edutech.syncteam.utils.SessionManager
import kotlinx.coroutines.launch

/**
 * Dialog kustom "Edit Profil" dengan pratinjau foto/inisial real-time.
 * Foto dari galeri dipotong persegi, diperkecil (maks. 200x200), dikompres JPEG 70%,
 * lalu disimpan sebagai Base64 di field `photoBase64` pada Firestore `users/{uid}`.
 */
class DialogEditProfil : DialogFragment() {

    private var _binding: DialogEditProfilBinding? = null
    private val binding get() = _binding!!

    private lateinit var sessionManager: SessionManager
    private val userRepository = UserRepository()

    private var onSavedListener: ((User) -> Unit)? = null
    private var currentUser: User = User()

    /** Foto baru hasil kompresi yang menunggu disimpan; null = tidak ada perubahan foto. */
    private var pendingPhotoBase64: String? = null

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) handlePickedImage(uri)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = DialogEditProfilBinding.inflate(inflater, container, false)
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
        sessionManager = SessionManager(requireContext())

        currentUser = User(
            uid = arguments?.getString(ARG_UID).orEmpty(),
            name = arguments?.getString(ARG_NAME).orEmpty(),
            email = arguments?.getString(ARG_EMAIL).orEmpty(),
            nimNis = arguments?.getString(ARG_NIM).orEmpty(),
            institution = arguments?.getString(ARG_INSTITUTION).orEmpty(),
            avatarUrl = arguments?.getString(ARG_AVATAR).orEmpty(),
            photoBase64 = arguments?.getString(ARG_PHOTO)
        )

        binding.etEditProfilNama.setText(currentUser.name)
        binding.etEditProfilNim.setText(currentUser.nimNis)
        binding.etEditProfilInstitusi.setText(currentUser.institution)
        binding.tvEditProfilInitials.text = initialsOf(currentUser.name)
        renderPhotoPreview(currentUser.photoBase64)

        binding.etEditProfilNama.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                binding.tvEditProfilInitials.text = initialsOf(s?.toString().orEmpty())
            }

            override fun afterTextChanged(s: Editable?) = Unit
        })

        binding.btnUbahFotoProfil.setOnClickListener { pickImage.launch("image/*") }
        binding.btnCloseEditProfil.setOnClickListener { dismiss() }
        binding.btnBatalEditProfil.setOnClickListener { dismiss() }
        binding.btnSimpanProfil.setOnClickListener { saveProfile() }
    }

    private fun handlePickedImage(uri: android.net.Uri) {
        binding.btnUbahFotoProfil.isEnabled = false
        binding.btnSimpanProfil.isEnabled = false
        binding.btnUbahFotoProfil.text = "Memproses foto..."

        viewLifecycleOwner.lifecycleScope.launch {
            val encoded = ProfilePhotoCodec.encodeFromUri(requireContext().applicationContext, uri)
            if (_binding == null) return@launch
            binding.btnUbahFotoProfil.isEnabled = true
            binding.btnSimpanProfil.isEnabled = true
            binding.btnUbahFotoProfil.text = "Ubah Foto Profil"

            if (encoded.isNullOrBlank()) {
                Toast.makeText(
                    requireContext(),
                    "Foto tidak dapat dibaca. Silakan pilih gambar lain.",
                    Toast.LENGTH_LONG
                ).show()
                return@launch
            }
            pendingPhotoBase64 = encoded
            renderPhotoPreview(encoded)
        }
    }

    private fun renderPhotoPreview(base64: String?) {
        val drawable = ProfilePhotoCodec.decodeToCircularDrawable(resources, base64)
        if (drawable != null) {
            binding.ivEditProfilPhoto.setImageDrawable(drawable)
            binding.ivEditProfilPhoto.visibility = View.VISIBLE
            binding.tvEditProfilInitials.visibility = View.GONE
            binding.tvEditProfilFotoHint.text = "Foto akan disimpan saat kamu menekan Simpan Profil"
        } else {
            binding.ivEditProfilPhoto.setImageDrawable(null)
            binding.ivEditProfilPhoto.visibility = View.GONE
            binding.tvEditProfilInitials.visibility = View.VISIBLE
            binding.tvEditProfilFotoHint.text = "Inisial diperbarui otomatis dari nama"
        }
    }

    private fun saveProfile() {
        val name = binding.etEditProfilNama.text?.toString()?.trim().orEmpty()
        val nim = binding.etEditProfilNim.text?.toString()?.trim().orEmpty()
        val institution = binding.etEditProfilInstitusi.text?.toString()?.trim().orEmpty()

        if (name.isBlank()) {
            binding.etEditProfilNama.error = "Nama lengkap wajib diisi"
            binding.etEditProfilNama.requestFocus()
            return
        }

        binding.btnSimpanProfil.isEnabled = false
        binding.btnSimpanProfil.text = "Menyimpan..."

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val updated = userRepository.updateBasicProfile(name, nim, institution, pendingPhotoBase64)
                val merged = currentUser.copy(
                    name = name,
                    email = updated.email.ifBlank { currentUser.email },
                    nimNis = nim,
                    institution = institution,
                    avatarUrl = updated.avatarUrl.ifBlank { currentUser.avatarUrl },
                    photoBase64 = pendingPhotoBase64 ?: currentUser.photoBase64,
                    updatedAt = updated.updatedAt
                )
                sessionManager.saveUserSession(merged)
                onSavedListener?.invoke(merged)
                Toast.makeText(requireContext(), "Profil berhasil diperbarui", Toast.LENGTH_SHORT).show()
                dismiss()
            } catch (e: Exception) {
                binding.btnSimpanProfil.isEnabled = true
                binding.btnSimpanProfil.text = "Simpan Profil"
                Toast.makeText(
                    requireContext(),
                    FirebaseErrorMapper.message(e, "Gagal menyimpan profil"),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun initialsOf(name: String): String {
        val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return when {
            parts.isEmpty() -> "ST"
            parts.size == 1 -> parts[0].take(2).uppercase()
            else -> "${parts.first().first()}${parts.last().first()}".uppercase()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "DialogEditProfil"

        private const val ARG_UID = "arg_uid"
        private const val ARG_NAME = "arg_name"
        private const val ARG_EMAIL = "arg_email"
        private const val ARG_NIM = "arg_nim"
        private const val ARG_INSTITUTION = "arg_institution"
        private const val ARG_AVATAR = "arg_avatar"
        private const val ARG_PHOTO = "arg_photo"

        fun newInstance(user: User, onSaved: (User) -> Unit): DialogEditProfil {
            return DialogEditProfil().apply {
                this.onSavedListener = onSaved
                arguments = Bundle().apply {
                    putString(ARG_UID, user.uid)
                    putString(ARG_NAME, user.name)
                    putString(ARG_EMAIL, user.email)
                    putString(ARG_NIM, user.nimNis)
                    putString(ARG_INSTITUTION, user.institution)
                    putString(ARG_AVATAR, user.avatarUrl)
                    putString(ARG_PHOTO, user.photoBase64)
                }
            }
        }
    }
}

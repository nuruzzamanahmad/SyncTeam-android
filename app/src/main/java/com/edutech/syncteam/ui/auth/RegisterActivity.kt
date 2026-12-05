package com.edutech.syncteam.ui.auth

import android.content.Intent
import android.os.Bundle
import android.text.method.HideReturnsTransformationMethod
import android.text.method.PasswordTransformationMethod
import android.util.Patterns
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.edutech.syncteam.R
import com.edutech.syncteam.data.repository.UserRepository
import com.edutech.syncteam.databinding.ActivityRegisterBinding
import com.edutech.syncteam.ui.main.MainActivity
import com.edutech.syncteam.utils.FirebaseErrorMapper
import com.edutech.syncteam.utils.SessionManager
import kotlinx.coroutines.launch

class RegisterActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRegisterBinding
    private lateinit var sessionManager: SessionManager
    private val userRepository = UserRepository()
    private var isPasswordVisible = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRegisterBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sessionManager = SessionManager(this)
        setupInteractions()
    }

    private fun setupInteractions() {
        binding.ivToggleRegisterPassword.setOnClickListener {
            isPasswordVisible = !isPasswordVisible
            if (isPasswordVisible) {
                binding.etRegisterPassword.transformationMethod =
                    HideReturnsTransformationMethod.getInstance()
                binding.ivToggleRegisterPassword.setImageResource(R.drawable.ic_visibility)
            } else {
                binding.etRegisterPassword.transformationMethod = PasswordTransformationMethod.getInstance()
                binding.ivToggleRegisterPassword.setImageResource(R.drawable.ic_visibility_off)
            }
            binding.etRegisterPassword.setSelection(binding.etRegisterPassword.text?.length ?: 0)
        }

        binding.btnRegister.setOnClickListener { onRegisterSubmitted() }
        binding.tvGoToLogin.setOnClickListener { finish() }
    }

    private fun onRegisterSubmitted() {
        val fullName = binding.etFullName.text?.toString()?.trim().orEmpty()
        val email = binding.etRegisterEmail.text?.toString()?.trim().orEmpty()
        val nimNis = binding.etNimNis.text?.toString()?.trim().orEmpty()
        val institution = binding.etInstitution.text?.toString()?.trim().orEmpty()
        val password = binding.etRegisterPassword.text?.toString().orEmpty()

        when {
            fullName.isEmpty() -> {
                binding.etFullName.error = "Nama lengkap wajib diisi"
                binding.etFullName.requestFocus()
            }
            email.isEmpty() -> {
                binding.etRegisterEmail.error = "Email wajib diisi"
                binding.etRegisterEmail.requestFocus()
            }
            !Patterns.EMAIL_ADDRESS.matcher(email).matches() -> {
                binding.etRegisterEmail.error = "Format email tidak valid"
                binding.etRegisterEmail.requestFocus()
            }
            nimNis.isEmpty() -> {
                binding.etNimNis.error = "NIM / NIS wajib diisi"
                binding.etNimNis.requestFocus()
            }
            institution.isEmpty() -> {
                binding.etInstitution.error = "Asal kampus / sekolah wajib diisi"
                binding.etInstitution.requestFocus()
            }
            password.length < 6 -> {
                binding.etRegisterPassword.error = "Kata sandi minimal 6 karakter"
                binding.etRegisterPassword.requestFocus()
            }
            else -> {
                setLoading(true)
                lifecycleScope.launch {
                    try {
                        val user = userRepository.registerWithEmail(
                            email = email,
                            password = password,
                            name = fullName,
                            nimNis = nimNis,
                            institution = institution
                        )
                        sessionManager.saveUserSession(user)
                        Toast.makeText(this@RegisterActivity, "Akun berhasil dibuat", Toast.LENGTH_SHORT).show()
                        startActivity(Intent(this@RegisterActivity, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                        })
                        finish()
                    } catch (e: Exception) {
                        Toast.makeText(
                            this@RegisterActivity,
                            FirebaseErrorMapper.message(e, "Registrasi gagal. Coba lagi."),
                            Toast.LENGTH_LONG
                        ).show()
                    } finally {
                        setLoading(false)
                    }
                }
            }
        }
    }

    private fun setLoading(loading: Boolean) {
        binding.btnRegister.isEnabled = !loading
        binding.tvGoToLogin.isEnabled = !loading
        binding.btnRegister.text = if (loading) "Membuat akun..." else "Daftar"
    }
}

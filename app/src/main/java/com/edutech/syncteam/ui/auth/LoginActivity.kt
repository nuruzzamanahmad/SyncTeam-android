package com.edutech.syncteam.ui.auth

import android.content.Intent
import android.os.Bundle
import android.text.method.HideReturnsTransformationMethod
import android.text.method.PasswordTransformationMethod
import android.util.Patterns
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.edutech.syncteam.R
import com.edutech.syncteam.data.repository.UserRepository
import com.edutech.syncteam.databinding.ActivityLoginBinding
import com.edutech.syncteam.ui.main.MainActivity
import com.edutech.syncteam.utils.FirebaseErrorMapper
import com.edutech.syncteam.utils.SessionManager
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import kotlinx.coroutines.launch

class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding
    private lateinit var sessionManager: SessionManager
    private val userRepository = UserRepository()
    private var isPasswordVisible = false

    private val googleSignInLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
        try {
            val account = task.getResult(ApiException::class.java)
            val idToken = account.idToken
            if (idToken.isNullOrBlank()) {
                showError("Token Google tidak ditemukan. Pastikan SHA-1 sudah terdaftar dan google-services.json terbaru.")
                setLoading(false)
                return@registerForActivityResult
            }
            lifecycleScope.launch {
                try {
                    val user = userRepository.signInWithGoogleIdToken(idToken)
                    sessionManager.saveUserSession(user)
                    openMainDashboard()
                } catch (e: Exception) {
                    showError(FirebaseErrorMapper.message(e, "Login Google gagal. Coba lagi."))
                } finally {
                    setLoading(false)
                }
            }
        } catch (e: ApiException) {
            setLoading(false)
            val pesan = when (e.statusCode) {
                12501 -> "Login dengan Google dibatalkan."
                10 -> "Konfigurasi Google Sign-In belum sesuai (kode 10). Cek SHA-1 & google-services.json."
                7 -> "Koneksi internet bermasalah. Periksa jaringan Anda lalu coba lagi."
                else -> "Login dengan Google gagal (kode ${e.statusCode}). Silakan coba lagi."
            }
            showError(pesan)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sessionManager = SessionManager(this)
        setupInteractions()
    }

    private fun setupInteractions() {
        binding.ivTogglePassword.setOnClickListener {
            isPasswordVisible = !isPasswordVisible
            if (isPasswordVisible) {
                binding.etPassword.transformationMethod = HideReturnsTransformationMethod.getInstance()
                binding.ivTogglePassword.setImageResource(R.drawable.ic_visibility)
            } else {
                binding.etPassword.transformationMethod = PasswordTransformationMethod.getInstance()
                binding.ivTogglePassword.setImageResource(R.drawable.ic_visibility_off)
            }
            binding.etPassword.setSelection(binding.etPassword.text?.length ?: 0)
        }

        binding.btnLogin.setOnClickListener { onEmailLoginSubmitted() }
        binding.btnGoogleSignIn.setOnClickListener { onGoogleSignInClicked() }

        binding.tvForgotPassword.setOnClickListener {
            val email = binding.etEmail.text?.toString()?.trim().orEmpty()
            if (email.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                binding.etEmail.error = "Masukkan email valid dulu untuk reset sandi"
                binding.etEmail.requestFocus()
                return@setOnClickListener
            }
            setLoading(true)
            lifecycleScope.launch {
                try {
                    userRepository.sendPasswordReset(email)
                    Toast.makeText(this@LoginActivity, "Tautan reset kata sandi dikirim ke $email", Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    showError(FirebaseErrorMapper.message(e, "Gagal mengirim email reset. Coba lagi."))
                } finally {
                    setLoading(false)
                }
            }
        }

        binding.tvGoToRegister.setOnClickListener {
            startActivity(Intent(this, RegisterActivity::class.java))
        }
    }

    private fun onEmailLoginSubmitted() {
        val email = binding.etEmail.text?.toString()?.trim().orEmpty()
        val password = binding.etPassword.text?.toString().orEmpty()

        when {
            email.isEmpty() -> {
                binding.etEmail.error = "Email wajib diisi"
                binding.etEmail.requestFocus()
            }
            !Patterns.EMAIL_ADDRESS.matcher(email).matches() -> {
                binding.etEmail.error = "Format email tidak valid"
                binding.etEmail.requestFocus()
            }
            password.isEmpty() -> {
                binding.etPassword.error = "Kata sandi wajib diisi"
                binding.etPassword.requestFocus()
            }
            else -> {
                setLoading(true)
                lifecycleScope.launch {
                    try {
                        val user = userRepository.loginWithEmail(email, password)
                        sessionManager.saveUserSession(user)
                        openMainDashboard()
                    } catch (e: Exception) {
                        showError(mapAuthError(e))
                    } finally {
                        setLoading(false)
                    }
                }
            }
        }
    }

    private fun onGoogleSignInClicked() {
        val webClientIdRes = resources.getIdentifier("default_web_client_id", "string", packageName)
        val webClientId = if (webClientIdRes != 0) getString(webClientIdRes) else ""
        if (webClientId.isBlank() || webClientId.length < 20) {
            showError("ID klien web Google belum tersedia. Tambahkan SHA-1 & aktifkan Google Sign-In, lalu unduh ulang google-services.json.")
            return
        }
        setLoading(true)
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(webClientId)
            .requestEmail()
            .build()
        val client = GoogleSignIn.getClient(this, gso)
        // sign out dulu agar pemilih akun muncul konsisten
        client.signOut().addOnCompleteListener {
            googleSignInLauncher.launch(client.signInIntent)
        }
    }

    private fun openMainDashboard() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
        finish()
    }

    private fun setLoading(loading: Boolean) {
        binding.btnLogin.isEnabled = !loading
        binding.btnGoogleSignIn.isEnabled = !loading
        binding.tvForgotPassword.isEnabled = !loading
        binding.tvGoToRegister.isEnabled = !loading
        binding.btnLogin.text = if (loading) "Memproses..." else "Masuk"
    }

    private fun showError(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun mapAuthError(e: Exception): String =
        FirebaseErrorMapper.message(e, "Login gagal. Coba lagi.")
}

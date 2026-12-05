package com.edutech.syncteam.ui.auth

import android.animation.ObjectAnimator
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.animation.DecelerateInterpolator
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.edutech.syncteam.data.repository.UserRepository
import com.edutech.syncteam.databinding.ActivitySplashBinding
import com.edutech.syncteam.ui.main.MainActivity
import com.edutech.syncteam.utils.SessionManager
import kotlinx.coroutines.launch

class SplashActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySplashBinding
    private lateinit var sessionManager: SessionManager
    private val userRepository = UserRepository()
    private val splashHandler = Handler(Looper.getMainLooper())

    private val navigateRunnable = Runnable { navigateNextScreen() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySplashBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sessionManager = SessionManager(this)
        animateProgressBar()
        splashHandler.postDelayed(navigateRunnable, SPLASH_DELAY_MS)
    }

    private fun animateProgressBar() {
        ObjectAnimator.ofInt(binding.progressSplash, "progress", 15, 100).apply {
            duration = SPLASH_DELAY_MS
            interpolator = DecelerateInterpolator()
            start()
        }
    }

    private fun navigateNextScreen() {
        if (!sessionManager.isLoggedIn()) {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
            return
        }

        lifecycleScope.launch {
            // sync cached profile from Firestore (best effort)
            runCatching {
                val uid = sessionManager.getUid().ifBlank { userRepository.currentUid().orEmpty() }
                if (uid.isNotBlank()) {
                    val user = userRepository.getUser(uid)
                    if (user != null) sessionManager.saveUserSession(user)
                }
            }
            startActivity(Intent(this@SplashActivity, MainActivity::class.java))
            finish()
        }
    }

    override fun onDestroy() {
        splashHandler.removeCallbacks(navigateRunnable)
        super.onDestroy()
    }

    companion object {
        private const val SPLASH_DELAY_MS = 1200L
    }
}

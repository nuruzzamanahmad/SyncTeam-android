package com.edutech.syncteam.ui.main

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.edutech.syncteam.data.repository.UserRepository
import com.edutech.syncteam.databinding.ActivityPengaturanNotifikasiBinding
import com.edutech.syncteam.utils.FirebaseErrorMapper
import com.edutech.syncteam.utils.NotifHelper
import com.edutech.syncteam.utils.NotificationPrefs
import com.edutech.syncteam.utils.PengingatScheduler
import kotlinx.coroutines.launch

/**
 * Layar "Pengaturan Notifikasi". Setiap sakelar langsung disimpan ke
 * SharedPreferences ([NotificationPrefs]) dan disinkronkan ke Firestore
 * pada field `notificationSettings` dokumen `users/{uid}`.
 */
class PengaturanNotifikasiActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPengaturanNotifikasiBinding
    private lateinit var prefs: NotificationPrefs
    private val userRepository = UserRepository()

    private var suppressChanges = false
    private var userChangedSettings = false

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            Toast.makeText(
                this,
                "Izin notifikasi diperlukan agar pengingat dapat tampil",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPengaturanNotifikasiBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = NotificationPrefs(this)
        NotifHelper.createChannel(this)

        binding.btnBackPengaturanNotifikasi.setOnClickListener { finish() }

        bindSwitchesFromPrefs()
        setupSwitchListeners()
        syncFromFirestore()
        PengingatScheduler.sync(this)
        requestNotificationPermissionIfNeeded()
    }

    private fun bindSwitchesFromPrefs() {
        suppressChanges = true
        binding.switchDeadlineReminder.isChecked = prefs.isDeadlineReminderEnabled()
        binding.switchPeerReview.isChecked = prefs.isPeerReviewEnabled()
        binding.switchSwapRequest.isChecked = prefs.isSwapRequestEnabled()
        binding.switchAbandonedTask.isChecked = prefs.isAbandonedTaskEnabled()
        suppressChanges = false
    }

    private fun setupSwitchListeners() {
        binding.switchDeadlineReminder.setOnCheckedChangeListener { _, isChecked ->
            if (suppressChanges) return@setOnCheckedChangeListener
            userChangedSettings = true
            prefs.setDeadlineReminderEnabled(isChecked)
            PengingatScheduler.sync(this)
            persistSettings()
        }

        binding.switchPeerReview.setOnCheckedChangeListener { _, isChecked ->
            if (suppressChanges) return@setOnCheckedChangeListener
            userChangedSettings = true
            prefs.setPeerReviewEnabled(isChecked)
            persistSettings()
        }

        binding.switchSwapRequest.setOnCheckedChangeListener { _, isChecked ->
            if (suppressChanges) return@setOnCheckedChangeListener
            userChangedSettings = true
            prefs.setSwapRequestEnabled(isChecked)
            persistSettings()
        }

        binding.switchAbandonedTask.setOnCheckedChangeListener { _, isChecked ->
            if (suppressChanges) return@setOnCheckedChangeListener
            userChangedSettings = true
            prefs.setAbandonedTaskEnabled(isChecked)
            PengingatScheduler.sync(this)
            persistSettings()
        }
    }

    private fun persistSettings() {
        val snapshot = prefs.toMap()
        lifecycleScope.launch {
            runCatching { userRepository.updateNotificationSettings(snapshot) }
                .onFailure {
                    Toast.makeText(
                        this@PengaturanNotifikasiActivity,
                        FirebaseErrorMapper.message(it, "Gagal menyimpan pengaturan notifikasi"),
                        Toast.LENGTH_LONG
                    ).show()
                }
        }
    }

    private fun syncFromFirestore() {
        lifecycleScope.launch {
            runCatching { userRepository.getNotificationSettings() }
                .onSuccess { settings ->
                    if (settings.isNotEmpty() && !userChangedSettings) {
                        prefs.applyFromFirestore(settings)
                        bindSwitchesFromPrefs()
                        PengingatScheduler.sync(this@PengaturanNotifikasiActivity)
                    }
                }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

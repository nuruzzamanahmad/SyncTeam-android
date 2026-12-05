package com.edutech.syncteam.ui.main

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edutech.syncteam.R
import com.edutech.syncteam.data.model.Group
import com.edutech.syncteam.data.repository.GroupRepository
import com.edutech.syncteam.databinding.ActivityMainBinding
import com.edutech.syncteam.ui.auth.LoginActivity
import com.edutech.syncteam.ui.dialog.BottomSheetUpgradePro
import com.edutech.syncteam.utils.FirebaseErrorMapper
import com.edutech.syncteam.utils.NotifHelper
import com.edutech.syncteam.utils.NotifListener
import com.edutech.syncteam.utils.PengingatScheduler
import com.edutech.syncteam.utils.SessionManager
import com.edutech.syncteam.utils.SubscriptionManager
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var sessionManager: SessionManager
    private val groupRepository = GroupRepository()
    private val subscriptionManager = SubscriptionManager()
    private var notifListener: NotifListener? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sessionManager = SessionManager(this)

        captureInviteCodeFromIntent(intent)

        if (!sessionManager.isLoggedIn()) {
            redirectToLogin()
            return
        }

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        NotifHelper.createChannel(this)
        PengingatScheduler.sync(this)
        startNotifListener()
        setupBottomNavigation()

        if (savedInstanceState == null) {
            binding.bottomNavigation.selectedItemId = R.id.nav_beranda
        }

        processPendingInviteIfAny()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureInviteCodeFromIntent(intent)
        processPendingInviteIfAny()
    }

    /** Menyimpan kode undangan dari tautan https://syncteam.app/gabung?kode=... */
    private fun captureInviteCodeFromIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (!data.toString().contains("/gabung")) return
        val rawCode = data.getQueryParameter("kode").orEmpty()
        val code = Group.normalizeInviteCodeInput(rawCode)
        if (code.isNotBlank()) sessionManager.savePendingInviteCode(code)
    }

    private fun processPendingInviteIfAny() {
        val code = sessionManager.peekPendingInviteCode()
        if (code.isBlank()) return
        val user = sessionManager.getCachedUser()
        if (user.uid.isBlank()) return
        sessionManager.consumePendingInviteCode()

        lifecycleScope.launch {
            try {
                val user = sessionManager.getCachedUser()
                val activeGroups = runCatching { groupRepository.getMyGroups() }.getOrNull() ?: emptyList()
                val activeCount = activeGroups.count { !it.isCompleted() }
                if (!subscriptionManager.canCreateOrJoinGroup(user, activeCount)) {
                    BottomSheetUpgradePro.newInstance(
                        limitReason = "Kuota 2 kelompok gratis sudah penuh"
                    ).show(supportFragmentManager, BottomSheetUpgradePro.TAG)
                    return@launch
                }

                val group = groupRepository.joinGroupByInviteCode(
                    rawCode = code,
                    memberName = user.name.ifBlank { "Anggota" },
                    memberNimNis = user.nimNis
                )
                Toast.makeText(
                    this@MainActivity,
                    "Berhasil bergabung ke ${group.courseName.ifBlank { group.name }}",
                    Toast.LENGTH_LONG
                ).show()
                navigateToTab(R.id.nav_workspace)
            } catch (e: Exception) {
                Toast.makeText(
                    this@MainActivity,
                    FirebaseErrorMapper.message(e, "Gagal bergabung ke kelompok"),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun redirectToLogin() {
        startActivity(Intent(this, LoginActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        })
        finish()
    }

    private fun startNotifListener() {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        notifListener = NotifListener(this, uid).also { it.start(lifecycleScope) }
    }

    /** Hentikan listener notifikasi (mis. dipanggil sebelum keluar akun). */
    fun stopNotifListener() {
        notifListener?.stop()
        notifListener = null
    }

    override fun onDestroy() {
        stopNotifListener()
        super.onDestroy()
    }

    private fun setupBottomNavigation() {
        binding.bottomNavigation.setOnItemSelectedListener { item ->
            val tag = tagFor(item.itemId)
            val fragment: Fragment = supportFragmentManager.findFragmentByTag(tag) ?: when (item.itemId) {
                R.id.nav_beranda -> BerandaFragment()
                R.id.nav_workspace -> WorkspaceFragment()
                R.id.nav_aktivitas -> AktivitasFragment()
                R.id.nav_profil -> ProfilFragment()
                else -> BerandaFragment()
            }
            supportFragmentManager.beginTransaction()
                .replace(R.id.fragmentContainer, fragment, tag)
                .commit()
            true
        }
    }

    fun navigateToTab(menuItemId: Int) {
        binding.bottomNavigation.selectedItemId = menuItemId
    }

    private fun tagFor(itemId: Int): String = when (itemId) {
        R.id.nav_beranda -> "tab_beranda"
        R.id.nav_workspace -> "tab_workspace"
        R.id.nav_aktivitas -> "tab_aktivitas"
        R.id.nav_profil -> "tab_profil"
        else -> "tab_beranda"
    }
}

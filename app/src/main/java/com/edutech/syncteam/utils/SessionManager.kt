package com.edutech.syncteam.utils

import android.content.Context
import android.content.SharedPreferences
import com.edutech.syncteam.data.model.User
import com.google.firebase.auth.FirebaseAuth

class SessionManager(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveUserSession(user: User) {
        prefs.edit()
            .putString(KEY_UID, user.uid)
            .putString(KEY_NAME, user.name)
            .putString(KEY_EMAIL, user.email)
            .putString(KEY_NIM_NIS, user.nimNis)
            .putString(KEY_INSTITUTION, user.institution)
            .putString(KEY_AVATAR_URL, user.avatarUrl)
            .putString(KEY_PHOTO_BASE64, user.photoBase64)
            .putBoolean(KEY_IS_LOGGED_IN, true)
            .apply()
    }

    fun isLoggedIn(): Boolean {
        val hasFirebaseSession = runCatching { FirebaseAuth.getInstance().currentUser != null }
            .getOrDefault(false)
        return hasFirebaseSession || prefs.getBoolean(KEY_IS_LOGGED_IN, false)
    }

    fun getUid(): String {
        val firebaseUid = runCatching { FirebaseAuth.getInstance().currentUser?.uid }.getOrNull()
        return firebaseUid ?: prefs.getString(KEY_UID, "").orEmpty()
    }

    fun getCachedUser(): User {
        return User(
            uid = getUid(),
            name = prefs.getString(KEY_NAME, "").orEmpty(),
            email = prefs.getString(KEY_EMAIL, "").orEmpty(),
            nimNis = prefs.getString(KEY_NIM_NIS, "").orEmpty(),
            institution = prefs.getString(KEY_INSTITUTION, "").orEmpty(),
            avatarUrl = prefs.getString(KEY_AVATAR_URL, "").orEmpty(),
            photoBase64 = prefs.getString(KEY_PHOTO_BASE64, null)
        )
    }

    /** Hapus sesi tersimpan tanpa memanggil FirebaseAuth.signOut(). */
    fun clearCachedSession() {
        prefs.edit().clear().apply()
    }

    fun clearSession() {
        clearCachedSession()
        runCatching { FirebaseAuth.getInstance().signOut() }
    }

    /** Simpan kode undangan dari tautan agar bisa diproses setelah login. */
    fun savePendingInviteCode(code: String) {
        prefs.edit().putString(KEY_PENDING_INVITE, code).apply()
    }

    fun peekPendingInviteCode(): String =
        prefs.getString(KEY_PENDING_INVITE, "").orEmpty()

    /** Ambil sekaligus hapus kode undangan yang tertunda. */
    fun consumePendingInviteCode(): String {
        val code = peekPendingInviteCode()
        if (code.isNotBlank()) prefs.edit().remove(KEY_PENDING_INVITE).apply()
        return code
    }

    companion object {
        private const val PREFS_NAME = "syncteam_session_prefs"
        private const val KEY_UID = "uid"
        private const val KEY_NAME = "name"
        private const val KEY_EMAIL = "email"
        private const val KEY_NIM_NIS = "nim_nis"
        private const val KEY_INSTITUTION = "institution"
        private const val KEY_AVATAR_URL = "avatar_url"
        private const val KEY_PHOTO_BASE64 = "photo_base64"
        private const val KEY_IS_LOGGED_IN = "is_logged_in"
        private const val KEY_PENDING_INVITE = "pending_invite_code"
    }
}

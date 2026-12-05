package com.edutech.syncteam.utils

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.FirebaseFirestoreException

/**
 * Pemetaan error Firebase dan teknis menjadi pesan Bahasa Indonesia yang ramah pengguna.
 *
 * Pesan yang sengaja dilempar oleh repository aplikasi (IllegalStateException /
 * IllegalArgumentException, misalnya "Tugas tidak ditemukan") sudah berbahasa
 * Indonesia sehingga tetap ditampilkan apa adanya. Pesan mentah berbahasa Inggris
 * dari Firebase tidak pernah ditampilkan ke pengguna.
 */
object FirebaseErrorMapper {

    const val DEFAULT_MESSAGE = "Terjadi kesalahan. Silakan coba lagi."
    const val NETWORK_MESSAGE = "Koneksi internet bermasalah. Periksa jaringan lalu coba lagi."

    fun message(error: Throwable?, fallback: String = DEFAULT_MESSAGE): String {
        if (error == null) return fallback

        if (error is FirebaseNetworkException) return NETWORK_MESSAGE

        if (error is FirebaseAuthException) {
            return authMessage(error.errorCode, fallback)
        }

        if (error is FirebaseFirestoreException) {
            return firestoreMessage(error.code, fallback)
        }

        // Pesan dari repository aplikasi (sudah Bahasa Indonesia) dipertahankan.
        if (error is IllegalStateException || error is IllegalArgumentException) {
            val raw = error.message?.trim().orEmpty()
            if (raw.isNotBlank()) return raw
        }

        val raw = error.message?.trim().orEmpty()
        return if (isFriendlyIndonesian(raw)) raw else fallback
    }

    private fun authMessage(code: String?, fallback: String): String = when (code) {
        "ERROR_INVALID_EMAIL" -> "Format email tidak valid."
        "ERROR_WRONG_PASSWORD",
        "ERROR_INVALID_CREDENTIAL",
        "ERROR_INVALID_LOGIN_CREDENTIALS" -> "Email atau kata sandi salah."
        "ERROR_USER_NOT_FOUND" -> "Akun dengan email tersebut belum terdaftar."
        "ERROR_USER_DISABLED" -> "Akun ini dinonaktifkan. Hubungi administrator."
        "ERROR_EMAIL_ALREADY_IN_USE" -> "Email sudah terdaftar. Silakan masuk."
        "ERROR_WEAK_PASSWORD" -> "Kata sandi terlalu lemah. Gunakan minimal 6 karakter."
        "ERROR_TOO_MANY_REQUESTS" -> "Terlalu banyak percobaan. Coba lagi nanti."
        "ERROR_REQUIRES_RECENT_LOGIN" ->
            "Sesi kedaluwarsa. Silakan masuk ulang lalu coba lagi."
        "ERROR_OPERATION_NOT_ALLOWED" -> "Metode masuk ini belum diaktifkan."
        "ERROR_INVALID_ACTION_CODE",
        "ERROR_EXPIRED_ACTION_CODE" -> "Kode tidak valid atau sudah kedaluwarsa."
        "ERROR_NETWORK_REQUEST_FAILED" -> NETWORK_MESSAGE
        else -> fallback
    }

    private fun firestoreMessage(
        code: FirebaseFirestoreException.Code?,
        fallback: String
    ): String = when (code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED ->
            "Kamu tidak punya akses untuk tindakan ini."
        FirebaseFirestoreException.Code.UNAVAILABLE ->
            "Server sedang tidak dapat dihubungi. Coba lagi sebentar."
        FirebaseFirestoreException.Code.NOT_FOUND ->
            "Data yang dicari tidak ditemukan."
        FirebaseFirestoreException.Code.ALREADY_EXISTS ->
            "Data tersebut sudah ada."
        FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED ->
            "Kuota permintaan habis. Coba lagi nanti."
        FirebaseFirestoreException.Code.ABORTED ->
            "Proses terganggu. Silakan coba lagi."
        FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
            "Waktu permintaan habis. Coba lagi."
        FirebaseFirestoreException.Code.UNAUTHENTICATED ->
            "Sesi login berakhir. Silakan masuk ulang."
        else -> fallback
    }

    /**
     * Memastikan teks mentah benar-benar berbahasa Indonesia dan bebas dari
     * istilah teknis Firebase sebelum ditampilkan kepada pengguna.
     */
    private fun isFriendlyIndonesian(raw: String): Boolean {
        if (raw.isBlank()) return false
        val lower = raw.lowercase()

        val penandaAsing = listOf(
            "network error",
            "internal error",
            "permission denied",
            "missing or insufficient permissions",
            "unavailable",
            "failed to",
            "exception",
            "null pointer",
            "badly formatted",
            "no user record",
            "error:",
            "firebase",
            "firestore"
        )
        if (penandaAsing.any { lower.contains(it) }) return false

        val penandaIndonesia = listOf(
            "tidak", "belum", "gagal", "wajib", "harus", "kamu", "anda", "sudah",
            "bisa", "silakan", "kelompok", "tugas", "kode", "akun", "email", "sandi",
            "profil", "anggota", "permintaan", "koneksi", "coba", "data", "undangan",
            "ketua", "sesi", "berhasil", "diisi", "ditemukan"
        )
        return penandaIndonesia.any { lower.contains(it) }
    }
}

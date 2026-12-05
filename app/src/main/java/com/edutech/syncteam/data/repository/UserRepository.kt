package com.edutech.syncteam.data.repository

import com.edutech.syncteam.data.model.User
import com.edutech.syncteam.data.remote.FirestoreCollections
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class UserRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    private val users = db.collection(FirestoreCollections.USERS)

    fun currentUid(): String? = auth.currentUser?.uid

    fun currentEmail(): String? = auth.currentUser?.email

    suspend fun registerWithEmail(
        email: String,
        password: String,
        name: String,
        nimNis: String,
        institution: String
    ): User {
        val result = auth.createUserWithEmailAndPassword(email.trim(), password).await()
        val uid = result.user?.uid ?: error("UID tidak tersedia setelah registrasi")
        val now = System.currentTimeMillis()
        val user = User(
            uid = uid,
            name = name.trim(),
            email = email.trim(),
            nimNis = nimNis.trim(),
            institution = institution.trim(),
            createdAt = now,
            updatedAt = now
        )
        users.document(uid).set(user).await()
        return user
    }

    suspend fun loginWithEmail(email: String, password: String): User {
        val result = auth.signInWithEmailAndPassword(email.trim(), password).await()
        val uid = result.user?.uid ?: error("UID tidak tersedia setelah login")
        return getUser(uid) ?: run {
            val now = System.currentTimeMillis()
            val fallback = User(
                uid = uid,
                name = result.user?.displayName.orEmpty(),
                email = result.user?.email ?: email.trim(),
                createdAt = now,
                updatedAt = now
            )
            users.document(uid).set(fallback).await()
            fallback
        }
    }

    suspend fun signInWithGoogleIdToken(idToken: String): User {
        val credential = com.google.firebase.auth.GoogleAuthProvider.getCredential(idToken, null)
        val result = auth.signInWithCredential(credential).await()
        val firebaseUser = result.user ?: error("Akun Google tidak valid")
        val uid = firebaseUser.uid
        val existing = getUser(uid)
        if (existing != null) {
            val updated = existing.copy(
                name = existing.name.ifBlank { firebaseUser.displayName.orEmpty() },
                email = existing.email.ifBlank { firebaseUser.email.orEmpty() },
                avatarUrl = existing.avatarUrl.ifBlank { firebaseUser.photoUrl?.toString().orEmpty() },
                updatedAt = System.currentTimeMillis()
            )
            users.document(uid).set(updated, SetOptions.merge()).await()
            return updated
        }
        val now = System.currentTimeMillis()
        val user = User(
            uid = uid,
            name = firebaseUser.displayName.orEmpty(),
            email = firebaseUser.email.orEmpty(),
            avatarUrl = firebaseUser.photoUrl?.toString().orEmpty(),
            createdAt = now,
            updatedAt = now
        )
        users.document(uid).set(user).await()
        return user
    }

    suspend fun getUser(uid: String): User? {
        val snap = users.document(uid).get().await()
        return snap.toObject(User::class.java)?.copy(uid = uid)
    }

    suspend fun ensureUserDocument(): User? {
        val uid = currentUid() ?: return null
        val existing = getUser(uid)
        if (existing != null) return existing
        val firebaseUser = auth.currentUser ?: return null
        val now = System.currentTimeMillis()
        val user = User(
            uid = uid,
            name = firebaseUser.displayName.orEmpty(),
            email = firebaseUser.email.orEmpty(),
            avatarUrl = firebaseUser.photoUrl?.toString().orEmpty(),
            createdAt = now,
            updatedAt = now
        )
        users.document(uid).set(user).await()
        return user
    }

    fun observeUser(uid: String): Flow<User?> = callbackFlow {
        val reg = users.document(uid).addSnapshotListener { snap, err ->
            if (err != null) {
                close()
                return@addSnapshotListener
            }
            trySend(snap?.toObject(User::class.java)?.copy(uid = uid))
        }
        awaitClose { reg.remove() }
    }

    suspend fun sendPasswordReset(email: String) {
        auth.sendPasswordResetEmail(email.trim()).await()
    }

    suspend fun updateProfile(user: User) {
        val uid = currentUid() ?: error("Belum login")
        val payload = user.copy(uid = uid, updatedAt = System.currentTimeMillis())
        // rules require request.resource.data.uid == uid
        users.document(uid).set(payload, SetOptions.merge()).await()
    }

    /**
     * Memperbarui status langganan (plan), masa berakhir, dan status uji coba
     * tanpa menimpa field statistik profil lainnya.
     */
    suspend fun updateSubscriptionState(
        plan: String,
        subscriptionExpiresAt: Long?,
        hasUsedTrial: Boolean
    ) {
        val uid = currentUid() ?: error("Belum login")
        val payload = mapOf(
            FirestoreCollections.SubscriptionFields.PLAN to plan,
            FirestoreCollections.SubscriptionFields.SUBSCRIPTION_EXPIRES_AT to subscriptionExpiresAt,
            FirestoreCollections.SubscriptionFields.HAS_USED_TRIAL to hasUsedTrial,
            FirestoreCollections.UserFields.UPDATED_AT to System.currentTimeMillis()
        )
        users.document(uid).set(payload, SetOptions.merge()).await()
    }

    /**
     * Hanya menulis field profil dasar agar nilai statistik (poin, jumlah tugas
     * selesai, dsb.) tidak ikut tertimpa nilai default.
     */
    suspend fun updateBasicProfile(
        name: String,
        nimNis: String,
        institution: String,
        photoBase64: String? = null
    ): User {
        val uid = currentUid() ?: error("Belum login")
        val now = System.currentTimeMillis()
        val payload = mutableMapOf<String, Any>(
            FirestoreCollections.UserFields.UID to uid,
            FirestoreCollections.UserFields.NAME to name.trim(),
            FirestoreCollections.UserFields.NIM_NIS to nimNis.trim(),
            FirestoreCollections.UserFields.INSTITUTION to institution.trim(),
            FirestoreCollections.UserFields.UPDATED_AT to now
        )
        // Foto hanya ditulis jika pengguna memilih foto baru; kalau tidak, foto lama tetap aman.
        if (!photoBase64.isNullOrBlank()) {
            payload[FirestoreCollections.UserFields.PHOTO_BASE64] = photoBase64
        }
        users.document(uid).set(payload, SetOptions.merge()).await()
        val firebaseUser = auth.currentUser
        return User(
            uid = uid,
            name = name.trim(),
            email = firebaseUser?.email.orEmpty(),
            nimNis = nimNis.trim(),
            institution = institution.trim(),
            avatarUrl = firebaseUser?.photoUrl?.toString().orEmpty(),
            updatedAt = now,
            photoBase64 = photoBase64
        )
    }

    suspend fun getNotificationSettings(): Map<String, Boolean> {
        val uid = currentUid() ?: return emptyMap()
        val snapshot = users.document(uid).get().await()
        val raw = snapshot.get(FirestoreCollections.UserFields.NOTIFICATION_SETTINGS) as? Map<*, *>
            ?: return emptyMap()
        return raw.entries.mapNotNull { entry ->
            val key = entry.key as? String ?: return@mapNotNull null
            val value = entry.value as? Boolean ?: return@mapNotNull null
            key to value
        }.toMap()
    }

    suspend fun updateNotificationSettings(settings: Map<String, Boolean>) {
        val uid = currentUid() ?: error("Belum login")
        val payload = mapOf(
            FirestoreCollections.UserFields.NOTIFICATION_SETTINGS to settings,
            FirestoreCollections.UserFields.UPDATED_AT to System.currentTimeMillis()
        )
        users.document(uid).set(payload, SetOptions.merge()).await()
    }

    fun signOut() {
        auth.signOut()
    }
}

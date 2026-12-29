package com.formulae.chef.services.persistence

import com.formulae.chef.feature.model.UserProfile
import com.google.firebase.firestore.FirebaseFirestore
import java.time.Instant
import kotlinx.coroutines.tasks.await

class ProfileRepositoryImpl(
    private val firestore: FirebaseFirestore = FirebaseInstance.firestore
) : ProfileRepository {
    private fun profile(uid: String) = firestore.collection(FirestorePaths.PROFILES).document(uid)

    override suspend fun loadDisplayName(uid: String): String? =
        profile(uid).get().await().toObject(UserProfile::class.java)?.displayName?.takeIf { it.isNotBlank() }

    // A plain set(): the rules allow exactly the fields of UserProfile.
    override suspend fun saveDisplayName(uid: String, displayName: String) {
        profile(uid).set(UserProfile(displayName, updatedAt = Instant.now().toString())).await()
    }

    override suspend fun removeDisplayName(uid: String) {
        profile(uid).delete().await()
    }
}

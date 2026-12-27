package com.formulae.chef.services.authentication

import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.flow.Flow

interface UserSessionService {
    val currentUser: Flow<FirebaseUser?>
    var anonymousSession: Boolean
    suspend fun signInEmailPassword(email: String, password: String): FirebaseUser?
    suspend fun sendPasswordResetEmail(email: String)
    suspend fun signInUid(uid: String): FirebaseUser?
    suspend fun createUser(email: String, password: String): FirebaseUser
    fun signOut()

    /**
     * Confirms the signed-in user's password and mints a new ID token, which the backend requires
     * for account deletion.
     */
    suspend fun reauthenticate(password: String)
}

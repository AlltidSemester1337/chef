package com.formulae.chef.services.persistence

/** Public display names, `profiles/{uid}`. All functions throw when the server rejects or cannot be read. */
interface ProfileRepository {
    /** Null when the user has no name. */
    suspend fun loadDisplayName(uid: String): String?

    /** Returns only when the server has the name; offline it waits, so give it a time limit. */
    suspend fun saveDisplayName(uid: String, displayName: String)

    /** Like [saveDisplayName], returns only when the server has removed it. */
    suspend fun removeDisplayName(uid: String)
}

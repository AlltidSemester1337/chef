package com.formulae.chef.services.persistence

import android.content.Context
import com.formulae.chef.feature.useraccount.LocalAccountData
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

private const val PREFS = "account"
private const val CLEAR_CACHE = "clear_firestore_cache"
private const val PENDING_WRITES_TIMEOUT_MS = 10_000L

class FirestoreLocalAccountData(
    private val context: Context,
    private val applicationScope: CoroutineScope
) : LocalAccountData {

    override suspend fun finishPendingWrites() {
        applicationScope.coroutineContext.cancelChildren()
        withTimeoutOrNull(PENDING_WRITES_TIMEOUT_MS) {
            FirebaseInstance.firestore.waitForPendingWrites().await()
        } ?: throw IOException("Pending writes did not reach the server")
    }

    // Firestore can only clear its cache before it is first used, hence at the next app start.
    override fun scheduleCacheClear() {
        preferences(context).edit().putBoolean(CLEAR_CACHE, true).apply()
    }

    companion object {
        /** Call at app start, before anything else uses Firestore. */
        fun clearCacheIfScheduled(context: Context) {
            val preferences = preferences(context)
            if (!preferences.getBoolean(CLEAR_CACHE, false)) return
            // Fails if Firestore is already running (activity recreated); the flag then stays.
            FirebaseInstance.firestore.clearPersistence().addOnSuccessListener {
                preferences.edit().remove(CLEAR_CACHE).apply()
            }
        }

        private fun preferences(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }
}

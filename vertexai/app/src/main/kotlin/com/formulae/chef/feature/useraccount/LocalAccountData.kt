package com.formulae.chef.feature.useraccount

/** What the device itself holds for the signed-in account. Seam for ViewModel tests. */
interface LocalAccountData {
    /**
     * Stops background work that saves user data and waits until writes already made have reached
     * the server, so that none of them lands after the account is deleted.
     *
     * @throws java.io.IOException if the server cannot be reached.
     */
    suspend fun finishPendingWrites()

    /** Removes the locally cached copy of the user's data. */
    fun scheduleCacheClear()
}

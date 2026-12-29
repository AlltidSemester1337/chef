package com.formulae.chef.services.persistence

import java.io.IOException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay

class FakeProfileRepository(names: Map<String, String> = emptyMap()) : ProfileRepository {
    val names = names.toMutableMap()

    /** The uids read, in order. */
    val reads = mutableListOf<String>()
    var failReads = false
    var failWrites = false
    var offline = false
    var readDelayMs: Map<String, Long> = emptyMap()

    override suspend fun loadDisplayName(uid: String): String? {
        reads += uid
        readDelayMs[uid]?.let { delay(it) }
        if (failReads) throw IOException("read failed")
        return names[uid]
    }

    override suspend fun saveDisplayName(uid: String, displayName: String) = write { names[uid] = displayName }

    override suspend fun removeDisplayName(uid: String) = write { names.remove(uid) }

    private suspend fun write(change: () -> Unit) {
        if (failWrites) throw IOException("write failed")
        if (offline) awaitCancellation()
        change()
    }
}

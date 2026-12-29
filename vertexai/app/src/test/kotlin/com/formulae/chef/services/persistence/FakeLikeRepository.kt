package com.formulae.chef.services.persistence

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred

class FakeLikeRepository : LikeRepository {
    /** recipeId to the uids that like it. */
    val likes = mutableMapOf<String, MutableSet<String>>()

    val countReads = mutableListOf<String>()
    val markReads = mutableListOf<String>()

    /** The values asked for, in order. */
    val writes = mutableListOf<Boolean>()
    var failReads = false
    var failWrites = false

    /** While set and not completed, writes wait, as on a slow network. */
    var writeGate: CompletableDeferred<Unit>? = null

    fun like(recipeId: String, vararg uids: String) {
        likes.getOrPut(recipeId) { mutableSetOf() } += uids
    }

    override suspend fun loadCount(recipeId: String): Int {
        countReads += recipeId
        if (failReads) throw IOException("read failed")
        return likes[recipeId]?.size ?: 0
    }

    override suspend fun isLiked(uid: String, recipeId: String): Boolean {
        markReads += recipeId
        if (failReads) throw IOException("read failed")
        return uid in likes[recipeId].orEmpty()
    }

    override suspend fun setLiked(uid: String, recipeId: String, liked: Boolean): Int {
        writes += liked
        writeGate?.await()
        if (failWrites) throw IOException("write failed")
        val uids = likes.getOrPut(recipeId) { mutableSetOf() }
        if (liked) uids += uid else uids -= uid
        return uids.size
    }
}

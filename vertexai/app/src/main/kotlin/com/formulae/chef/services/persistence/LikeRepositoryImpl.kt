package com.formulae.chef.services.persistence

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await

class LikeRepositoryImpl(
    private val firestore: FirebaseFirestore = FirebaseInstance.firestore
) : LikeRepository {
    private fun counter(recipeId: String) = firestore.collection(FirestorePaths.RECIPE_LIKES).document(recipeId)

    private fun mark(uid: String, recipeId: String) =
        firestore.userCollection(uid, FirestorePaths.RECIPE_LIKES).document(recipeId)

    override suspend fun loadCount(recipeId: String): Int =
        counter(recipeId).get().await().getLong(COUNT)?.toInt() ?: 0

    override suspend fun isLiked(uid: String, recipeId: String): Boolean =
        mark(uid, recipeId).get().await().exists()

    // The rules check the counter against the latest one, before the SDK can see that another like
    // overtook this transaction. The SDK does not retry a refusal, so it is done here.
    override suspend fun setLiked(uid: String, recipeId: String, liked: Boolean): Int {
        var attempt = 1
        while (true) {
            try {
                return write(uid, recipeId, liked)
            } catch (e: FirebaseFirestoreException) {
                if (e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED || attempt >= MAX_ATTEMPTS) throw e
                delay(Random.nextLong(MAX_BACKOFF_STEP_MS) * attempt)
                attempt++
            }
        }
    }

    // A transaction, not a batch: offline it fails at once instead of being queued and rejected later.
    private suspend fun write(uid: String, recipeId: String, liked: Boolean): Int {
        val markRef = mark(uid, recipeId)
        val counterRef = counter(recipeId)
        return firestore.runTransaction { transaction ->
            val hasMark = transaction.get(markRef).exists()
            val count = transaction.get(counterRef).getLong(COUNT)?.toInt()
            when {
                hasMark == liked -> count ?: 0
                liked -> {
                    val newCount = (count ?: 0) + 1
                    transaction.set(markRef, mapOf(CREATED_AT to FieldValue.serverTimestamp()))
                    transaction.set(counterRef, mapOf(COUNT to newCount))
                    newCount
                }
                else -> {
                    transaction.delete(markRef)
                    // A missing counter means that the recipe was deleted; the mark is removed alone.
                    val newCount = ((count ?: 0) - 1).coerceAtLeast(0)
                    if (count != null) {
                        if (newCount == 0) {
                            transaction.delete(counterRef)
                        } else {
                            transaction.set(counterRef, mapOf(COUNT to newCount))
                        }
                    }
                    newCount
                }
            }
        }.await()
    }

    private companion object {
        const val COUNT = "count"
        const val CREATED_AT = "createdAt"
        const val MAX_ATTEMPTS = 5
        const val MAX_BACKOFF_STEP_MS = 150L
    }
}

package com.formulae.chef.services.persistence

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.formulae.chef.services.persistence.FirestoreEmulator.signInAsNewUser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Likes against the Firestore emulator with production rules. See [FirestoreEmulator]. */
@RunWith(AndroidJUnit4::class)
class LikeRepositoryImplIntegrationTest {
    private val repository get() = LikeRepositoryImpl(FirestoreEmulator.firestore)

    // Seeded without an owner, which anyone may like.
    private suspend fun seedSharedRecipe(): String {
        val id = "liked-${System.nanoTime()}"
        FirestoreEmulator.seedBypassingRules("recipes", id, """{"isFavourite":{"booleanValue":true}}""")
        return id
    }

    @Test
    fun likeAndUnlike_keepTheCountAndTheMark() = runBlocking {
        val uid = signInAsNewUser()
        val recipeId = seedSharedRecipe()
        assertEquals(0, repository.loadCount(recipeId))
        assertFalse(repository.isLiked(uid, recipeId))

        assertEquals(1, repository.setLiked(uid, recipeId, true))
        assertEquals(1, repository.setLiked(uid, recipeId, true))
        assertTrue(repository.isLiked(uid, recipeId))

        val other = signInAsNewUser()
        assertEquals(2, repository.setLiked(other, recipeId, true))
        assertEquals(1, repository.setLiked(other, recipeId, false))
        assertEquals(1, repository.setLiked(other, recipeId, false))
        assertEquals(1, repository.loadCount(recipeId))
    }
}

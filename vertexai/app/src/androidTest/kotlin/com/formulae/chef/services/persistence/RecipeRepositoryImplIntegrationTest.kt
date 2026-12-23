package com.formulae.chef.services.persistence

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.formulae.chef.feature.model.Difficulty
import com.formulae.chef.feature.model.Ingredient
import com.formulae.chef.feature.model.Nutrient
import com.formulae.chef.feature.model.Recipe
import com.formulae.chef.services.persistence.FirestoreEmulator.awaitCondition
import com.formulae.chef.services.persistence.FirestoreEmulator.signInAsNewUser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** [RecipeRepositoryImpl] against the Firestore emulator with production rules. See [FirestoreEmulator]. */
@RunWith(AndroidJUnit4::class)
class RecipeRepositoryImplIntegrationTest {
    private companion object {
        // The only image URL form the rules accept for new recipes (see firestore.rules).
        const val IMAGE_URL = "https://firebasestorage.googleapis.com/v0/b/" +
            "idyllic-bloom-425307-r6.firebasestorage.app/o/recipes%2F0b7d8a3e-5c1f-4e2a-9d6b-1f2e3d4c5b6a.jpg?alt=media"
    }

    private lateinit var repository: RecipeRepositoryImpl

    @Before
    fun setup() {
        repository = RecipeRepositoryImpl(firestore = FirestoreEmulator.firestore)
    }

    private suspend fun awaitRecipe(id: String) = awaitCondition({ repository.getRecipeById(id) }) { it != null }

    // The community query reads the newest recipes of all users, so earlier runs would push these out.
    @Before
    fun clearDocuments() = runBlocking { FirestoreEmulator.clearDocuments() }

    @Test
    fun saveRecipe_assignsIdAndPersistsAllFields() = runBlocking {
        val uid = signInAsNewUser()
        val recipe = Recipe(
            id = "recipe-$uid",
            uid = uid,
            title = "Pasta Carbonara",
            summary = "Classic Italian pasta",
            difficulty = Difficulty.MEDIUM,
            isFavourite = true,
            updatedAt = "2025-02-12T13:58:18.650Z",
            ingredients = listOf(Ingredient(name = "Flour", quantity = "1/2", unit = "g")),
            instructions = listOf("Mix", "Bake"),
            nutrientsPerServing = listOf(Nutrient(name = "Calories", quantity = "300", unit = "kcal")),
            tags = listOf("italian", "weeknight"),
            imageUrl = IMAGE_URL
        )

        repository.saveRecipe(recipe)
        val loaded = awaitRecipe("recipe-$uid")!!

        assertEquals("recipe-$uid", loaded.id)
        assertEquals(uid, loaded.uid)
        assertEquals("Pasta Carbonara", loaded.title)
        assertEquals(Difficulty.MEDIUM, loaded.difficulty)
        assertTrue(loaded.isFavourite)
        assertEquals("2025-02-12T13:58:18.650Z", loaded.updatedAt)
        assertEquals("1/2", loaded.ingredients[0].quantity)
        assertEquals(listOf("Mix", "Bake"), loaded.instructions)
        assertEquals("kcal", loaded.nutrientsPerServing!![0].unit)
        assertEquals(listOf("italian", "weeknight"), loaded.tags)
        assertEquals(IMAGE_URL, loaded.imageUrl)
    }

    @Test
    fun loadRecipes_skipMalformedDocuments_insteadOfFailingTheWholeList() = runBlocking {
        val uid = signInAsNewUser()
        repository.saveRecipe(Recipe(id = "good-$uid", uid = uid, title = "Good", isFavourite = true))
        assertNotNull(awaitRecipe("good-$uid"))
        // Wrong types (title is a number, ingredients a string) — the rules reject this today, but
        // older documents or Admin SDK writes could still look like this.
        FirestoreEmulator.seedBypassingRules(
            "recipes",
            "bad-$uid",
            """{"id":{"stringValue":"bad-$uid"},"uid":{"stringValue":"$uid"},""" +
                """"title":{"integerValue":"42"},"ingredients":{"stringValue":"x"}}"""
        )

        assertEquals(listOf("good-$uid"), repository.loadUserRecipes(uid).map { it.id })
        assertTrue(repository.loadCommunityRecipes(limit = 100).recipes.any { it.id == "good-$uid" })
        assertNull(repository.getRecipeById("bad-$uid"))
    }

    @Test
    fun saveRecipe_withoutUpdatedAt_isStampedSoTheRulesAcceptIt() = runBlocking {
        val uid = signInAsNewUser()
        repository.saveRecipe(Recipe(id = "stamp-$uid", uid = uid, title = "No timestamp"))

        assertTrue(awaitRecipe("stamp-$uid")!!.updatedAt.isNotBlank())
    }

    @Test
    fun saveRecipe_withoutId_generatesOne() = runBlocking {
        val uid = signInAsNewUser()
        repository.saveRecipe(Recipe(uid = uid, title = "No id"))

        val mine = awaitCondition({ repository.loadUserRecipes(uid) }) { it.size == 1 }
        assertNotNull(mine.single().id)
    }

    @Test
    fun saveRecipe_withExistingId_overwritesWithoutDuplicate_andRemoveDeletes() = runBlocking {
        val uid = signInAsNewUser()
        repository.saveRecipe(Recipe(id = "fixed-$uid", uid = uid, title = "v1"))
        awaitRecipe("fixed-$uid")
        repository.saveRecipe(Recipe(id = "fixed-$uid", uid = uid, title = "v2"))

        val mine = awaitCondition({ repository.loadUserRecipes(uid) }) { it.singleOrNull()?.title == "v2" }
        assertEquals(1, mine.size)

        repository.removeRecipe("fixed-$uid")
        assertNull(awaitCondition({ repository.getRecipeById("fixed-$uid") }) { it == null })
    }

    @Test
    fun loadUserRecipes_returnsOnlyThatUsersRecipes_andCommunityIncludesOthers() = runBlocking {
        val alice = signInAsNewUser()
        repository.saveRecipe(Recipe(id = "a1-$alice", uid = alice, title = "Alice 1", isFavourite = true))
        repository.saveRecipe(Recipe(id = "a2-$alice", uid = alice, title = "Alice 2", isFavourite = true))
        awaitRecipe("a2-$alice")
        assertEquals(listOf("Alice 1", "Alice 2"), repository.loadUserRecipes(alice).map { it.title }.sorted())

        val bob = signInAsNewUser()
        repository.saveRecipe(Recipe(id = "b1-$bob", uid = bob, title = "Bob 1", isFavourite = true))
        awaitRecipe("b1-$bob")

        assertEquals(listOf("Bob 1"), repository.loadUserRecipes(bob).map { it.title })
        val allIds = repository.loadCommunityRecipes(limit = 100).recipes.map { it.id }
        assertTrue(allIds.containsAll(listOf("a1-$alice", "a2-$alice", "b1-$bob")))
    }

    @Test
    fun removeRecipeUid_orphansRecipe_whichStillLoadsWithoutCrashing() = runBlocking {
        val uid = signInAsNewUser()
        repository.saveRecipe(Recipe(id = "orphan-$uid", uid = uid, title = "Shared", isFavourite = true))
        awaitRecipe("orphan-$uid")

        repository.removeRecipeUid("orphan-$uid")

        val orphan = awaitCondition({ repository.getRecipeById("orphan-$uid") }) { it?.uid == "" }!!
        assertEquals("", orphan.uid)
        assertTrue(repository.loadUserRecipes(uid).none { it.id == "orphan-$uid" })
        // Regression: an explicit `uid: null` would make toObject() throw for the whole query.
        assertTrue(repository.loadCommunityRecipes(limit = 100).recipes.any { it.id == "orphan-$uid" })
    }

    @Test
    fun loadRecipes_areSortedNewestFirst_andLimited() = runBlocking {
        val uid = signInAsNewUser()
        fun recipe(name: String, updatedAt: String, isFavourite: Boolean = true) =
            Recipe(id = "$name-$uid", uid = uid, title = name, updatedAt = updatedAt, isFavourite = isFavourite)
        repository.saveRecipe(recipe("early", "2026-01-01T00:00:00Z"))
        repository.saveRecipe(recipe("late", "2026-02-01T00:00:00Z"))
        repository.saveRecipe(recipe("private", "2026-03-01T00:00:00Z", isFavourite = false))

        val mine = awaitCondition({ repository.loadUserRecipes(uid) }) { it.size == 3 }
        assertEquals(listOf("private", "late", "early"), mine.map { it.title })
        assertEquals(listOf("late", "early"), repository.loadUserFavourites(uid, limit = 5).map { it.title })
        assertEquals(listOf("late"), repository.loadUserFavourites(uid, limit = 1).map { it.title })
        val community = repository.loadCommunityRecipes(limit = 100).recipes.filter { it.uid == uid }
        assertEquals(listOf("late", "early"), community.map { it.title })
        assertEquals(1, repository.loadCommunityRecipes(limit = 1).recipes.size)
    }

    @Test
    fun loadCommunityRecipes_pagesWithoutGapsOrRepeats_evenForEqualTimes() = runBlocking {
        val uid = signInAsNewUser()
        // Three share one time, and the pages of two split them.
        val times = listOf("05", "04", "04", "04", "03").map { "2026-10-${it}T00:00:00Z" }
        times.forEachIndexed { i, time ->
            repository.saveRecipe(
                Recipe(id = "p$i-$uid", uid = uid, title = "Page $i", updatedAt = time, isFavourite = true)
            )
        }
        awaitCondition({ repository.loadUserRecipes(uid) }) { it.size == times.size }

        val seen = mutableListOf<String?>()
        var after: PageCursor? = null
        do {
            val page = repository.loadCommunityRecipes(limit = 2, after = after)
            seen += page.recipes.map { it.id }
            after = page.next
        } while (after != null)

        assertEquals("no recipe twice", seen.size, seen.toSet().size)
        val expected = times.indices.map { "p$it-$uid" }
        assertEquals(expected.toSet(), seen.filter { it in expected }.toSet())
    }
}

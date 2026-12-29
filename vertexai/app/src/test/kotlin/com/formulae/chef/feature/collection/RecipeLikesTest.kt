package com.formulae.chef.feature.collection

import com.formulae.chef.feature.model.Recipe
import com.formulae.chef.services.persistence.FakeLikeRepository
import com.formulae.chef.services.persistence.FakeProfileRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Likes on the recipe screen (CHE-101). */
@OptIn(ExperimentalCoroutinesApi::class)
class RecipeLikesTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeLikeRepository()

    private val soup = Recipe(id = "1", uid = "anna", title = "Soup", isFavourite = true)
    private val stew = Recipe(id = "2", uid = "anna", title = "Stew", isFavourite = true)

    @Before
    fun setup() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(uid: String? = "me") = CollectionViewModel(
        FakeRecipeRepository(listOf(soup, stew)),
        FakeRecipeListRepository(),
        FakeRecipeVariantRepository(),
        FakeProfileRepository(),
        repository
    ).apply { setCurrentUser(uid) }

    private fun TestScope.open(recipe: Recipe = soup, viewModel: CollectionViewModel = viewModel()) =
        viewModel.also {
            it.onRecipeSelected(recipe)
            advanceUntilIdle()
        }

    private val CollectionViewModel.like get() = likes.state.value

    @Test
    fun `another user's shared recipe shows the count and can be liked`() = runTest(dispatcher) {
        repository.like("1", "bo", "cleo")

        assertEquals(RecipeLikeState(count = 2, isLiked = false, canLike = true), open().like)
    }

    @Test
    fun `a recipe the user has liked shows as liked`() = runTest(dispatcher) {
        repository.like("1", "me", "bo")

        assertEquals(RecipeLikeState(count = 2, isLiked = true, canLike = true), open().like)
    }

    @Test
    fun `a recipe without an owner can be liked`() = runTest(dispatcher) {
        assertTrue(open(soup.copyOf(uid = "")).like!!.canLike)
    }

    @Test
    fun `the own recipe shows only the count, with one read`() = runTest(dispatcher) {
        repository.like("1", "bo")
        val viewModel = open(viewModel = viewModel("anna"))

        assertEquals(RecipeLikeState(count = 1, isLiked = false, canLike = false), viewModel.like)
        assertEquals(listOf("1"), repository.countReads)
        assertEquals(emptyList<String>(), repository.markReads)

        viewModel.likes.onToggle()
        advanceUntilIdle()

        assertEquals(emptyList<Boolean>(), repository.writes)
    }

    @Test
    fun `an opened recipe of someone else costs two reads`() = runTest(dispatcher) {
        open()

        assertEquals(1, repository.countReads.size + repository.markReads.size - 1)
    }

    @Test
    fun `a recipe that is not shared reads and shows nothing`() = runTest(dispatcher) {
        val viewModel = open(soup.copyOf(isFavourite = false))

        assertNull(viewModel.like)
        assertEquals(emptyList<String>(), repository.countReads + repository.markReads)
    }

    @Test
    fun `a signed-out user sees nothing`() = runTest(dispatcher) {
        val viewModel = open(viewModel = viewModel(uid = null))

        assertNull(viewModel.like)
        assertEquals(emptyList<String>(), repository.countReads)
    }

    @Test
    fun `a failed load shows nothing`() = runTest(dispatcher) {
        repository.failReads = true

        assertNull(open().like)
    }

    @Test
    fun `likes are loaded when the user is known only after the recipe is open`() = runTest(dispatcher) {
        repository.like("1", "me")
        val viewModel = open(viewModel = viewModel(uid = null))

        viewModel.setCurrentUser("me")
        advanceUntilIdle()

        assertTrue(viewModel.like!!.isLiked)
    }

    @Test
    fun `closing the recipe clears the likes`() = runTest(dispatcher) {
        val viewModel = open()

        viewModel.clearSelectedRecipe()

        assertNull(viewModel.like)
    }

    @Test
    fun `a tap shows at once, before the write is done`() = runTest(dispatcher) {
        repository.like("1", "bo")
        repository.writeGate = CompletableDeferred()
        val viewModel = open()

        viewModel.likes.onToggle()

        assertEquals(RecipeLikeState(count = 2, isLiked = true, canLike = true), viewModel.like)
    }

    @Test
    fun `like and unlike are saved`() = runTest(dispatcher) {
        val viewModel = open()

        viewModel.likes.onToggle()
        advanceUntilIdle()
        assertEquals(setOf("me"), repository.likes["1"])

        viewModel.likes.onToggle()
        advanceUntilIdle()
        assertEquals(emptySet<String>(), repository.likes["1"])
        assertEquals(RecipeLikeState(count = 0, isLiked = false, canLike = true), viewModel.like)
    }

    @Test
    fun `the count from the server replaces the guess`() = runTest(dispatcher) {
        val viewModel = open()
        repository.like("1", "bo", "cleo")

        viewModel.likes.onToggle()
        advanceUntilIdle()

        assertEquals(3, viewModel.like!!.count)
    }

    @Test
    fun `a failed write is rolled back and reported once`() = runTest(dispatcher) {
        repository.like("1", "bo")
        repository.failWrites = true
        val viewModel = open()

        viewModel.likes.onToggle()
        advanceUntilIdle()

        assertEquals(RecipeLikeState(count = 1, isLiked = false, canLike = true), viewModel.like)
        assertTrue(viewModel.likes.saveFailed.value)

        viewModel.likes.onSaveFailureShown()
        assertFalse(viewModel.likes.saveFailed.value)
    }

    @Test
    fun `a tap after a failed write tries again`() = runTest(dispatcher) {
        repository.failWrites = true
        val viewModel = open()
        viewModel.likes.onToggle()
        advanceUntilIdle()

        repository.failWrites = false
        viewModel.likes.onToggle()
        advanceUntilIdle()

        assertEquals(setOf("me"), repository.likes["1"])
    }

    @Test
    fun `fast taps run one write at a time and end on the last one`() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        repository.writeGate = gate
        val viewModel = open()

        repeat(3) {
            viewModel.likes.onToggle()
            advanceUntilIdle()
        }
        assertEquals(listOf(true), repository.writes)
        assertEquals(RecipeLikeState(count = 1, isLiked = true, canLike = true), viewModel.like)

        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf(true), repository.writes)
        assertEquals(1, viewModel.like!!.count)
    }

    @Test
    fun `an even number of fast taps undoes the write under way`() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        repository.writeGate = gate
        val viewModel = open()

        viewModel.likes.onToggle()
        advanceUntilIdle()
        viewModel.likes.onToggle()
        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf(true, false), repository.writes)
        assertEquals(RecipeLikeState(count = 0, isLiked = false, canLike = true), viewModel.like)
    }

    @Test
    fun `reopening a recipe during a write keeps the tap and starts no second write`() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        repository.writeGate = gate
        val viewModel = open()
        viewModel.likes.onToggle()
        advanceUntilIdle()

        open(stew, viewModel)
        assertFalse(viewModel.like!!.isLiked)
        open(soup, viewModel)

        assertTrue(viewModel.like!!.isLiked)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf(true), repository.writes)
    }

    @Test
    fun `a write that finishes after another recipe is opened does not change it`() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        repository.writeGate = gate
        val viewModel = open()
        viewModel.likes.onToggle()
        advanceUntilIdle()

        open(stew, viewModel)
        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(RecipeLikeState(count = 0, isLiked = false, canLike = true), viewModel.like)
        assertEquals(setOf("me"), repository.likes["1"])
    }
}

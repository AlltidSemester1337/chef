package com.formulae.chef.feature.collection

import com.formulae.chef.feature.collection.CollectionViewModel.SaveMessage
import com.formulae.chef.feature.model.Recipe
import com.formulae.chef.feature.model.savedCopyId
import com.formulae.chef.services.persistence.FakeProfileRepository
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private const val ME = "me"

@OptIn(ExperimentalCoroutinesApi::class)
class SaveRecipeTest {

    private val dispatcher = StandardTestDispatcher()
    private val original = Recipe(id = "original", uid = "other", title = "Soup", isFavourite = true)
    private val copyId = savedCopyId(ME, "original")
    private val repository = FakeRecipeRepository(listOf(original))
    private val profiles = FakeProfileRepository()

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.signedInViewModel(uid: String? = ME): CollectionViewModel {
        val viewModel =
            CollectionViewModel(repository, FakeRecipeListRepository(), FakeRecipeVariantRepository(), profiles)
        viewModel.setCurrentUser(uid)
        advanceUntilIdle()
        return viewModel
    }

    private val CollectionViewModel.copies get() = uiState.value.savedCopies

    @Test
    fun `a saved copy is shown at once and written as the user's own recipe`() = runTest(dispatcher) {
        val viewModel = signedInViewModel()

        viewModel.onBookmarkClick(original)

        assertEquals(copyId, viewModel.copies["original"]?.id)
        assertTrue(viewModel.uiState.value.recipes.any { it.id == copyId && it.uid == ME && it.isFavourite })
        advanceUntilIdle()
        assertEquals(listOf(copyId), repository.savedCopies.map { it.id })
        assertNull(viewModel.saveMessage.value)
    }

    @Test
    fun `a double tap saves once and does not remove`() = runTest(dispatcher) {
        val viewModel = signedInViewModel()

        viewModel.onBookmarkClick(original)
        viewModel.onBookmarkClick(original)
        advanceUntilIdle()

        assertEquals(1, repository.savedCopies.size)
        assertTrue(repository.removedRecipeIds.isEmpty())
        assertEquals(1, viewModel.copies.size)
    }

    @Test
    fun `after a restart the recipe is known to be saved`() = runTest(dispatcher) {
        signedInViewModel().onBookmarkClick(original)
        advanceUntilIdle()

        val restarted = signedInViewModel()

        assertEquals(copyId, restarted.copies["original"]?.id)
        assertEquals(1, repository.savedCopies.size)
    }

    @Test
    fun `a reload does not drop a copy saved here`() = runTest(dispatcher) {
        val viewModel = signedInViewModel()
        viewModel.onCollectionShown()
        viewModel.onBookmarkClick(original)
        advanceUntilIdle()

        repository.recipes = listOf(original)
        viewModel.onCollectionShown()
        advanceUntilIdle()

        assertEquals(setOf("original"), viewModel.copies.keys)
    }

    @Test
    fun `a failed save is taken back, reported and can be tried again`() = runTest(dispatcher) {
        val viewModel = signedInViewModel()
        repository.failSaving = true

        viewModel.onBookmarkClick(original)
        advanceUntilIdle()

        assertTrue(viewModel.copies.isEmpty())
        assertTrue(viewModel.uiState.value.recipes.none { it.id == copyId })
        assertEquals(SaveMessage.SAVE_FAILED, viewModel.saveMessage.value)

        viewModel.onSaveMessageShown()
        repository.failSaving = false
        viewModel.onBookmarkClick(original)
        advanceUntilIdle()
        assertEquals(1, viewModel.copies.size)
    }

    @Test
    fun `the filled bookmark deletes the copy and leaves the original and its page`() = runTest(dispatcher) {
        val viewModel = signedInViewModel()
        viewModel.onRecipeSelected(original)
        viewModel.onBookmarkClick(original)
        advanceUntilIdle()

        viewModel.onBookmarkClick(original)

        assertEquals(listOf(copyId), repository.removedRecipeIds)
        assertTrue(repository.removedUidRecipeIds.isEmpty())
        assertTrue(viewModel.copies.isEmpty())
        assertEquals(original, viewModel.selectedRecipe.value)
        assertTrue(viewModel.uiState.value.recipes.any { it.id == "original" })
    }

    @Test
    fun `the bookmark on the open copy deletes it and closes its page`() = runTest(dispatcher) {
        val viewModel = signedInViewModel()
        viewModel.onBookmarkClick(original)
        advanceUntilIdle()
        val copy = viewModel.copies.getValue("original")
        viewModel.onRecipeSelected(copy)

        viewModel.onBookmarkClick(copy)

        assertEquals(listOf(copyId), repository.removedRecipeIds)
        assertNull(viewModel.selectedRecipe.value)
    }

    @Test
    fun `removing never touches someone else's recipe`() = runTest(dispatcher) {
        val viewModel = signedInViewModel()

        viewModel.onRecipeRemove(original)

        assertTrue(repository.removedRecipeIds.isEmpty())
        assertTrue(repository.removedUidRecipeIds.isEmpty())
        assertTrue(viewModel.uiState.value.recipes.any { it.id == "original" })
    }

    @Test
    fun `a copy of a copy is a copy of the original`() = runTest(dispatcher) {
        val theirCopy = Recipe(id = "theirs", uid = "third", title = "Soup", isFavourite = true, copyId = "original")
        val viewModel = signedInViewModel()

        viewModel.onBookmarkClick(theirCopy)
        advanceUntilIdle()
        assertEquals("original", repository.savedCopies.single().copyId)

        viewModel.onBookmarkClick(original)
        assertEquals(listOf(copyId), repository.removedRecipeIds)
    }

    @Test
    fun `a signed out user is asked to sign in and nothing is written`() = runTest(dispatcher) {
        val viewModel = signedInViewModel(uid = null)

        viewModel.onBookmarkClick(original)
        advanceUntilIdle()

        assertEquals(SaveMessage.SIGN_IN_REQUIRED, viewModel.saveMessage.value)
        assertTrue(repository.savedCopies.isEmpty())
    }

    @Test
    fun `another user's copies are forgotten when the user changes`() = runTest(dispatcher) {
        val viewModel = signedInViewModel()
        viewModel.onBookmarkClick(original)
        advanceUntilIdle()

        viewModel.setCurrentUser("someone else")
        advanceUntilIdle()

        assertTrue(viewModel.copies.isEmpty())
    }

    @Test
    fun `a copy credits the owner of the original`() = runTest(dispatcher) {
        profiles.names["other"] = "Kim"
        profiles.names[ME] = "Me"
        val viewModel = signedInViewModel()
        viewModel.onBookmarkClick(original)
        advanceUntilIdle()

        viewModel.onRecipeSelected(viewModel.copies.getValue("original"))
        advanceUntilIdle()

        assertEquals("Kim", viewModel.sharedBy.value)
    }
}

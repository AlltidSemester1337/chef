package com.formulae.chef.feature.collection

import com.formulae.chef.feature.model.Recipe
import com.formulae.chef.services.persistence.FakeLikeRepository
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
import org.junit.Before
import org.junit.Test

/** "Shared by <name>" on the recipe screen (CHE-102). */
@OptIn(ExperimentalCoroutinesApi::class)
class SharedByTest {

    private val dispatcher = StandardTestDispatcher()
    private val profiles = FakeProfileRepository(mapOf("anna" to "Anna", "bo" to "Bo"))

    private val annas = Recipe(id = "1", uid = "anna", title = "Soup", isFavourite = true)
    private val bos = Recipe(id = "2", uid = "bo", title = "Stew", isFavourite = true)

    @Before
    fun setup() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = CollectionViewModel(
        FakeRecipeRepository(listOf(annas, bos)),
        FakeRecipeListRepository(),
        FakeRecipeVariantRepository(),
        profiles,
        FakeLikeRepository()
    )

    private fun TestScope.open(viewModel: CollectionViewModel, recipe: Recipe) {
        viewModel.onRecipeSelected(recipe)
        advanceUntilIdle()
    }

    @Test
    fun `a shared recipe shows its owner's name`() = runTest(dispatcher) {
        val viewModel = viewModel()
        open(viewModel, annas)

        assertEquals("Anna", viewModel.sharedBy.value)
    }

    @Test
    fun `the user's own shared recipe shows their name`() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.setCurrentUser("anna")
        open(viewModel, annas)

        assertEquals("Anna", viewModel.sharedBy.value)
    }

    @Test
    fun `an owner without a name shows nothing`() = runTest(dispatcher) {
        val viewModel = viewModel()
        open(viewModel, annas.copyOf(uid = "nameless"))

        assertNull(viewModel.sharedBy.value)
    }

    @Test
    fun `a private recipe reads no profile`() = runTest(dispatcher) {
        val viewModel = viewModel()
        open(viewModel, annas.copyOf(isFavourite = false))

        assertNull(viewModel.sharedBy.value)
        assertEquals(emptyList<String>(), profiles.reads)
    }

    @Test
    fun `a recipe without an owner reads no profile`() = runTest(dispatcher) {
        val viewModel = viewModel()
        open(viewModel, annas.copyOf(uid = ""))

        assertNull(viewModel.sharedBy.value)
        assertEquals(emptyList<String>(), profiles.reads)
    }

    @Test
    fun `a failed read shows nothing`() = runTest(dispatcher) {
        profiles.failReads = true
        val viewModel = viewModel()
        open(viewModel, annas)

        assertNull(viewModel.sharedBy.value)
    }

    @Test
    fun `an opened recipe reads the profile once, also when variants are switched`() = runTest(dispatcher) {
        val viewModel = viewModel()
        open(viewModel, annas)
        viewModel.onVariantSelected("v1")
        viewModel.onVariantSelected(null)
        viewModel.onStartCreateVariant()
        viewModel.onCancelEditVariant()
        advanceUntilIdle()

        assertEquals(listOf("anna"), profiles.reads)
    }

    @Test
    fun `a slow answer for the previous recipe is not shown on the next one`() = runTest(dispatcher) {
        profiles.readDelayMs = mapOf("anna" to 5_000L)
        val viewModel = viewModel()
        viewModel.onRecipeSelected(annas)
        dispatcher.scheduler.runCurrent()
        open(viewModel, bos.copyOf(uid = "nameless"))

        assertNull(viewModel.sharedBy.value)
    }

    @Test
    fun `closing the recipe clears the name`() = runTest(dispatcher) {
        val viewModel = viewModel()
        open(viewModel, annas)
        viewModel.clearSelectedRecipe()

        assertNull(viewModel.sharedBy.value)
    }
}

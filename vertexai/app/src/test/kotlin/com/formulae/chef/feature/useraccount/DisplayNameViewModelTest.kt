package com.formulae.chef.feature.useraccount

import com.formulae.chef.R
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DisplayNameViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val profiles = FakeProfileRepository()

    @Before
    fun setup() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.opened(name: String? = null): DisplayNameViewModel {
        name?.let { profiles.names["me"] = it }
        val viewModel = DisplayNameViewModel(profiles)
        viewModel.open("me")
        advanceUntilIdle()
        return viewModel
    }

    private fun TestScope.save(viewModel: DisplayNameViewModel, input: String) {
        viewModel.onInputChange(input)
        viewModel.save()
        advanceUntilIdle()
    }

    @Test
    fun `the field starts empty without a name`() = runTest(dispatcher) {
        val state = opened().uiState.value

        assertTrue(state.visible)
        assertEquals("", state.input)
        assertNull(state.currentName)
    }

    @Test
    fun `the field starts with the current name`() = runTest(dispatcher) {
        val state = opened("Anna").uiState.value

        assertEquals("Anna", state.input)
        assertEquals("Anna", state.currentName)
    }

    @Test
    fun `a failed read says so and leaves the field empty`() = runTest(dispatcher) {
        profiles.failReads = true
        val state = opened("Anna").uiState.value

        assertEquals("", state.input)
        assertEquals(R.string.display_name_load_failed, state.error)
    }

    @Test
    fun `saving stores the trimmed name and closes`() = runTest(dispatcher) {
        val viewModel = opened()
        save(viewModel, " Anna ")

        assertEquals("Anna", profiles.names["me"])
        assertFalse(viewModel.uiState.value.visible)
        assertEquals(R.string.display_name_saved, viewModel.uiState.value.message)
    }

    @Test
    fun `an invalid name is not saved`() = runTest(dispatcher) {
        val viewModel = opened()
        listOf(
            "a" to R.string.display_name_too_short,
            "a".repeat(31) to R.string.display_name_too_long,
            "An\nna" to R.string.display_name_invalid,
            "anna@example.com" to R.string.display_name_at_sign
        ).forEach { (input, error) ->
            save(viewModel, input)
            assertEquals(error, viewModel.uiState.value.error)
            assertTrue(viewModel.uiState.value.visible)
        }
        assertNull(profiles.names["me"])
    }

    @Test
    fun `removing deletes the name`() = runTest(dispatcher) {
        val viewModel = opened("Anna")
        viewModel.remove()
        advanceUntilIdle()

        assertFalse("me" in profiles.names)
        assertEquals(R.string.display_name_removed, viewModel.uiState.value.message)
    }

    @Test
    fun `a failed save keeps what was typed`() = runTest(dispatcher) {
        val viewModel = opened()
        profiles.failWrites = true
        save(viewModel, "Anna")

        assertEquals("Anna", viewModel.uiState.value.input)
        assertEquals(R.string.display_name_save_failed, viewModel.uiState.value.error)
        assertFalse(viewModel.uiState.value.busy)
    }

    @Test
    fun `a failed removal says so`() = runTest(dispatcher) {
        val viewModel = opened("Anna")
        profiles.failWrites = true
        viewModel.remove()
        advanceUntilIdle()

        assertEquals(R.string.display_name_remove_failed, viewModel.uiState.value.error)
    }

    @Test
    fun `without an answer from the server the dialog closes and says the change is pending`() =
        runTest(dispatcher) {
            val viewModel = opened()
            profiles.offline = true
            save(viewModel, "Anna")

            assertFalse(viewModel.uiState.value.visible)
            assertEquals(R.string.display_name_pending, viewModel.uiState.value.message)
        }

    @Test
    fun `dismissing closes without saving`() = runTest(dispatcher) {
        val viewModel = opened()
        viewModel.onInputChange("Anna")
        viewModel.dismiss()

        assertFalse(viewModel.uiState.value.visible)
        assertNull(profiles.names["me"])
    }
}

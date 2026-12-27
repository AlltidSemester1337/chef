package com.formulae.chef.feature.collection

import com.formulae.chef.feature.model.Recipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeViewStateHolderTest {

    private val soup = Recipe(id = "1", title = "Soup", servings = "4 servings")
    private val salad = Recipe(id = "2", title = "Salad", servings = "2 servings")

    // As parsed from a chat message: not saved, so without an id.
    private val unsavedStew = Recipe(title = "Stew", servings = "6 servings")
    private val unsavedPie = Recipe(title = "Pie", servings = "8 servings")

    private fun holderShowing(recipe: Recipe) = RecipeViewStateHolder().apply { onRecipeOpened(recipe) }

    private val RecipeViewStateHolder.current get() = state.value

    @Test
    fun `starts on the ingredients tab outside cooking mode`() {
        assertEquals(RecipeViewState(), holderShowing(soup).current)
    }

    @Test
    fun `cooking mode starts with the servings of the recipe`() {
        val holder = holderShowing(unsavedStew)

        holder.onToggleCookingMode(unsavedStew)

        assertTrue(holder.current.isCookingMode)
        assertEquals(6, holder.current.currentServings)
    }

    @Test
    fun `servings picked before cooking mode carry over into it`() {
        val holder = holderShowing(soup)
        holder.onServingsChanged(6)

        holder.onToggleCookingMode(soup)

        assertEquals(6, holder.current.currentServings)
    }

    @Test
    fun `leaving cooking mode clears checked steps but keeps servings`() {
        val holder = holderShowing(soup)
        holder.onToggleCookingMode(soup)
        holder.onStepChecked(0)
        holder.onServingsChanged(8)

        holder.onToggleCookingMode(soup)

        assertFalse(holder.current.isCookingMode)
        assertTrue(holder.current.checkedSteps.isEmpty())
        assertEquals(8, holder.current.currentServings)
    }

    @Test
    fun `steps can be checked and unchecked`() {
        val holder = holderShowing(soup)

        holder.onStepChecked(2)
        holder.onStepChecked(3)
        holder.onStepUnchecked(2)

        assertEquals(setOf(3), holder.current.checkedSteps)
    }

    @Test
    fun `servings stay between 1 and the maximum`() {
        val holder = holderShowing(soup)

        holder.onServingsChanged(0)
        assertEquals(1, holder.current.currentServings)

        holder.onServingsChanged(RecipeViewStateHolder.MAX_SERVINGS + 10)
        assertEquals(RecipeViewStateHolder.MAX_SERVINGS, holder.current.currentServings)
    }

    @Test
    fun `opening another recipe starts from a clean view`() {
        val holder = holderShowing(soup)
        holder.onServingsChanged(6)
        holder.onTabChanged(false)

        holder.onRecipeOpened(salad)

        assertEquals(RecipeViewState(), holder.current)
    }

    @Test
    fun `reopening the recipe being cooked keeps the view`() {
        val holder = holderShowing(unsavedStew)
        holder.onToggleCookingMode(unsavedStew)
        holder.onTabChanged(false)
        holder.onStepChecked(1)

        holder.onRecipeOpened(unsavedStew)

        assertTrue(holder.current.isCookingMode)
        assertFalse(holder.current.showIngredients)
        assertEquals(setOf(1), holder.current.checkedSteps)
    }

    @Test
    fun `unsaved recipes do not share a view`() {
        val holder = holderShowing(unsavedStew)
        holder.onToggleCookingMode(unsavedStew)

        holder.onRecipeOpened(unsavedPie)

        assertFalse(holder.current.isCookingMode)
        assertNull(holder.current.currentServings)
    }
}

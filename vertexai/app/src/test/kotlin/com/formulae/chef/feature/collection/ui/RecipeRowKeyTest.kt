package com.formulae.chef.feature.collection.ui

import com.formulae.chef.feature.model.Recipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class RecipeRowKeyTest {

    private fun recipe(id: String?, title: String = "Soppa") = Recipe(id = id, title = title)

    private fun keys(recipes: List<Recipe>) =
        recipes.chunked(2).mapIndexed { index, row -> recipeRowKey(index, row) }

    @Test
    fun `ids containing the old separator no longer collide`() {
        // Old key: joinToString(", ") gave "a, b, c" for both rows.
        val first = recipeRowKey(0, listOf(recipe("a, b"), recipe("c")))
        val second = recipeRowKey(1, listOf(recipe("a"), recipe("b, c")))

        assertNotEquals(first, second)
    }

    @Test
    fun `keys are unique for duplicate recipes, missing ids and equal titles`() {
        val recipes = listOf(
            recipe("a"), recipe("b"),
            recipe("a"), recipe("b"),
            recipe(null), recipe(null),
            recipe(null), recipe(null),
            recipe(null)
        )

        val keys = keys(recipes)

        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun `key never contains the title`() {
        val key = recipeRowKey(0, listOf(recipe(null, title = "Evil title")))

        assertEquals("0/", key)
    }

    @Test
    fun `key combines the row index and the recipe ids`() {
        assertEquals("3/x/y", recipeRowKey(3, listOf(recipe("x"), recipe("y"))))
    }
}

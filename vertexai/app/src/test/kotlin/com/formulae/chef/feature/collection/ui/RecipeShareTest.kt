package com.formulae.chef.feature.collection.ui

import com.formulae.chef.feature.model.Ingredient
import com.formulae.chef.feature.model.Recipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeShareTest {

    private val recipe = Recipe(
        id = "recipe-id",
        uid = "user-id",
        title = "Pancakes",
        summary = "Thin ones",
        servings = "4 servings",
        prepTime = "10 minutes",
        cookingTime = "20 minutes",
        ingredients = listOf(
            Ingredient(name = "flour", quantity = "200", unit = "g"),
            Ingredient(name = "milk", quantity = "1/2", unit = "l"),
            Ingredient(name = "salt", quantity = "", unit = "")
        ),
        instructions = listOf("Whisk.", "Fry."),
        tipsAndTricks = "- Rest the batter.\n- Use butter.",
        imageUrl = "https://example.com/image.png"
    )

    @Test
    fun `a complete recipe is written out without image or IDs`() {
        val expected = """
            Pancakes
            4 servings
            Prep 10 minutes, cook 20 minutes

            Ingredients
            - 200 g flour
            - 1/2 l milk
            - salt

            Instructions
            1. Whisk.
            2. Fry.

            Tips
            - Rest the batter.
            - Use butter.

            Shared from Chef
        """.trimIndent()

        assertEquals(expected, buildRecipeShareText(recipe, servings = 4))
    }

    @Test
    fun `missing optional fields leave no empty lines or headings`() {
        val bare = Recipe(title = "Toast", servings = null, instructions = listOf("Toast the bread."))

        val expected = "Toast\n\nInstructions\n1. Toast the bread.\n\nShared from Chef"

        assertEquals(expected, buildRecipeShareText(bare, servings = null))
    }

    @Test
    fun `quantities and servings follow the chosen number of servings`() {
        val text = buildRecipeShareText(recipe, servings = 8)

        assertTrue(text.contains("\n8 servings\n"))
        assertTrue(text.contains("- 400 g flour\n- 1 l milk\n"))
    }

    @Test
    fun `one serving is singular`() {
        assertTrue(buildRecipeShareText(recipe, servings = 1).contains("\n1 serving\n"))
    }

    @Test
    fun `a servings text without a number is shared as written`() {
        val text = buildRecipeShareText(recipe.copyOf(servings = "a crowd"), servings = null)

        assertTrue(text.contains("\na crowd\n"))
    }

    @Test
    fun `the selected variant is what gets shared`() {
        // The detail screen passes the variant's text as the recipe it shows.
        val variant = recipe.copyOf(
            title = "Vegan pancakes",
            ingredients = listOf(Ingredient(name = "oat milk", quantity = "5", unit = "dl")),
            tipsAndTricks = null
        )

        val text = buildRecipeShareText(variant, servings = 4)

        assertTrue(text.startsWith("Vegan pancakes\n"))
        assertTrue(text.contains("- 5 dl oat milk"))
        assertFalse(text.contains("flour"))
        assertFalse(text.contains("Tips"))
    }

    @Test
    fun `an AI-generated recipe says so`() {
        val text = buildRecipeShareText(recipe.copyOf(aiGenerated = true), servings = 4)

        assertTrue(text.endsWith("$SHARE_AI_NOTICE\nShared from Chef"))
    }

    private val shared = recipe.copyOf(isFavourite = true)

    private fun linkedText(recipe: Recipe, webBaseUrl: String = "https://chef.example", isVariant: Boolean = false) =
        buildRecipeShareText(recipe, servings = 4, webBaseUrl = webBaseUrl, isVariant = isVariant)

    @Test
    fun `a recipe with a web page is shared as a short text with its link`() {
        val expected = """
            🍳 Pancakes
            Prep 10 minutes, cook 20 minutes

            Get the full recipe on Chef (you may need to sign in):
            https://chef.example/r/recipe-id
        """.trimIndent()

        assertEquals(expected, linkedText(shared))
    }

    @Test
    fun `the short text has no empty line for a recipe without times`() {
        val text = linkedText(shared.copyOf(prepTime = null, cookingTime = null))

        assertTrue(text.startsWith("🍳 Pancakes\n\n$SHARE_LINK_INTRO\n"))
    }

    @Test
    fun `a trailing slash in the base URL is not doubled`() {
        assertTrue(linkedText(shared, "https://chef.example/").endsWith("\nhttps://chef.example/r/recipe-id"))
    }

    @Test
    fun `no link without a base URL`() {
        val withoutLink = buildRecipeShareText(shared, servings = 4)

        assertEquals(withoutLink, linkedText(shared, webBaseUrl = ""))
        assertEquals(withoutLink, linkedText(shared, webBaseUrl = "  "))
        assertFalse(withoutLink.contains(SHARE_LINK_INTRO))
    }

    @Test
    fun `no link for a recipe that is not shared with the community`() {
        assertEquals(buildRecipeShareText(recipe, servings = 4), linkedText(recipe))
    }

    @Test
    fun `no link without a recipe ID`() {
        listOf(null, "", " ").forEach { id ->
            assertFalse(linkedText(shared.copyOf(id = id)).contains(SHARE_LINK_INTRO))
        }
    }

    @Test
    fun `no link for a variant, as the web shows the original recipe`() {
        // A displayed variant carries the ID and sharing of its recipe.
        val variant = shared.copyOf(title = "Vegan pancakes")

        assertEquals(buildRecipeShareText(variant, servings = 4), linkedText(variant, isVariant = true))
    }
}

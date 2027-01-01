package com.formulae.chef.services.persistence

import com.formulae.chef.feature.model.Recipe
import com.formulae.chef.feature.model.RecipeOfTheMonth

/** Where the next page starts. Only the repository that created it knows what is inside. */
interface PageCursor

/** [next] is null when there is nothing more to load. */
data class RecipePage(val recipes: List<Recipe>, val next: PageCursor?)

interface RecipeRepository {
    fun saveRecipe(recipe: Recipe)

    /** Writes [recipe] under its own ID and returns when the server has accepted it; throws otherwise. */
    suspend fun saveCopy(recipe: Recipe)
    suspend fun loadUserRecipes(uid: String): List<Recipe>

    /** The user's [limit] newest favourites, newest first. */
    suspend fun loadUserFavourites(uid: String, limit: Int): List<Recipe>

    /**
     * Recipes shared by anyone, the user's own included, newest first: the [limit] newest, or the
     * [limit] that follow [after].
     */
    suspend fun loadCommunityRecipes(limit: Int, after: PageCursor? = null): RecipePage
    fun removeRecipe(recipeId: String)
    fun removeRecipeUid(recipeId: String)
    suspend fun getRecipeById(recipeId: String): Recipe?
    suspend fun getLatestRecipeOfTheMonth(): RecipeOfTheMonth?
}

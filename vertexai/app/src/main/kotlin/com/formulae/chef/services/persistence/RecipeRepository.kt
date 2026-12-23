package com.formulae.chef.services.persistence

import com.formulae.chef.feature.model.Recipe
import com.formulae.chef.feature.model.RecipeOfTheMonth

/** The most community recipes one screen reads. Older ones are not shown until there is paging. */
const val COMMUNITY_RECIPE_LIMIT = 100

interface RecipeRepository {
    fun saveRecipe(recipe: Recipe)
    suspend fun loadUserRecipes(uid: String): List<Recipe>

    /** The user's [limit] newest favourites, newest first. */
    suspend fun loadUserFavourites(uid: String, limit: Int): List<Recipe>

    /** The [limit] newest recipes shared by anyone, the user's own included, newest first. */
    suspend fun loadCommunityRecipes(limit: Int = COMMUNITY_RECIPE_LIMIT): List<Recipe>
    fun removeRecipe(recipeId: String)
    fun removeRecipeUid(recipeId: String)
    suspend fun getRecipeById(recipeId: String): Recipe?
    suspend fun getLatestRecipeOfTheMonth(): RecipeOfTheMonth?
}

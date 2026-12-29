package com.formulae.chef.services.persistence

/**
 * Likes of shared recipes: the user's own mark, `users/{uid}/recipe_likes/{recipeId}`, and the number
 * of marks, `recipe_likes/{recipeId}`. All functions throw when the server rejects or cannot be read.
 */
interface LikeRepository {
    /** 0 when nobody likes the recipe. */
    suspend fun loadCount(recipeId: String): Int

    suspend fun isLiked(uid: String, recipeId: String): Boolean

    /**
     * Makes the user's mark match [liked] and returns the number of likes afterwards. Calling it for
     * the state the recipe already has changes nothing. Fails when offline instead of writing later.
     */
    suspend fun setLiked(uid: String, recipeId: String, liked: Boolean): Int
}

package com.formulae.chef.feature.collection.ui

import com.formulae.chef.feature.model.Recipe
import com.formulae.chef.feature.model.originalRecipeId

/** What the recipe page offers when it comes to saving the recipe. */
internal sealed interface RecipeSaveState {
    /** The user's own recipe: no bookmark. */
    data object Own : RecipeSaveState

    data object NotSaved : RecipeSaveState

    /** Someone else's recipe that the user has [copy] of. */
    data class Saved(val copy: Recipe) : RecipeSaveState

    /** The open recipe is the user's copy. */
    data object IsCopy : RecipeSaveState
}

internal fun recipeSaveState(recipe: Recipe, isOwner: Boolean, savedCopies: Map<String, Recipe>): RecipeSaveState {
    if (isOwner) return if (recipe.copyId != null) RecipeSaveState.IsCopy else RecipeSaveState.Own
    val copy = recipe.originalRecipeId?.let(savedCopies::get)
    return if (copy != null) RecipeSaveState.Saved(copy) else RecipeSaveState.NotSaved
}

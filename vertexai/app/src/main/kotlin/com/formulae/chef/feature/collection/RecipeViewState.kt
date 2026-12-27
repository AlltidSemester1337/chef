package com.formulae.chef.feature.collection

import com.formulae.chef.feature.model.Recipe
import com.formulae.chef.feature.model.parsedServingsCount
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** How the open recipe is being viewed. Display only, never stored. */
data class RecipeViewState(
    val isCookingMode: Boolean = false,
    val showIngredients: Boolean = true,
    val checkedSteps: Set<Int> = emptySet(),
    val currentServings: Int? = null
)

/** The logic behind the recipe screen, shared by every screen that opens it. */
class RecipeViewStateHolder {
    private val _state = MutableStateFlow(RecipeViewState())
    val state: StateFlow<RecipeViewState> = _state.asStateFlow()

    private var openRecipeKey: Any? = null
    private var cookingRecipeKey: Any? = null

    /** Starts from a clean view, except for the recipe that is being cooked. */
    fun onRecipeOpened(recipe: Recipe) {
        // A recipe that is not saved yet, e.g. from the chat, has no id.
        val key: Any = recipe.id ?: recipe
        if (key != cookingRecipeKey) {
            _state.value = RecipeViewState()
            cookingRecipeKey = null
        }
        openRecipeKey = key
    }

    /** [recipe] is what is on screen, e.g. a variant of the opened recipe. */
    fun onToggleCookingMode(recipe: Recipe?) {
        val entering = !_state.value.isCookingMode
        cookingRecipeKey = if (entering) openRecipeKey else null
        _state.update {
            it.copy(
                isCookingMode = entering,
                checkedSteps = emptySet(),
                // Keep a portion count the user already picked on the Ingredients tab (#58).
                currentServings = it.currentServings ?: if (entering) recipe?.parsedServingsCount() else null
            )
        }
    }

    /** For when the content changes under the same recipe, e.g. another variant. Keeps the tab. */
    fun onContentChanged() {
        _state.update { RecipeViewState(showIngredients = it.showIngredients) }
    }

    fun onStepChecked(stepIndex: Int) {
        _state.update { it.copy(checkedSteps = it.checkedSteps + stepIndex) }
    }

    fun onStepUnchecked(stepIndex: Int) {
        _state.update { it.copy(checkedSteps = it.checkedSteps - stepIndex) }
    }

    fun onServingsChanged(newServings: Int) {
        _state.update { it.copy(currentServings = newServings.coerceIn(1, MAX_SERVINGS)) }
    }

    fun onTabChanged(showIngredients: Boolean) {
        _state.update { it.copy(showIngredients = showIngredients) }
    }

    companion object {
        const val MAX_SERVINGS = 30
    }
}

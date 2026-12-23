package com.formulae.chef.feature.home

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.formulae.chef.feature.model.Recipe
import com.formulae.chef.feature.model.RecipeOfTheMonth
import com.formulae.chef.services.persistence.RecipeRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class HomeScreenViewModel(
    private val repository: RecipeRepository
) : ViewModel() {

    private val _userRecipes = MutableStateFlow<List<Recipe>>(emptyList())
    val userRecipes: StateFlow<List<Recipe>> = _userRecipes.asStateFlow()

    private val _communityRecipes = MutableStateFlow<List<Recipe>>(emptyList())
    val communityRecipes: StateFlow<List<Recipe>> = _communityRecipes.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _recipeOfTheMonth = MutableStateFlow<RecipeOfTheMonth?>(null)
    val recipeOfTheMonth: StateFlow<RecipeOfTheMonth?> = _recipeOfTheMonth.asStateFlow()

    fun setCurrentUser(uid: String?) {
        viewModelScope.launch { fetchRecipes(uid) }
        viewModelScope.launch { fetchRecipeOfTheMonth() }
    }

    private suspend fun fetchRecipeOfTheMonth() {
        try {
            _recipeOfTheMonth.value = repository.getLatestRecipeOfTheMonth()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load recipe of the month", e)
        }
    }

    private suspend fun fetchRecipes(uid: String?) {
        _isLoading.value = true
        try {
            coroutineScope {
                launch { fetchUserRecipes(uid) }
                launch { fetchCommunityRecipes(uid) }
            }
        } finally {
            _isLoading.value = false
        }
    }

    private suspend fun fetchUserRecipes(uid: String?) {
        if (uid == null) {
            _userRecipes.value = emptyList()
            return
        }
        try {
            _userRecipes.value = repository.loadUserFavourites(uid, USER_RECIPE_POOL)
                .shuffled()
                .take(USER_RECIPE_COUNT)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load the user's recipes for dashboard", e)
        }
    }

    private suspend fun fetchCommunityRecipes(uid: String?) {
        try {
            _communityRecipes.value = repository.loadCommunityRecipes(COMMUNITY_RECIPE_POOL).recipes
                .filter { it.copyId == null && it.uid != uid }
                .shuffled()
                .take(COMMUNITY_RECIPE_COUNT)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load community recipes for dashboard", e)
        }
    }

    companion object {
        const val USER_RECIPE_COUNT = 2
        const val COMMUNITY_RECIPE_COUNT = 6

        // The shown recipes are picked at random among this many of the newest.
        const val USER_RECIPE_POOL = 20
        const val COMMUNITY_RECIPE_POOL = 100
        private const val TAG = "HomeScreenViewModel"
    }
}

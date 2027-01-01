package com.formulae.chef.feature.collection

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.formulae.chef.feature.model.Recipe
import com.formulae.chef.feature.model.RecipeList
import com.formulae.chef.feature.model.RecipeVariant
import com.formulae.chef.feature.model.asSavedCopy
import com.formulae.chef.feature.model.isOwnedBy
import com.formulae.chef.feature.model.originalRecipeId
import com.formulae.chef.services.persistence.PageCursor
import com.formulae.chef.services.persistence.ProfileRepository
import com.formulae.chef.services.persistence.RecipeListRepository
import com.formulae.chef.services.persistence.RecipeRepository
import com.formulae.chef.services.persistence.RecipeVariantRepository
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class CollectionViewModel(
    private val repository: RecipeRepository,
    private val listRepository: RecipeListRepository,
    private val variantRepository: RecipeVariantRepository,
    private val profileRepository: ProfileRepository
) : ViewModel() {
    private val _uiState = MutableStateFlow(CollectionUiState())
    val uiState: StateFlow<CollectionUiState> = _uiState.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _selectedRecipe = MutableStateFlow<Recipe?>(null)
    val selectedRecipe: StateFlow<Recipe?> = _selectedRecipe.asStateFlow()

    private val _saveMessage = MutableStateFlow<SaveMessage?>(null)
    val saveMessage: StateFlow<SaveMessage?> = _saveMessage.asStateFlow()

    // Copies saved here, so that a load which started before a save does not drop them.
    private val copiesSavedHere = mutableMapOf<String, Recipe>()

    // Originals whose copy is being written; their bookmark does nothing meanwhile.
    private val savingOriginals = mutableSetOf<String>()

    val recipeView = RecipeViewStateHolder()

    private val _lists = MutableStateFlow<List<RecipeList>>(emptyList())
    val lists: StateFlow<List<RecipeList>> = _lists.asStateFlow()

    private val _viewingListId = MutableStateFlow<String?>(null)
    val viewingListId: StateFlow<String?> = _viewingListId.asStateFlow()

    // The open list has its own search, so that a filter left in Collections hides nothing in it.
    private val _listSearchQuery = MutableStateFlow("")
    val listSearchQuery: StateFlow<String> = _listSearchQuery.asStateFlow()

    // The open recipe's owner's public name, for "Shared by"; null shows nothing.
    private val _sharedBy = MutableStateFlow<String?>(null)
    val sharedBy: StateFlow<String?> = _sharedBy.asStateFlow()
    private var sharedByJob: Job? = null

    private val _variants = MutableStateFlow<List<RecipeVariant>>(emptyList())
    val variants: StateFlow<List<RecipeVariant>> = _variants.asStateFlow()

    private val _selectedVariantId = MutableStateFlow<String?>(null)
    val selectedVariantId: StateFlow<String?> = _selectedVariantId.asStateFlow()

    private val _isEditingVariant = MutableStateFlow(false)
    val isEditingVariant: StateFlow<Boolean> = _isEditingVariant.asStateFlow()

    private val _variantSaveFailed = MutableStateFlow(false)
    val variantSaveFailed: StateFlow<Boolean> = _variantSaveFailed.asStateFlow()

    val displayedRecipe: StateFlow<Recipe?> = combine(
        _selectedRecipe,
        _variants,
        _selectedVariantId
    ) { recipe, variants, variantId ->
        if (recipe == null || variantId == null) return@combine recipe
        val variant = variants.find { it.id == variantId } ?: return@combine recipe
        Recipe(
            id = recipe.id,
            uid = recipe.uid,
            imageUrl = recipe.imageUrl,
            isFavourite = recipe.isFavourite,
            copyId = recipe.copyId,
            tags = recipe.tags,
            title = variant.title,
            summary = variant.summary,
            servings = variant.servings,
            prepTime = variant.prepTime,
            cookingTime = variant.cookingTime,
            nutrientsPerServing = variant.nutrientsPerServing,
            ingredients = variant.ingredients,
            difficulty = variant.difficulty,
            instructions = variant.instructions,
            tipsAndTricks = variant.tipsAndTricks,
            updatedAt = variant.createdAt,
            aiGenerated = variant.aiGenerated,
            aiModel = variant.aiModel
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val isRecipeOwner: Boolean get() = _selectedRecipe.value?.isOwnedBy(currentUid) == true

    // What the screen shows is loaded in parts, so that no part reads the whole collection.
    private var ownRecipes: List<Recipe> = emptyList()
    private var communityRecipes: List<Recipe> = emptyList()

    // Recipes in the user's lists that are in neither of the above, e.g. older community recipes.
    private var listedRecipes: List<Recipe> = emptyList()
    private var communityJob: Job? = null

    // Where the next community page starts. Also null before the first page is loaded.
    private var nextCommunityPage: PageCursor? = null
    private var olderRecipes = OlderRecipes.LOADING

    // A reload and a "load more" must not change the community recipes at the same time.
    private val communityMutex = Mutex()

    private val recipes: List<Recipe>
        get() = (ownRecipes + communityRecipes + listedRecipes)
            .distinctBy { it.id }
            .sortedByDescending { it.updatedAtTimestamp }

    private var currentUid: String? = null
    private var hasBeenShown = false

    init {
        communityJob = viewModelScope.launch { fetchCommunityRecipes() }
    }

    private fun publishRecipes() {
        val savedCopies = ownRecipes
            .filter { it.isOwnedBy(currentUid) && it.copyId != null }
            .associateBy { it.copyId!! }
        _uiState.value = CollectionUiState(recipes, communityRecipes, olderRecipes, savedCopies)
    }

    private fun setOlderRecipes(value: OlderRecipes) {
        olderRecipes = value
        publishRecipes()
    }

    /** Loads the newest page. Older pages already loaded are kept if they follow directly after it. */
    private suspend fun fetchCommunityRecipes() = communityMutex.withLock {
        val page = loadOrNull("community recipes") { repository.loadCommunityRecipes(COMMUNITY_PAGE_SIZE) }
        if (page == null) {
            // What is shown stays, and so does the way to load more of it.
            if (communityRecipes.isEmpty()) setOlderRecipes(OlderRecipes.FAILED)
            return@withLock
        }
        val lastId = page.recipes.lastOrNull()?.id
        val older = communityRecipes
            .dropWhile { it.id != lastId }
            .drop(1)
        if (older.isEmpty()) nextCommunityPage = page.next
        communityRecipes = (page.recipes + older).distinctBy { it.id }
        setOlderRecipes(if (nextCommunityPage == null) OlderRecipes.NONE else OlderRecipes.AVAILABLE)
    }

    /** Loads the next page of community recipes, or tries again after a failed load. */
    fun onLoadMoreCommunityRecipes() {
        if (olderRecipes != OlderRecipes.AVAILABLE && olderRecipes != OlderRecipes.FAILED) return
        setOlderRecipes(OlderRecipes.LOADING)
        viewModelScope.launch {
            communityMutex.withLock {
                val page = loadOrNull("more community recipes") {
                    repository.loadCommunityRecipes(COMMUNITY_PAGE_SIZE, nextCommunityPage)
                }
                if (page == null) {
                    setOlderRecipes(OlderRecipes.FAILED)
                    return@withLock
                }
                nextCommunityPage = page.next
                communityRecipes = (communityRecipes + page.recipes).distinctBy { it.id }
                setOlderRecipes(if (page.next == null) OlderRecipes.NONE else OlderRecipes.AVAILABLE)
            }
        }
    }

    private suspend fun fetchOwnRecipes(uid: String) {
        val loaded = loadOrNull("the user's recipes") { repository.loadUserRecipes(uid) } ?: return
        if (uid != currentUid) return
        ownRecipes = (loaded + copiesSavedHere.values).distinctBy { it.id }
        publishRecipes()
    }

    private suspend fun fetchLists(uid: String) {
        val loaded = loadOrNull("lists") { listRepository.loadUserLists(uid) } ?: return
        if (uid == currentUid) _lists.value = loaded
    }

    /** Run after the other parts, so that only recipes missing from them are fetched one by one. */
    private suspend fun fetchMissingListedRecipes() {
        val missingIds = _lists.value.flatMap { it.recipeIds }.toSet() - recipes.mapNotNull { it.id }.toSet()
        if (missingIds.isEmpty()) return
        val loaded = coroutineScope {
            missingIds.map { id -> async { loadOrNull("recipe $id") { repository.getRecipeById(id) } } }.awaitAll()
        }
        listedRecipes = (listedRecipes + loaded.filterNotNull()).distinctBy { it.id }
        publishRecipes()
    }

    /** A failed load is logged and leaves what is already shown in place. */
    private suspend fun <T> loadOrNull(what: String, load: suspend () -> T?): T? =
        try {
            load()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("CollectionViewModel", "Failed to load $what", e)
            null
        }

    /**
     * Called each time the collection screen enters composition. The ViewModel outlives the screen
     * (it is scoped to the back-stack entry), so on re-entry — e.g. back from chat after saving a
     * recipe — the list is reloaded. The first call is skipped because `init` already loads it.
     * The previous list stays visible until the reload completes.
     */
    fun onCollectionShown() {
        if (!hasBeenShown) {
            hasBeenShown = true
            return
        }
        val uid = currentUid
        val community = viewModelScope.launch { fetchCommunityRecipes() }
        communityJob = community
        viewModelScope.launch {
            if (uid != null) fetchOwnRecipes(uid)
            community.join()
            fetchMissingListedRecipes()
        }
    }

    fun setCurrentUser(uid: String?) {
        val isNewUser = uid != currentUid
        currentUid = uid
        if (isNewUser) {
            // The previous user's recipes may be private, so they must not stay on screen.
            ownRecipes = emptyList()
            listedRecipes = emptyList()
            copiesSavedHere.clear()
            savingOriginals.clear()
            _lists.value = emptyList()
            publishRecipes()
        }
        if (uid == null) return
        viewModelScope.launch {
            coroutineScope {
                launch { fetchLists(uid) }
                if (isNewUser) launch { fetchOwnRecipes(uid) }
            }
            communityJob?.join()
            fetchMissingListedRecipes()
        }
    }

    fun onCreateList(name: String) {
        val uid = currentUid ?: return
        val newList = listRepository.createList(uid, name)
        _lists.value = _lists.value + newList
    }

    fun onDeleteList(listId: String) {
        val uid = currentUid ?: return
        listRepository.deleteList(uid, listId)
        _lists.value = _lists.value.filter { it.id != listId }
        if (_viewingListId.value == listId) {
            _viewingListId.value = null
        }
    }

    fun onAddRecipeToList(recipeId: String, listId: String) {
        val uid = currentUid ?: return
        listRepository.addRecipeToList(uid, listId, recipeId)
        _lists.value = _lists.value.map { list ->
            if (list.id == listId && !list.recipeIds.contains(recipeId)) {
                list.copy(recipeIds = list.recipeIds + recipeId)
            } else {
                list
            }
        }
    }

    fun onRemoveRecipeFromList(recipeId: String, listId: String) {
        val uid = currentUid ?: return
        listRepository.removeRecipeFromList(uid, listId, recipeId)
        _lists.value = _lists.value.map { list ->
            if (list.id == listId) {
                list.copy(recipeIds = list.recipeIds.filter { it != recipeId })
            } else {
                list
            }
        }
    }

    fun onViewList(listId: String) {
        _listSearchQuery.value = ""
        _viewingListId.value = listId
    }

    fun onListSearchQueryChanged(query: String) {
        _listSearchQuery.value = query
    }

    fun onCloseListView() {
        _viewingListId.value = null
    }

    fun onRecipeSelected(recipe: Recipe) {
        recipeView.onRecipeOpened(recipe)
        _selectedRecipe.value = recipe
        _variants.value = emptyList()
        _selectedVariantId.value = null
        loadSharedBy(recipe)

        recipe.id?.let { recipeId ->
            viewModelScope.launch {
                try {
                    val loaded = variantRepository.loadVariantsForRecipe(recipeId)
                    _variants.value = loaded
                    if (isRecipeOwner) {
                        _selectedVariantId.value = loaded.firstOrNull { it.isPinned }?.id
                    }
                } catch (e: Exception) {
                    Log.e("CollectionViewModel", "Failed to load variants for $recipeId", e)
                }
            }
        }
    }

    /** One profile read per opened recipe, none for private or orphaned ones. */
    private fun loadSharedBy(recipe: Recipe) {
        clearSharedBy()
        if (!recipe.isFavourite || recipe.uid.isBlank()) return
        sharedByJob = viewModelScope.launch {
            // A copy is the user's own, so the name to show is the one on the original.
            val ownerUid = when (val originalId = recipe.copyId) {
                null -> recipe.uid
                else -> loadOrNull("the original recipe") { repository.getRecipeById(originalId) }?.uid
            }
            if (ownerUid.isNullOrBlank() || (recipe.copyId != null && ownerUid == recipe.uid)) return@launch
            _sharedBy.value = loadOrNull("the owner's name") { profileRepository.loadDisplayName(ownerUid) }
        }
    }

    private fun clearSharedBy() {
        sharedByJob?.cancel()
        _sharedBy.value = null
    }

    /**
     * Selects the recipe with [recipeId], e.g. when Collections is opened from a recipe tapped on
     * Home (#56). Uses the already-loaded recipes when available, otherwise fetches it.
     * Returns the selected recipe, or null when it could not be found.
     */
    suspend fun openRecipeById(recipeId: String): Recipe? {
        val recipe = recipes.find { it.id == recipeId }
            ?: try {
                repository.getRecipeById(recipeId)
            } catch (e: Exception) {
                Log.e("CollectionViewModel", "Failed to load recipe $recipeId", e)
                null
            }
        recipe?.let { onRecipeSelected(it) }
        return recipe
    }

    /**
     * The bookmark on someone else's recipe, or on the user's copy of one: saves a copy, or deletes
     * the copy there is. The recipe it was made from is never changed.
     */
    fun onBookmarkClick(recipe: Recipe) {
        val uid = currentUid
        if (uid == null) {
            _saveMessage.value = SaveMessage.SIGN_IN_REQUIRED
            return
        }
        val originalId = recipe.originalRecipeId ?: return
        if (originalId in savingOriginals) return
        val copy = _uiState.value.savedCopies[originalId]
        when {
            recipe.isOwnedBy(uid) -> if (recipe.copyId != null) onRecipeRemove(recipe)
            copy != null -> onRecipeRemove(copy)
            else -> saveCopy(recipe.asSavedCopy(uid, Instant.now().toString()), originalId)
        }
    }

    /** Shown as saved at once, and taken back if the write is refused. */
    private fun saveCopy(copy: Recipe, originalId: String) {
        val copyId = copy.id!!
        savingOriginals += originalId
        copiesSavedHere[copyId] = copy
        ownRecipes = listOf(copy) + ownRecipes.filter { it.id != copyId }
        publishRecipes()
        viewModelScope.launch {
            try {
                repository.saveCopy(copy)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("CollectionViewModel", "Failed to save a copy of $originalId", e)
                if (copy.uid == currentUid) {
                    forget(copyId)
                    _saveMessage.value = SaveMessage.SAVE_FAILED
                }
            } finally {
                savingOriginals -= originalId
            }
        }
    }

    fun onSaveMessageShown() {
        _saveMessage.value = null
    }

    /**
     * Removes one of the user's own recipes: a copy is deleted, an original is only orphaned.
     * Does nothing for anyone else's recipe.
     */
    fun onRecipeRemove(recipe: Recipe) {
        if (!recipe.isOwnedBy(currentUid)) return
        val recipeId = recipe.id ?: return
        if (recipe.copyId != null) {
            repository.removeRecipe(recipeId)
        } else {
            repository.removeRecipeUid(recipeId)
        }
        // Removing a copy from the original's page leaves that page open.
        if (_selectedRecipe.value?.id == recipeId) {
            _selectedRecipe.value = null
            clearSharedBy()
            resetVariantState()
        }
        forget(recipeId)
    }

    /** Takes a recipe out of what is shown. */
    private fun forget(recipeId: String) {
        copiesSavedHere -= recipeId
        ownRecipes = ownRecipes.filter { it.id != recipeId }
        communityRecipes = communityRecipes.filter { it.id != recipeId }
        listedRecipes = listedRecipes.filter { it.id != recipeId }
        publishRecipes()
    }

    fun clearSelectedRecipe() {
        _selectedRecipe.value = null
        clearSharedBy()
        resetVariantState()
    }

    fun onVariantSelected(variantId: String?) {
        if (variantId != _selectedVariantId.value) {
            recipeView.onContentChanged()
        }
        _selectedVariantId.value = variantId
    }

    fun onPinVariant(variantId: String?) {
        val recipeId = _selectedRecipe.value?.id ?: return
        val previouslyPinned = _variants.value.firstOrNull { it.isPinned }

        if (previouslyPinned != null && previouslyPinned.id != variantId) {
            previouslyPinned.id?.let { prevId ->
                variantRepository.updateVariantIsPinned(recipeId, prevId, false)
            }
        }

        if (variantId != null) {
            variantRepository.updateVariantIsPinned(recipeId, variantId, true)
        }

        _variants.value = _variants.value.map { variant ->
            when (variant.id) {
                variantId -> variant.copy(isPinned = true)
                else -> if (variant.isPinned) variant.copy(isPinned = false) else variant
            }
        }
    }

    fun onDeleteVariant(variantId: String) {
        val recipeId = _selectedRecipe.value?.id ?: return
        variantRepository.deleteVariant(recipeId, variantId)
        _variants.value = _variants.value.filter { it.id != variantId }
        if (_selectedVariantId.value == variantId) {
            _selectedVariantId.value = null
        }
    }

    fun onStartCreateVariant() {
        _isEditingVariant.value = true
    }

    fun onSaveVariant(label: String, recipe: Recipe) {
        val recipeId = _selectedRecipe.value?.id ?: return
        val variant = RecipeVariant(
            label = label,
            createdAt = Instant.now().toString(),
            isPinned = false,
            title = recipe.title,
            summary = recipe.summary,
            servings = recipe.servings,
            prepTime = recipe.prepTime,
            cookingTime = recipe.cookingTime,
            nutrientsPerServing = recipe.nutrientsPerServing,
            ingredients = recipe.ingredients,
            difficulty = recipe.difficulty,
            instructions = recipe.instructions,
            tipsAndTricks = recipe.tipsAndTricks,
            aiGenerated = recipe.aiGenerated,
            aiModel = recipe.aiModel
        )
        viewModelScope.launch {
            val newId = try {
                variantRepository.saveVariant(recipeId, variant)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Edit mode stays open, so that nothing the user typed is lost.
                Log.e("CollectionViewModel", "Failed to save a variant of $recipeId", e)
                _variantSaveFailed.value = true
                return@launch
            }
            _variants.value = _variants.value + variant.copy(id = newId)
            _selectedVariantId.value = newId
            _isEditingVariant.value = false
        }
    }

    fun onVariantSaveFailureShown() {
        _variantSaveFailed.value = false
    }

    fun onCancelEditVariant() {
        _isEditingVariant.value = false
    }

    private fun resetVariantState() {
        _variants.value = emptyList()
        _selectedVariantId.value = null
        _isEditingVariant.value = false
    }

    data class CollectionUiState(
        val recipes: List<Recipe> = emptyList(),
        // The pages loaded so far, newest first, without recipes loaded for other reasons.
        val communityRecipes: List<Recipe> = emptyList(),
        val olderRecipes: OlderRecipes = OlderRecipes.LOADING,
        // The user's copies of other recipes, by the ID of the original.
        val savedCopies: Map<String, Recipe> = emptyMap()
    )

    enum class SaveMessage { SIGN_IN_REQUIRED, SAVE_FAILED }

    /** Whether there are community recipes older than the ones loaded. */
    enum class OlderRecipes { NONE, AVAILABLE, LOADING, FAILED }

    companion object {
        const val COMMUNITY_PAGE_SIZE = 50
    }
}

internal fun parseTips(tipsAndTricks: String): List<String> {
    val lines = tipsAndTricks.lines()
    val tips = mutableListOf<String>()
    val current = StringBuilder()
    for (line in lines) {
        when {
            line.startsWith("- ") -> {
                if (current.isNotEmpty()) tips.add(current.toString().trim())
                current.clear()
                current.append(line.removePrefix("- ").trim())
            }
            line.isNotBlank() -> {
                if (current.isNotEmpty()) current.append(" ")
                current.append(line.trim())
            }
        }
    }
    if (current.isNotEmpty()) tips.add(current.toString().trim())
    if (tips.isEmpty() && tipsAndTricks.isNotBlank()) tips.add(tipsAndTricks.trim())
    return tips
}

package com.formulae.chef.feature.collection

import com.formulae.chef.feature.collection.CollectionViewModel.Companion.COMMUNITY_PAGE_SIZE
import com.formulae.chef.feature.collection.CollectionViewModel.OlderRecipes
import com.formulae.chef.feature.model.Recipe
import com.formulae.chef.feature.model.RecipeList
import com.formulae.chef.feature.model.RecipeVariant
import com.formulae.chef.services.persistence.PageCursor
import com.formulae.chef.services.persistence.RecipeListRepository
import com.formulae.chef.services.persistence.RecipePage
import com.formulae.chef.services.persistence.RecipeRepository
import com.formulae.chef.services.persistence.RecipeVariantRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CollectionViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private val sampleRecipes = listOf(
        Recipe(id = "1", uid = "user-1", title = "Pasta Carbonara", summary = "Classic Italian", isFavourite = true),
        Recipe(id = "2", uid = "user-1", title = "Chicken Curry", summary = "Spicy and flavorful", isFavourite = true),
        Recipe(
            id = "3",
            uid = "user-2",
            title = "Caesar Salad",
            summary = "Fresh and crispy",
            isFavourite = true,
            copyId = "copy-3"
        )
    )

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun makeViewModel(
        recipes: List<Recipe> = sampleRecipes,
        variants: Map<String, List<RecipeVariant>> = emptyMap(),
        listRepo: FakeRecipeListRepository = FakeRecipeListRepository()
    ): Pair<CollectionViewModel, FakeRecipeVariantRepository> {
        val variantRepo = FakeRecipeVariantRepository(variants)
        return CollectionViewModel(FakeRecipeRepository(recipes), listRepo, variantRepo) to variantRepo
    }

    @Test
    fun `init loads recipes from repository`() = runTest(testDispatcher) {
        val repository = FakeRecipeRepository(sampleRecipes)
        val viewModel = CollectionViewModel(repository, FakeRecipeListRepository(), FakeRecipeVariantRepository())

        advanceUntilIdle()

        assertEquals(3, viewModel.uiState.value.recipes.size)
        assertEquals("Pasta Carbonara", viewModel.uiState.value.recipes[0].title)
    }

    @Test
    fun `onCollectionShown does not reload on first show`() = runTest(testDispatcher) {
        val repository = FakeRecipeRepository(sampleRecipes)
        val viewModel = CollectionViewModel(repository, FakeRecipeListRepository(), FakeRecipeVariantRepository())

        viewModel.onCollectionShown()
        advanceUntilIdle()

        assertEquals(1, repository.communityCalls)
    }

    @Test
    fun `onCollectionShown reloads recipes when the screen is re-entered`() = runTest(testDispatcher) {
        val repository = FakeRecipeRepository(sampleRecipes)
        val viewModel = CollectionViewModel(repository, FakeRecipeListRepository(), FakeRecipeVariantRepository())
        viewModel.onCollectionShown()
        advanceUntilIdle()

        val saved = Recipe(id = "new", uid = "u", title = "Saved from chat", isFavourite = true)
        repository.recipes = listOf(saved) + sampleRecipes
        viewModel.onCollectionShown()
        advanceUntilIdle()

        assertEquals(2, repository.communityCalls)
        assertEquals("Saved from chat", viewModel.uiState.value.recipes.first().title)
        assertEquals(sampleRecipes.size + 1, viewModel.uiState.value.recipes.size)
    }

    @Test
    fun `own recipes are loaded when the user is known, each recipe shown once`() = runTest(testDispatcher) {
        val private = Recipe(id = "private", uid = "user-1", title = "Not shared")
        val foreign = Recipe(id = "foreign", uid = "user-2", title = "Not shared either")
        val (viewModel, _) = makeViewModel(recipes = sampleRecipes + private + foreign)

        viewModel.setCurrentUser("user-1")
        advanceUntilIdle()

        assertEquals(listOf("1", "2", "3", "private"), viewModel.uiState.value.recipes.map { it.id }.sortedBy { it })
    }

    @Test
    fun `the previous user's own recipes are removed when the user changes`() = runTest(testDispatcher) {
        val private = Recipe(id = "private", uid = "user-1", title = "Not shared")
        val (viewModel, _) = makeViewModel(recipes = sampleRecipes + private)
        viewModel.setCurrentUser("user-1")
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.recipes.any { it.id == "private" })

        viewModel.setCurrentUser("user-2")
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.recipes.none { it.id == "private" })

        viewModel.setCurrentUser("user-1")
        advanceUntilIdle()
        viewModel.setCurrentUser(null)
        assertTrue(viewModel.uiState.value.recipes.none { it.id == "private" })
    }

    @Test
    fun `listed recipes outside the loaded ones are fetched by id`() = runTest(testDispatcher) {
        val community = (1..COMMUNITY_PAGE_SIZE + 1).map {
            Recipe(id = "c$it", uid = "user-2", title = "Recipe $it", isFavourite = true)
        }
        val beyondLimit = community.last().id!!
        val repository = FakeRecipeRepository(community)
        val lists = FakeRecipeListRepository(
            listOf(RecipeList(id = "l1", name = "Fest", recipeIds = listOf("c1", beyondLimit, "deleted")))
        )
        val viewModel = CollectionViewModel(repository, lists, FakeRecipeVariantRepository())

        viewModel.setCurrentUser("user-1")
        advanceUntilIdle()

        assertEquals(setOf(beyondLimit, "deleted"), repository.fetchedById.toSet())
        assertEquals(COMMUNITY_PAGE_SIZE + 1, viewModel.uiState.value.recipes.size)
        assertTrue(viewModel.uiState.value.recipes.any { it.id == beyondLimit })
    }

    @Test
    fun `a failed reload keeps the recipes already shown`() = runTest(testDispatcher) {
        val repository = FakeRecipeRepository(sampleRecipes)
        val viewModel = CollectionViewModel(repository, FakeRecipeListRepository(), FakeRecipeVariantRepository())
        viewModel.onCollectionShown()
        advanceUntilIdle()

        repository.failing = true
        viewModel.onCollectionShown()
        advanceUntilIdle()

        assertEquals(sampleRecipes.size, viewModel.uiState.value.recipes.size)
    }

    private fun shared(range: IntRange) =
        range.map { Recipe(id = "c$it", uid = "user-2", title = "Recipe $it", isFavourite = true) }

    private fun viewModelFor(repository: FakeRecipeRepository) =
        CollectionViewModel(repository, FakeRecipeListRepository(), FakeRecipeVariantRepository())

    @Test
    fun `community recipes load page by page until there are no more`() = runTest(testDispatcher) {
        val all = shared(1..COMMUNITY_PAGE_SIZE * 2 + 5)
        val viewModel = viewModelFor(FakeRecipeRepository(all))
        advanceUntilIdle()
        assertEquals(COMMUNITY_PAGE_SIZE, viewModel.uiState.value.communityRecipes.size)
        assertEquals(OlderRecipes.AVAILABLE, viewModel.uiState.value.olderRecipes)

        viewModel.onLoadMoreCommunityRecipes()
        assertEquals(OlderRecipes.LOADING, viewModel.uiState.value.olderRecipes)
        advanceUntilIdle()
        assertEquals(COMMUNITY_PAGE_SIZE * 2, viewModel.uiState.value.communityRecipes.size)

        viewModel.onLoadMoreCommunityRecipes()
        advanceUntilIdle()
        assertEquals(all, viewModel.uiState.value.communityRecipes)
        assertEquals(OlderRecipes.NONE, viewModel.uiState.value.olderRecipes)
    }

    @Test
    fun `asking for more while loading or when there is no more reads nothing`() = runTest(testDispatcher) {
        val repository = FakeRecipeRepository(shared(1..COMMUNITY_PAGE_SIZE + 5))
        val viewModel = viewModelFor(repository)
        viewModel.onLoadMoreCommunityRecipes()
        advanceUntilIdle()
        assertEquals(1, repository.communityCalls)

        repeat(3) { viewModel.onLoadMoreCommunityRecipes() }
        advanceUntilIdle()
        viewModel.onLoadMoreCommunityRecipes()
        advanceUntilIdle()
        assertEquals(2, repository.communityCalls)
    }

    @Test
    fun `a failed page can be tried again`() = runTest(testDispatcher) {
        val repository = FakeRecipeRepository(shared(1..COMMUNITY_PAGE_SIZE + 5))
        val viewModel = viewModelFor(repository)
        advanceUntilIdle()

        repository.failing = true
        viewModel.onLoadMoreCommunityRecipes()
        advanceUntilIdle()
        assertEquals(OlderRecipes.FAILED, viewModel.uiState.value.olderRecipes)
        assertEquals(COMMUNITY_PAGE_SIZE, viewModel.uiState.value.communityRecipes.size)

        repository.failing = false
        viewModel.onLoadMoreCommunityRecipes()
        advanceUntilIdle()
        assertEquals(COMMUNITY_PAGE_SIZE + 5, viewModel.uiState.value.communityRecipes.size)
    }

    @Test
    fun `a failed first page can be tried again`() = runTest(testDispatcher) {
        val repository = FakeRecipeRepository(shared(1..3)).apply { failing = true }
        val viewModel = viewModelFor(repository)
        advanceUntilIdle()
        assertEquals(OlderRecipes.FAILED, viewModel.uiState.value.olderRecipes)

        repository.failing = false
        viewModel.onLoadMoreCommunityRecipes()
        advanceUntilIdle()
        assertEquals(3, viewModel.uiState.value.communityRecipes.size)
        assertEquals(OlderRecipes.NONE, viewModel.uiState.value.olderRecipes)
    }

    @Test
    fun `a reload keeps the older pages when they still follow the newest`() = runTest(testDispatcher) {
        val all = shared(1..COMMUNITY_PAGE_SIZE * 2 + 5)
        val repository = FakeRecipeRepository(all)
        val viewModel = viewModelFor(repository)
        viewModel.onCollectionShown()
        advanceUntilIdle()
        viewModel.onLoadMoreCommunityRecipes()
        advanceUntilIdle()

        val new = Recipe(id = "new", uid = "user-2", title = "New", isFavourite = true)
        repository.recipes = listOf(new) + all
        viewModel.onCollectionShown()
        advanceUntilIdle()

        val shown = viewModel.uiState.value.communityRecipes
        assertEquals(listOf(new) + all.take(COMMUNITY_PAGE_SIZE * 2), shown)
        assertEquals(OlderRecipes.AVAILABLE, viewModel.uiState.value.olderRecipes)
    }

    @Test
    fun `a reload starts over when the older pages no longer follow the newest`() = runTest(testDispatcher) {
        val all = shared(1..COMMUNITY_PAGE_SIZE * 2)
        val repository = FakeRecipeRepository(all)
        val viewModel = viewModelFor(repository)
        viewModel.onCollectionShown()
        advanceUntilIdle()
        viewModel.onLoadMoreCommunityRecipes()
        advanceUntilIdle()

        val new = shared(1001..1000 + COMMUNITY_PAGE_SIZE)
        repository.recipes = new + all
        viewModel.onCollectionShown()
        advanceUntilIdle()
        assertEquals(new, viewModel.uiState.value.communityRecipes)

        viewModel.onLoadMoreCommunityRecipes()
        advanceUntilIdle()
        assertEquals(new + all.take(COMMUNITY_PAGE_SIZE), viewModel.uiState.value.communityRecipes)
    }

    @Test
    fun `init with empty repository produces empty state`() = runTest(testDispatcher) {
        val repository = FakeRecipeRepository(emptyList())
        val viewModel = CollectionViewModel(repository, FakeRecipeListRepository(), FakeRecipeVariantRepository())

        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.recipes.isEmpty())
    }

    @Test
    fun `onRecipeSelected updates selectedRecipe`() = runTest(testDispatcher) {
        val repository = FakeRecipeRepository(sampleRecipes)
        val viewModel = CollectionViewModel(repository, FakeRecipeListRepository(), FakeRecipeVariantRepository())
        advanceUntilIdle()

        val recipe = sampleRecipes[1]
        viewModel.onRecipeSelected(recipe)

        assertEquals(recipe, viewModel.selectedRecipe.value)
    }

    @Test
    fun `selectedRecipe is initially null`() = runTest(testDispatcher) {
        val repository = FakeRecipeRepository(sampleRecipes)
        val viewModel = CollectionViewModel(repository, FakeRecipeListRepository(), FakeRecipeVariantRepository())
        advanceUntilIdle()

        assertNull(viewModel.selectedRecipe.value)
    }

    @Test
    fun `openRecipeById selects the matching loaded recipe`() = runTest(testDispatcher) {
        val (viewModel, _) = makeViewModel()
        advanceUntilIdle()

        val opened = viewModel.openRecipeById("2")

        assertEquals(sampleRecipes[1], opened)
        assertEquals(sampleRecipes[1], viewModel.selectedRecipe.value)
    }

    @Test
    fun `openRecipeById falls back to the repository before recipes have loaded`() = runTest(testDispatcher) {
        val (viewModel, _) = makeViewModel()

        // No advanceUntilIdle(): the init fetch has not completed yet (deep link from Home, #56).
        val opened = viewModel.openRecipeById("1")

        assertEquals("1", opened?.id)
        assertEquals("1", viewModel.selectedRecipe.value?.id)
    }

    @Test
    fun `openRecipeById with unknown id leaves selection empty`() = runTest(testDispatcher) {
        val (viewModel, _) = makeViewModel()
        advanceUntilIdle()

        val opened = viewModel.openRecipeById("missing")

        assertNull(opened)
        assertNull(viewModel.selectedRecipe.value)
    }

    @Test
    fun `onRecipeRemove with copyId calls removeRecipe`() = runTest(testDispatcher) {
        val repository = FakeRecipeRepository(sampleRecipes)
        val viewModel = CollectionViewModel(repository, FakeRecipeListRepository(), FakeRecipeVariantRepository())
        advanceUntilIdle()

        val recipeWithCopyId = sampleRecipes[2] // has copyId
        viewModel.onRecipeSelected(recipeWithCopyId)
        viewModel.onRecipeRemove(recipeWithCopyId)

        assertNull(viewModel.selectedRecipe.value)
        assertEquals(2, viewModel.uiState.value.recipes.size)
        assertTrue(viewModel.uiState.value.recipes.none { it.id == "3" })
        assertTrue(repository.removedRecipeIds.contains("3"))
    }

    @Test
    fun `onRecipeRemove without copyId calls removeRecipeUid`() = runTest(testDispatcher) {
        val repository = FakeRecipeRepository(sampleRecipes)
        val viewModel = CollectionViewModel(repository, FakeRecipeListRepository(), FakeRecipeVariantRepository())
        advanceUntilIdle()

        val recipeWithoutCopyId = sampleRecipes[0] // no copyId
        viewModel.onRecipeSelected(recipeWithoutCopyId)
        viewModel.onRecipeRemove(recipeWithoutCopyId)

        assertNull(viewModel.selectedRecipe.value)
        assertEquals(2, viewModel.uiState.value.recipes.size)
        assertTrue(repository.removedUidRecipeIds.contains("1"))
    }

    @Test
    fun `onRecipeRemove clears selectedRecipe`() = runTest(testDispatcher) {
        val repository = FakeRecipeRepository(sampleRecipes)
        val viewModel = CollectionViewModel(repository, FakeRecipeListRepository(), FakeRecipeVariantRepository())
        advanceUntilIdle()

        viewModel.onRecipeSelected(sampleRecipes[0])
        assertEquals(sampleRecipes[0], viewModel.selectedRecipe.value)

        viewModel.onRecipeRemove(sampleRecipes[0])
        assertNull(viewModel.selectedRecipe.value)
    }

    @Test
    fun `isCookingMode is initially false`() = runTest(testDispatcher) {
        val (viewModel, _) = makeViewModel()
        assertFalse(viewModel.isCookingMode.value)
    }

    @Test
    fun `onToggleCookingMode enables cooking mode`() = runTest(testDispatcher) {
        val (viewModel, _) = makeViewModel()
        advanceUntilIdle()
        viewModel.onRecipeSelected(sampleRecipes[0])

        viewModel.onToggleCookingMode()

        assertTrue(viewModel.isCookingMode.value)
    }

    @Test
    fun `onToggleCookingMode disables cooking mode and clears steps but keeps servings`() = runTest(testDispatcher) {
        val (viewModel, _) = makeViewModel()
        advanceUntilIdle()
        viewModel.onRecipeSelected(sampleRecipes[0])
        viewModel.onToggleCookingMode() // enable
        viewModel.onStepChecked(0)
        viewModel.onServingsChanged(8)

        viewModel.onToggleCookingMode() // disable

        assertFalse(viewModel.isCookingMode.value)
        assertTrue(viewModel.checkedSteps.value.isEmpty())
        assertEquals(8, viewModel.currentServings.value)
    }

    @Test
    fun `servings adjusted on ingredients tab carry over into cooking mode`() = runTest(testDispatcher) {
        val recipeWithServings = Recipe(id = "4", uid = "user-1", title = "Soup", servings = "4 servings")
        val (viewModel, _) = makeViewModel(recipes = listOf(recipeWithServings))
        advanceUntilIdle()
        viewModel.onRecipeSelected(recipeWithServings)
        advanceUntilIdle()
        viewModel.onServingsChanged(6)

        viewModel.onToggleCookingMode()

        assertTrue(viewModel.isCookingMode.value)
        assertEquals(6, viewModel.currentServings.value)
    }

    @Test
    fun `servings adjusted outside cooking mode reset when selecting a different recipe`() = runTest(testDispatcher) {
        val (viewModel, _) = makeViewModel()
        advanceUntilIdle()
        viewModel.onRecipeSelected(sampleRecipes[0])
        viewModel.onServingsChanged(6)

        viewModel.onRecipeSelected(sampleRecipes[1])

        assertNull(viewModel.currentServings.value)
    }

    @Test
    fun `onToggleCookingMode initializes currentServings from recipe servings string`() = runTest(testDispatcher) {
        val recipeWithServings = Recipe(id = "4", uid = "user-1", title = "Soup", servings = "4 servings")
        val (viewModel, _) = makeViewModel(recipes = listOf(recipeWithServings))
        advanceUntilIdle()
        viewModel.onRecipeSelected(recipeWithServings)
        advanceUntilIdle() // allow displayedRecipe combine flow to emit

        viewModel.onToggleCookingMode()

        assertEquals(4, viewModel.currentServings.value)
    }

    @Test
    fun `onToggleCookingMode clears checkedSteps on activation`() = runTest(testDispatcher) {
        val (viewModel, _) = makeViewModel()
        advanceUntilIdle()
        viewModel.onRecipeSelected(sampleRecipes[0])
        viewModel.onToggleCookingMode() // enable
        viewModel.onStepChecked(1)
        viewModel.onToggleCookingMode() // disable
        viewModel.onToggleCookingMode() // re-enable

        assertTrue(viewModel.checkedSteps.value.isEmpty())
    }

    @Test
    fun `onStepChecked adds step index to checkedSteps`() = runTest(testDispatcher) {
        val (viewModel, _) = makeViewModel()
        advanceUntilIdle()

        viewModel.onStepChecked(2)
        viewModel.onStepChecked(4)

        assertTrue(viewModel.checkedSteps.value.containsAll(setOf(2, 4)))
    }

    @Test
    fun `onServingsChanged updates currentServings`() = runTest(testDispatcher) {
        val (viewModel, _) = makeViewModel()
        advanceUntilIdle()

        viewModel.onServingsChanged(6)

        assertEquals(6, viewModel.currentServings.value)
    }

    @Test
    fun `clearSelectedRecipe clears selectedRecipe without resetting cooking mode`() = runTest(testDispatcher) {
        val (viewModel, _) = makeViewModel()
        advanceUntilIdle()
        viewModel.onRecipeSelected(sampleRecipes[0])
        viewModel.onToggleCookingMode()
        viewModel.onStepChecked(1)

        viewModel.clearSelectedRecipe()

        assertNull(viewModel.selectedRecipe.value)
        assertTrue(viewModel.isCookingMode.value)
        assertTrue(viewModel.checkedSteps.value.contains(1))
    }

    @Test
    fun `onRecipeSelected resets cooking mode state when selecting a different recipe`() = runTest(testDispatcher) {
        val (viewModel, _) = makeViewModel()
        advanceUntilIdle()
        viewModel.onRecipeSelected(sampleRecipes[0])
        viewModel.onToggleCookingMode()
        viewModel.onStepChecked(0)
        viewModel.onServingsChanged(8)

        viewModel.onRecipeSelected(sampleRecipes[1])

        assertFalse(viewModel.isCookingMode.value)
        assertTrue(viewModel.checkedSteps.value.isEmpty())
        assertNull(viewModel.currentServings.value)
    }

    @Test
    fun `onStepUnchecked removes step index from checkedSteps`() = runTest(testDispatcher) {
        val (viewModel, _) = makeViewModel()
        advanceUntilIdle()

        viewModel.onStepChecked(2)
        viewModel.onStepChecked(3)
        viewModel.onStepUnchecked(2)

        assertFalse(viewModel.checkedSteps.value.contains(2))
        assertTrue(viewModel.checkedSteps.value.contains(3))
    }

    @Test
    fun `onServingsChanged caps at MAX_SERVINGS`() = runTest(testDispatcher) {
        val (viewModel, _) = makeViewModel()

        viewModel.onServingsChanged(CollectionViewModel.MAX_SERVINGS + 10)

        assertEquals(CollectionViewModel.MAX_SERVINGS, viewModel.currentServings.value)
    }

    @Test
    fun `onServingsChanged floors at 1`() = runTest(testDispatcher) {
        val (viewModel, _) = makeViewModel()

        viewModel.onServingsChanged(0)

        assertEquals(1, viewModel.currentServings.value)
    }

    @Test
    fun `onTabChanged updates showIngredients`() = runTest(testDispatcher) {
        val (viewModel, _) = makeViewModel()

        viewModel.onTabChanged(false)
        assertFalse(viewModel.showIngredients.value)

        viewModel.onTabChanged(true)
        assertTrue(viewModel.showIngredients.value)
    }

    @Test
    fun `showIngredients resets to true when a different recipe is selected`() = runTest(testDispatcher) {
        val (viewModel, _) = makeViewModel()
        advanceUntilIdle()
        viewModel.onRecipeSelected(sampleRecipes[0])
        viewModel.onTabChanged(false)

        viewModel.onRecipeSelected(sampleRecipes[1])

        assertTrue(viewModel.showIngredients.value)
    }

    @Test
    fun `showIngredients persists when re-selecting the same recipe`() = runTest(testDispatcher) {
        val (viewModel, _) = makeViewModel()
        advanceUntilIdle()
        viewModel.onRecipeSelected(sampleRecipes[0])
        viewModel.onToggleCookingMode()
        viewModel.onTabChanged(false)
        viewModel.clearSelectedRecipe()

        viewModel.onRecipeSelected(sampleRecipes[0])

        assertFalse(viewModel.showIngredients.value)
    }

    @Test
    fun `onRecipeSelected preserves cooking mode state when re-selecting the same recipe`() = runTest(testDispatcher) {
        val (viewModel, _) = makeViewModel()
        advanceUntilIdle()
        viewModel.onRecipeSelected(sampleRecipes[0])
        viewModel.onToggleCookingMode()
        viewModel.onStepChecked(0)
        viewModel.onServingsChanged(8)

        viewModel.onRecipeSelected(sampleRecipes[0])

        assertTrue(viewModel.isCookingMode.value)
        assertTrue(viewModel.checkedSteps.value.contains(0))
        assertEquals(8, viewModel.currentServings.value)
    }

    // --- Ownership tests (#54: variant actions are owner-only) ---

    @Test
    fun `isRecipeOwner is true when selected recipe belongs to current user`() = runTest(testDispatcher) {
        val (viewModel, _) = makeViewModel()
        advanceUntilIdle()
        viewModel.setCurrentUser("user-1")

        viewModel.onRecipeSelected(sampleRecipes[0])
        advanceUntilIdle()

        assertTrue(viewModel.isRecipeOwner)
    }

    @Test
    fun `isRecipeOwner is false when selected recipe belongs to another user`() = runTest(testDispatcher) {
        val (viewModel, _) = makeViewModel()
        advanceUntilIdle()
        viewModel.setCurrentUser("user-1")

        viewModel.onRecipeSelected(sampleRecipes[2])
        advanceUntilIdle()

        assertFalse(viewModel.isRecipeOwner)
    }

    @Test
    fun `isRecipeOwner is false when no user is signed in`() = runTest(testDispatcher) {
        val (viewModel, _) = makeViewModel()
        advanceUntilIdle()

        viewModel.onRecipeSelected(Recipe(id = "9", uid = "", title = "Ownerless"))
        advanceUntilIdle()

        assertFalse(viewModel.isRecipeOwner)
    }

    // --- List management tests ---

    @Test
    fun `setCurrentUser loads lists for uid`() = runTest(testDispatcher) {
        val sampleLists = listOf(RecipeList(id = "list-1", name = "Work week", recipeIds = listOf("1")))
        val listRepo = FakeRecipeListRepository(sampleLists)
        val (viewModel, _) = makeViewModel(listRepo = listRepo)

        viewModel.setCurrentUser("user-1")
        advanceUntilIdle()

        assertEquals(1, viewModel.lists.value.size)
        assertEquals("Work week", viewModel.lists.value[0].name)
    }

    @Test
    fun `setCurrentUser with null uid clears lists`() = runTest(testDispatcher) {
        val sampleLists = listOf(RecipeList(id = "list-1", name = "Work week"))
        val listRepo = FakeRecipeListRepository(sampleLists)
        val (viewModel, _) = makeViewModel(listRepo = listRepo)
        viewModel.setCurrentUser("user-1")
        advanceUntilIdle()

        viewModel.setCurrentUser(null)

        assertTrue(viewModel.lists.value.isEmpty())
    }

    @Test
    fun `onCreateList adds list to state immediately (optimistic)`() = runTest(testDispatcher) {
        val listRepo = FakeRecipeListRepository()
        val (viewModel, _) = makeViewModel(listRepo = listRepo)
        viewModel.setCurrentUser("user-1")
        advanceUntilIdle()

        viewModel.onCreateList("Festive occasions")

        assertTrue(listRepo.createdLists.any { it.second == "Festive occasions" })
        assertTrue(viewModel.lists.value.any { it.name == "Festive occasions" })
    }

    @Test
    fun `onDeleteList removes list from state immediately`() = runTest(testDispatcher) {
        val sampleLists = listOf(
            RecipeList(id = "list-1", name = "Work week"),
            RecipeList(id = "list-2", name = "Festive")
        )
        val listRepo = FakeRecipeListRepository(sampleLists)
        val (viewModel, _) = makeViewModel(listRepo = listRepo)
        viewModel.setCurrentUser("user-1")
        advanceUntilIdle()

        viewModel.onDeleteList("list-1")

        assertEquals(1, viewModel.lists.value.size)
        assertEquals("Festive", viewModel.lists.value[0].name)
        assertTrue(listRepo.deletedListIds.contains("list-1"))
    }

    @Test
    fun `onDeleteList clears viewingListId if it matches`() = runTest(testDispatcher) {
        val sampleLists = listOf(RecipeList(id = "list-1", name = "Work week"))
        val listRepo = FakeRecipeListRepository(sampleLists)
        val (viewModel, _) = makeViewModel(listRepo = listRepo)
        viewModel.setCurrentUser("user-1")
        advanceUntilIdle()
        viewModel.onViewList("list-1")
        assertEquals("list-1", viewModel.viewingListId.value)

        viewModel.onDeleteList("list-1")

        assertNull(viewModel.viewingListId.value)
    }

    @Test
    fun `onAddRecipeToList updates local state`() = runTest(testDispatcher) {
        val sampleLists = listOf(RecipeList(id = "list-1", name = "Work week", recipeIds = emptyList()))
        val listRepo = FakeRecipeListRepository(sampleLists)
        val (viewModel, _) = makeViewModel(listRepo = listRepo)
        viewModel.setCurrentUser("user-1")
        advanceUntilIdle()

        viewModel.onAddRecipeToList("recipe-1", "list-1")

        assertTrue(viewModel.lists.value[0].recipeIds.contains("recipe-1"))
        assertTrue(listRepo.addedRecipes.contains(Triple("user-1", "list-1", "recipe-1")))
    }

    @Test
    fun `onAddRecipeToList does not duplicate recipe`() = runTest(testDispatcher) {
        val sampleLists = listOf(RecipeList(id = "list-1", name = "Work week", recipeIds = listOf("recipe-1")))
        val listRepo = FakeRecipeListRepository(sampleLists)
        val (viewModel, _) = makeViewModel(listRepo = listRepo)
        viewModel.setCurrentUser("user-1")
        advanceUntilIdle()

        viewModel.onAddRecipeToList("recipe-1", "list-1")

        assertEquals(1, viewModel.lists.value[0].recipeIds.size)
    }

    @Test
    fun `onRemoveRecipeFromList updates local state`() = runTest(testDispatcher) {
        val sampleLists =
            listOf(RecipeList(id = "list-1", name = "Work week", recipeIds = listOf("recipe-1", "recipe-2")))
        val listRepo = FakeRecipeListRepository(sampleLists)
        val (viewModel, _) = makeViewModel(listRepo = listRepo)
        viewModel.setCurrentUser("user-1")
        advanceUntilIdle()

        viewModel.onRemoveRecipeFromList("recipe-1", "list-1")

        assertFalse(viewModel.lists.value[0].recipeIds.contains("recipe-1"))
        assertTrue(viewModel.lists.value[0].recipeIds.contains("recipe-2"))
        assertTrue(listRepo.removedRecipes.contains(Triple("user-1", "list-1", "recipe-1")))
    }

    @Test
    fun `onViewList sets viewingListId`() = runTest(testDispatcher) {
        val (viewModel, _) = makeViewModel()

        viewModel.onViewList("list-1")
        assertEquals("list-1", viewModel.viewingListId.value)
    }

    @Test
    fun `onViewList switches to a different list`() = runTest(testDispatcher) {
        val (viewModel, _) = makeViewModel()

        viewModel.onViewList("list-1")
        viewModel.onViewList("list-2")

        assertEquals("list-2", viewModel.viewingListId.value)
    }

    @Test
    fun `onCloseListView clears viewingListId`() = runTest(testDispatcher) {
        val (viewModel, _) = makeViewModel()

        viewModel.onViewList("list-1")
        assertEquals("list-1", viewModel.viewingListId.value)

        viewModel.onCloseListView()
        assertNull(viewModel.viewingListId.value)
    }

    // --- Variant tests ---

    @Test
    fun `variants state updates after recipe selected`() = runTest(testDispatcher) {
        val v1 = RecipeVariant(id = "v1", label = "Vegan")
        val (viewModel, _) = makeViewModel(variants = mapOf("1" to listOf(v1)))

        viewModel.onRecipeSelected(sampleRecipes[0])
        advanceUntilIdle()

        assertEquals(1, viewModel.variants.value.size)
        assertEquals("Vegan", viewModel.variants.value[0].label)
    }

    @Test
    fun `pinned variant auto-selected when owner opens recipe`() = runTest(testDispatcher) {
        val pinned = RecipeVariant(id = "v1", label = "Vegan", isPinned = true)
        val (viewModel, _) = makeViewModel(variants = mapOf("1" to listOf(pinned)))

        viewModel.setCurrentUser("user-1") // sampleRecipes[0].uid is "user-1"
        viewModel.onRecipeSelected(sampleRecipes[0])
        advanceUntilIdle()

        assertEquals("v1", viewModel.selectedVariantId.value)
    }

    @Test
    fun `non-owner does not auto-select pinned variant`() = runTest(testDispatcher) {
        val pinned = RecipeVariant(id = "v1", label = "Vegan", isPinned = true)
        val (viewModel, _) = makeViewModel(variants = mapOf("1" to listOf(pinned)))

        viewModel.setCurrentUser("other-user")
        viewModel.onRecipeSelected(sampleRecipes[0])
        advanceUntilIdle()

        assertNull(viewModel.selectedVariantId.value)
    }

    @Test
    fun `onVariantSelected updates selectedVariantId`() = runTest(testDispatcher) {
        val v1 = RecipeVariant(id = "v1", label = "Vegan")
        val (viewModel, _) = makeViewModel(variants = mapOf("1" to listOf(v1)))
        viewModel.onRecipeSelected(sampleRecipes[0])
        advanceUntilIdle()

        viewModel.onVariantSelected("v1")

        assertEquals("v1", viewModel.selectedVariantId.value)
    }

    @Test
    fun `onVariantSelected null falls back to canonical`() = runTest(testDispatcher) {
        val v1 = RecipeVariant(id = "v1", label = "Vegan")
        val (viewModel, _) = makeViewModel(variants = mapOf("1" to listOf(v1)))
        viewModel.onRecipeSelected(sampleRecipes[0])
        advanceUntilIdle()
        viewModel.onVariantSelected("v1")

        viewModel.onVariantSelected(null)

        assertNull(viewModel.selectedVariantId.value)
    }

    @Test
    fun `displayedRecipe returns canonical recipe when no variant selected`() = runTest(testDispatcher) {
        val (viewModel, _) = makeViewModel()
        viewModel.onRecipeSelected(sampleRecipes[0])
        advanceUntilIdle()

        assertEquals("Pasta Carbonara", viewModel.displayedRecipe.value?.title)
        assertEquals(sampleRecipes[0].id, viewModel.displayedRecipe.value?.id)
    }

    @Test
    fun `displayedRecipe merges variant fields and preserves parent imageUrl`() = runTest(testDispatcher) {
        val parentWithImage = sampleRecipes[0].copy(imageUrl = "https://example.com/img.jpg")
        val v1 = RecipeVariant(id = "v1", label = "Vegan", title = "Vegan Pasta", summary = "Dairy-free")
        val (viewModel, _) = makeViewModel(
            recipes = listOf(parentWithImage) + sampleRecipes.drop(1),
            variants = mapOf("1" to listOf(v1))
        )
        viewModel.onRecipeSelected(parentWithImage)
        advanceUntilIdle()
        viewModel.onVariantSelected("v1")
        advanceUntilIdle()

        val displayed = viewModel.displayedRecipe.value
        assertEquals("Vegan Pasta", displayed?.title)
        assertEquals("Dairy-free", displayed?.summary)
        assertEquals("https://example.com/img.jpg", displayed?.imageUrl)
        assertEquals("1", displayed?.id)
    }

    @Test
    fun `onPinVariant sets isPinned on new variant and clears previous`() = runTest(testDispatcher) {
        val v1 = RecipeVariant(id = "v1", label = "A", isPinned = true)
        val v2 = RecipeVariant(id = "v2", label = "B", isPinned = false)
        val (viewModel, variantRepo) = makeViewModel(variants = mapOf("1" to listOf(v1, v2)))
        viewModel.onRecipeSelected(sampleRecipes[0])
        advanceUntilIdle()

        viewModel.onPinVariant("v2")

        assertTrue(viewModel.variants.value.first { it.id == "v2" }.isPinned)
        assertFalse(viewModel.variants.value.first { it.id == "v1" }.isPinned)
        assertTrue(variantRepo.pinnedUpdates.contains(Triple("1", "v2", true)))
        assertTrue(variantRepo.pinnedUpdates.contains(Triple("1", "v1", false)))
    }

    @Test
    fun `onPinVariant null unpins all variants`() = runTest(testDispatcher) {
        val v1 = RecipeVariant(id = "v1", label = "A", isPinned = true)
        val (viewModel, variantRepo) = makeViewModel(variants = mapOf("1" to listOf(v1)))
        viewModel.onRecipeSelected(sampleRecipes[0])
        advanceUntilIdle()

        viewModel.onPinVariant(null)

        assertFalse(viewModel.variants.value.first { it.id == "v1" }.isPinned)
        assertTrue(variantRepo.pinnedUpdates.contains(Triple("1", "v1", false)))
    }

    @Test
    fun `onDeleteVariant removes variant from state`() = runTest(testDispatcher) {
        val v1 = RecipeVariant(id = "v1", label = "A")
        val v2 = RecipeVariant(id = "v2", label = "B")
        val (viewModel, variantRepo) = makeViewModel(variants = mapOf("1" to listOf(v1, v2)))
        viewModel.onRecipeSelected(sampleRecipes[0])
        advanceUntilIdle()

        viewModel.onDeleteVariant("v1")

        assertEquals(1, viewModel.variants.value.size)
        assertEquals("v2", viewModel.variants.value[0].id)
        assertTrue(variantRepo.deletedVariants.contains("v1"))
    }

    @Test
    fun `onDeleteVariant of selected variant clears selectedVariantId`() = runTest(testDispatcher) {
        val v1 = RecipeVariant(id = "v1", label = "A")
        val (viewModel, _) = makeViewModel(variants = mapOf("1" to listOf(v1)))
        viewModel.onRecipeSelected(sampleRecipes[0])
        advanceUntilIdle()
        viewModel.onVariantSelected("v1")

        viewModel.onDeleteVariant("v1")

        assertNull(viewModel.selectedVariantId.value)
    }

    @Test
    fun `onDeleteVariant of pinned variant does not crash`() = runTest(testDispatcher) {
        val v1 = RecipeVariant(id = "v1", label = "A", isPinned = true)
        val (viewModel, _) = makeViewModel(variants = mapOf("1" to listOf(v1)))
        viewModel.onRecipeSelected(sampleRecipes[0])
        advanceUntilIdle()

        viewModel.onDeleteVariant("v1")

        assertTrue(viewModel.variants.value.isEmpty())
    }

    @Test
    fun `onSaveVariant appends to variants and selects new variant`() = runTest(testDispatcher) {
        val existingVariant = RecipeVariant(id = "v1", label = "A")
        val variantRepo = FakeRecipeVariantRepository(
            initialData = mapOf("1" to listOf(existingVariant)),
            autoAssignIds = true
        )
        val viewModel =
            CollectionViewModel(FakeRecipeRepository(sampleRecipes), FakeRecipeListRepository(), variantRepo)
        viewModel.onRecipeSelected(sampleRecipes[0])
        advanceUntilIdle()

        viewModel.onSaveVariant("New Variant", sampleRecipes[0])
        advanceUntilIdle()

        assertEquals(2, viewModel.variants.value.size)
        assertFalse(viewModel.isEditingVariant.value)
        val saved = viewModel.variants.value.first { it.label == "New Variant" }
        assertEquals(viewModel.selectedVariantId.value, saved.id)
    }

    @Test
    fun `a saved variant and its displayed recipe keep the origin of the text`() = runTest(testDispatcher) {
        for (origin in listOf(true to "vendor/some-model", null to null)) {
            val viewModel = CollectionViewModel(
                FakeRecipeRepository(sampleRecipes),
                FakeRecipeListRepository(),
                FakeRecipeVariantRepository(autoAssignIds = true)
            )
            viewModel.onRecipeSelected(sampleRecipes[0])
            advanceUntilIdle()

            viewModel.onSaveVariant(
                "New",
                sampleRecipes[0].copyOf(aiGenerated = origin.first, aiModel = origin.second)
            )
            advanceUntilIdle()

            val saved = viewModel.variants.value.single()
            assertEquals(origin, saved.aiGenerated to saved.aiModel)
            val displayed = viewModel.displayedRecipe.value!!
            assertEquals(origin, displayed.aiGenerated to displayed.aiModel)
        }
    }

    @Test
    fun `clearSelectedRecipe resets variants and selectedVariantId`() = runTest(testDispatcher) {
        val v1 = RecipeVariant(id = "v1", label = "A")
        val (viewModel, _) = makeViewModel(variants = mapOf("1" to listOf(v1)))
        viewModel.onRecipeSelected(sampleRecipes[0])
        advanceUntilIdle()
        viewModel.onVariantSelected("v1")

        viewModel.clearSelectedRecipe()

        assertTrue(viewModel.variants.value.isEmpty())
        assertNull(viewModel.selectedVariantId.value)
        assertFalse(viewModel.isEditingVariant.value)
    }

    @Test
    fun `onStartCreateVariant sets isEditingVariant true`() = runTest(testDispatcher) {
        val (viewModel, _) = makeViewModel()

        viewModel.onStartCreateVariant()

        assertTrue(viewModel.isEditingVariant.value)
    }

    @Test
    fun `onCancelEditVariant clears isEditingVariant`() = runTest(testDispatcher) {
        val (viewModel, _) = makeViewModel()
        viewModel.onStartCreateVariant()

        viewModel.onCancelEditVariant()

        assertFalse(viewModel.isEditingVariant.value)
    }
}

private class FakeRecipeVariantRepository(
    initialData: Map<String, List<RecipeVariant>> = emptyMap(),
    private val autoAssignIds: Boolean = false
) : RecipeVariantRepository {
    private val data: MutableMap<String, MutableList<RecipeVariant>> =
        initialData.mapValues { it.value.toMutableList() }.toMutableMap()
    val pinnedUpdates = mutableListOf<Triple<String, String, Boolean>>() // recipeId, variantId, isPinned
    val deletedVariants = mutableListOf<String>()
    private var idCounter = 100

    override suspend fun loadVariantsForRecipe(recipeId: String): List<RecipeVariant> =
        data[recipeId]?.toList() ?: emptyList()

    override suspend fun saveVariant(recipeId: String, variant: RecipeVariant): String {
        val id = if (autoAssignIds) "generated-${idCounter++}" else variant.id ?: ""
        val stored = variant.copy(id = id)
        data.getOrPut(recipeId) { mutableListOf() }.add(stored)
        return id
    }

    override fun updateVariantIsPinned(recipeId: String, variantId: String, isPinned: Boolean) {
        pinnedUpdates.add(Triple(recipeId, variantId, isPinned))
        data[recipeId]?.replaceAll { if (it.id == variantId) it.copy(isPinned = isPinned) else it }
    }

    override fun deleteVariant(recipeId: String, variantId: String) {
        deletedVariants.add(variantId)
        data[recipeId]?.removeIf { it.id == variantId }
    }
}

private class FakeRecipeRepository(
    var recipes: List<Recipe>
) : RecipeRepository {
    var communityCalls = 0
    val fetchedById = mutableListOf<String>()
    var failing = false

    val savedRecipes = mutableListOf<Recipe>()
    val removedRecipeIds = mutableListOf<String>()
    val removedUidRecipeIds = mutableListOf<String>()

    override fun saveRecipe(recipe: Recipe) {
        savedRecipes.add(recipe)
    }

    override suspend fun loadUserRecipes(uid: String): List<Recipe> {
        return recipes.filter { it.uid == uid }
    }

    override suspend fun loadUserFavourites(uid: String, limit: Int): List<Recipe> =
        loadUserRecipes(uid).filter { it.isFavourite }.take(limit)

    override suspend fun loadCommunityRecipes(limit: Int, after: PageCursor?): RecipePage {
        communityCalls++
        if (failing) error("offline")
        val shared = recipes.filter { it.isFavourite }
        val start = (after as IndexCursor?)?.index ?: 0
        val end = start + limit
        return RecipePage(shared.drop(start).take(limit), if (shared.size < end) null else IndexCursor(end))
    }

    private class IndexCursor(val index: Int) : PageCursor

    override fun removeRecipe(recipeId: String) {
        removedRecipeIds.add(recipeId)
    }

    override fun removeRecipeUid(recipeId: String) {
        removedUidRecipeIds.add(recipeId)
    }

    override suspend fun getRecipeById(recipeId: String): Recipe? {
        fetchedById += recipeId
        return recipes.find { it.id == recipeId }
    }

    override suspend fun getLatestRecipeOfTheMonth(): com.formulae.chef.feature.model.RecipeOfTheMonth? {
        return null
    }
}

private class FakeRecipeListRepository(
    private val lists: List<RecipeList> = emptyList()
) : RecipeListRepository {
    val createdLists = mutableListOf<Pair<String, String>>() // uid to name
    val deletedListIds = mutableListOf<String>()
    val addedRecipes = mutableListOf<Triple<String, String, String>>() // uid, listId, recipeId
    val removedRecipes = mutableListOf<Triple<String, String, String>>() // uid, listId, recipeId

    override suspend fun loadUserLists(uid: String): List<RecipeList> = lists

    override fun createList(uid: String, name: String): RecipeList {
        createdLists.add(Pair(uid, name))
        return RecipeList(id = "fake-${name.hashCode()}", name = name)
    }

    override fun deleteList(uid: String, listId: String) {
        deletedListIds.add(listId)
    }

    override fun addRecipeToList(uid: String, listId: String, recipeId: String) {
        addedRecipes.add(Triple(uid, listId, recipeId))
    }

    override fun removeRecipeFromList(uid: String, listId: String, recipeId: String) {
        removedRecipes.add(Triple(uid, listId, recipeId))
    }
}

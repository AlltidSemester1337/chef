package com.formulae.chef.feature.collection.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.test.core.app.ActivityScenario
import com.formulae.chef.feature.collection.CollectionViewModel.OlderRecipes
import com.formulae.chef.feature.model.Recipe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Test

/** Uses a plain activity and not the Compose test rule, whose Espresso does not run on API 36. */
class CommunityPagingTest {
    private var shown by mutableIntStateOf(PAGE)
    private var older by mutableStateOf(OlderRecipes.AVAILABLE)
    private var searching by mutableStateOf(false)
    private var loads = 0
    private val listState = LazyListState()

    private fun show(test: suspend () -> Unit) {
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    CommunityTabContent(
                        recipes = List(shown) { Recipe(id = "r$it", title = "Recipe $it") },
                        footer = communityFooter(older, searching),
                        listState = listState,
                        onLoadMore = {
                            loads++
                            older = OlderRecipes.LOADING
                        },
                        onRecipeClick = {},
                        savedOriginalIds = emptySet(),
                        onSaveToggle = {}
                    )
                }
            }
            runBlocking {
                delay(SETTLE_MS)
                withContext(Dispatchers.Main) { test() }
            }
        }
    }

    private suspend fun pageArrives(newRecipes: Int) {
        shown += newRecipes
        older = OlderRecipes.AVAILABLE
        delay(SETTLE_MS)
    }

    @Test
    fun nextPageLoadsOnlyWhenTheEndIsReached() = show {
        assertEquals("nothing loads at the top", 0, loads)

        listState.scrollToItem(listState.layoutInfo.totalItemsCount - 1)
        delay(SETTLE_MS)
        assertEquals(1, loads)

        pageArrives(PAGE)
        assertEquals("the new page pushed the end off screen", 1, loads)
    }

    @Test
    fun loadingContinuesWhenAPageAddsNothingToShow() {
        shown = 0
        show {
            assertEquals(1, loads)
            pageArrives(0) // e.g. a page with only the user's own recipes
            assertEquals(2, loads)
        }
    }

    @Test
    fun searchDoesNotLoadByItself() {
        shown = 0
        searching = true
        show { assertEquals(0, loads) }
    }

    private companion object {
        const val PAGE = 50
        const val SETTLE_MS = 700L
    }
}

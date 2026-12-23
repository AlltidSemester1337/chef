package com.formulae.chef.feature.collection.ui

import com.formulae.chef.feature.collection.CollectionViewModel.OlderRecipes
import org.junit.Assert.assertEquals
import org.junit.Test

class CommunityFooterTest {
    @Test
    fun `older recipes load by themselves when browsing`() {
        assertEquals(CommunityFooter.LOAD_WHEN_SEEN, communityFooter(OlderRecipes.AVAILABLE, isSearching = false))
    }

    @Test
    fun `a search never loads older recipes by itself`() {
        OlderRecipes.entries.forEach {
            assert(communityFooter(it, isSearching = true) != CommunityFooter.LOAD_WHEN_SEEN)
        }
        assertEquals(CommunityFooter.SEARCH_OLDER_BUTTON, communityFooter(OlderRecipes.AVAILABLE, isSearching = true))
    }

    @Test
    fun `a failed load is not repeated by itself`() {
        assertEquals(CommunityFooter.RETRY_BUTTON, communityFooter(OlderRecipes.FAILED, isSearching = false))
    }
}

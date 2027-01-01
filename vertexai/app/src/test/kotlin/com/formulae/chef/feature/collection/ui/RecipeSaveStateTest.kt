package com.formulae.chef.feature.collection.ui

import com.formulae.chef.feature.model.Recipe
import org.junit.Assert.assertEquals
import org.junit.Test

class RecipeSaveStateTest {

    private val original = Recipe(id = "original", uid = "other")
    private val copy = Recipe(id = "copy", uid = "me", copyId = "original")

    @Test
    fun `the user's own recipe has no bookmark, their copy has a filled one`() {
        assertEquals(RecipeSaveState.Own, recipeSaveState(Recipe(id = "mine"), true, emptyMap()))
        assertEquals(RecipeSaveState.IsCopy, recipeSaveState(copy, true, mapOf("original" to copy)))
    }

    @Test
    fun `someone else's recipe is saved when there is a copy of its original`() {
        val copies = mapOf("original" to copy)

        assertEquals(RecipeSaveState.NotSaved, recipeSaveState(original, false, emptyMap()))
        assertEquals(RecipeSaveState.Saved(copy), recipeSaveState(original, false, copies))
        val theirCopy = Recipe(id = "theirs", uid = "third", copyId = "original")
        assertEquals(RecipeSaveState.Saved(copy), recipeSaveState(theirCopy, false, copies))
    }
}

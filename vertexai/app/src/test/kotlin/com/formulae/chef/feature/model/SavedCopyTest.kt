package com.formulae.chef.feature.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedCopyTest {

    private val original = Recipe(
        id = "original",
        uid = "other",
        title = "Soup",
        summary = "Warm",
        ingredients = listOf(Ingredient("Carrot", "2", "pcs")),
        instructions = listOf("Boil"),
        imageUrl = "https://example.com/soup.jpg",
        videoUrl = "https://example.com/soup.mp4",
        updatedAt = "2026-01-01T00:00:00Z",
        tags = listOf("vegan"),
        aiGenerated = true,
        aiModel = "model"
    )

    @Test
    fun `a copy keeps the content and gets its own identity`() {
        val copy = original.asSavedCopy("me", "2027-01-01T00:00:00Z")

        assertEquals(
            original.copyOf(
                id = savedCopyId("me", "original"),
                uid = "me",
                copyId = "original",
                isFavourite = true,
                updatedAt = "2027-01-01T00:00:00Z",
                videoUrl = null
            ),
            copy
        )
        assertNull(copy.videoUrl)
    }

    @Test
    fun `the copy's ID is one per user and original, and valid for the rules`() {
        val id = savedCopyId("me", "original")

        assertEquals(id, savedCopyId("me", "original"))
        assertNotEquals(id, savedCopyId("you", "original"))
        assertNotEquals(id, savedCopyId("me", "another"))
        assertTrue(id.matches(Regex("[A-Za-z0-9_-]{1,64}")))
    }
}

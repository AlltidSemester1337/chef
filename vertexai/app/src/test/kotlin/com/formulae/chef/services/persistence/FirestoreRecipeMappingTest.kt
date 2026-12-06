package com.formulae.chef.services.persistence

import com.formulae.chef.feature.model.Ingredient
import com.formulae.chef.feature.model.Recipe
import com.formulae.chef.feature.model.RecipeVariant
import com.formulae.chef.feature.model.normalizedFromFirestore
import com.google.firebase.firestore.util.CustomClassMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * Runs Firestore's own mapper (what DocumentSnapshot.toObject uses) on crafted document data, to
 * pin down which malformed recipes it lets through and that the read path cleans them up.
 */
class FirestoreRecipeMappingTest {

    private fun recipeData(vararg fields: Pair<String, Any?>): Map<String, Any?> =
        mapOf("id" to "r1", "uid" to "attacker", "title" to "Soppa") + fields

    private fun <T> map(data: Map<String, Any?>, clazz: Class<T>): T =
        CustomClassMapper.convertToCustomClass(data, clazz, null)

    @Test
    fun `mapper keeps a null array element in a List of String without throwing`() {
        val recipe = map(recipeData("tags" to listOf("vegan", null)), Recipe::class.java)

        assertEquals(2, recipe.tags.size)
        assertNull((recipe.tags as List<String?>)[1])
    }

    @Test
    fun `mapper throws on wrongly typed elements, so such documents are already skipped`() {
        // The rules cannot check element types, so the app relies on this.
        val wrong = listOf(
            "tags" to listOf("vegan", 42L),
            "tags" to listOf(true),
            "tags" to listOf(mapOf("text" to "x")),
            "instructions" to listOf(listOf("x")),
            "ingredients" to listOf("Morot")
        )
        for (field in wrong) {
            assertThrows(field.toString(), RuntimeException::class.java) {
                map(recipeData(field), Recipe::class.java)
            }
        }
    }

    @Test
    fun `normalized recipe has no null elements in any list`() {
        val data = recipeData(
            "tags" to listOf(null, "vegan"),
            "instructions" to listOf("Koka", null),
            "ingredients" to listOf(null, mapOf("name" to "Morot", "quantity" to "2", "unit" to "st")),
            "nutrientsPerServing" to listOf(null)
        )

        val recipe = map(data, Recipe::class.java).normalizedFromFirestore("r1")

        assertEquals(listOf("vegan"), recipe.tags)
        assertEquals(listOf("Koka"), recipe.instructions)
        assertEquals(listOf(Ingredient("Morot", "2", "st")), recipe.ingredients)
        assertEquals(emptyList<Any>(), recipe.nutrientsPerServing)
        // The Community search that crashed (F1) now runs over the tags.
        assertEquals(false, recipe.tags.any { it.contains("x", ignoreCase = true) })
    }

    @Test
    fun `normalized recipe takes its id from the document, also when the field is missing`() {
        val recipe = map(recipeData() - "id", Recipe::class.java)

        assertNull(recipe.id)
        assertEquals("doc-1", recipe.normalizedFromFirestore("doc-1").id)
    }

    @Test
    fun `normalized variant has no null elements and takes its id from the document`() {
        val data = mapOf(
            "label" to "Vegansk",
            "title" to "Soppa",
            "instructions" to listOf(null, "Koka"),
            "ingredients" to listOf(null),
            "nutrientsPerServing" to listOf(null)
        )

        val variant = map(data, RecipeVariant::class.java).normalizedFromFirestore("v1")

        assertEquals("v1", variant.id)
        assertEquals(listOf("Koka"), variant.instructions)
        assertEquals(emptyList<Any>(), variant.ingredients)
        assertEquals(emptyList<Any>(), variant.nutrientsPerServing)
    }
}

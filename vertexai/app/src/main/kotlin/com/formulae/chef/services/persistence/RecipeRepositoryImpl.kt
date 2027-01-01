package com.formulae.chef.services.persistence

import android.util.Log
import com.formulae.chef.feature.model.Recipe
import com.formulae.chef.feature.model.RecipeOfTheMonth
import com.formulae.chef.feature.model.normalizedFromFirestore
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

class RecipeRepositoryImpl(
    private val firestore: FirebaseFirestore = FirebaseInstance.firestore
) : RecipeRepository {
    private val recipes get() = firestore.collection(FirestorePaths.RECIPES)

    override fun saveRecipe(recipe: Recipe) {
        val documentRef = recipe.id?.let { recipes.document(it) } ?: recipes.document()
        // The rules require updatedAt; recipes from chat already carry it.
        val updatedAt = recipe.updatedAt.ifBlank { Instant.now().toString() }
        val recipeWithId = recipe.copy(id = documentRef.id, updatedAt = updatedAt)

        documentRef.set(recipeWithId).addOnCompleteListener { task ->
            if (task.isSuccessful) {
                Log.d("Firestore", "Recipe ${documentRef.id} saved successfully!")
            } else {
                Log.e("Firestore", "Failed to add new recipe: ", task.exception)
            }
        }
    }

    override suspend fun saveCopy(recipe: Recipe) {
        recipes.document(requireNotNull(recipe.id)).set(recipe).await()
    }

    // Sorted client-side: every recipe is read anyway, so an index would not save anything.
    override suspend fun loadUserRecipes(uid: String): List<Recipe> =
        toRecipes(documents(recipes.whereEqualTo("uid", uid))).sortedByDescending { it.updatedAtTimestamp }

    // This query and the next need the composite indexes in firestore.indexes.json.
    override suspend fun loadUserFavourites(uid: String, limit: Int): List<Recipe> =
        toRecipes(documents(recipes.whereEqualTo("uid", uid).newestFavourites(limit)))

    override suspend fun loadCommunityRecipes(limit: Int, after: PageCursor?): RecipePage {
        val query = recipes.newestFavourites(limit)
        val documents = documents(if (after == null) query else query.startAfter((after as DocumentCursor).last))
        // Counted before malformed documents are skipped, so that one of them does not end the paging.
        val next = if (documents.size < limit) null else DocumentCursor(documents.last())
        return RecipePage(toRecipes(documents), next)
    }

    // A document and not its updatedAt: several recipes may have the same time.
    private class DocumentCursor(val last: DocumentSnapshot) : PageCursor

    private fun Query.newestFavourites(limit: Int): Query =
        whereEqualTo("isFavourite", true)
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .limit(limit.toLong())

    private suspend fun documents(query: Query): List<DocumentSnapshot> = query.get().await().documents

    // Mapping many documents takes time, so it is kept off the main thread.
    private suspend fun toRecipes(documents: List<DocumentSnapshot>): List<Recipe> =
        withContext(Dispatchers.Default) {
            documents.toObjectsSkippingInvalid(Recipe::class.java, ::finishRecipe)
        }

    override fun removeRecipe(recipeId: String) {
        recipes.document(recipeId).delete()
            .addOnSuccessListener {
                Log.d("Firestore", "Recipe $recipeId deleted successfully")
            }
            .addOnFailureListener { e ->
                Log.e("Firestore", "Error deleting recipe", e)
            }
    }

    // Orphaned = uid field absent (not null): Recipe.uid is a non-null String, so toObject() would
    // throw on an explicit null.
    override fun removeRecipeUid(recipeId: String) {
        recipes.document(recipeId).update("uid", FieldValue.delete())
            .addOnSuccessListener {
                Log.d("Firestore", "Recipe $recipeId updated successfully")
            }
            .addOnFailureListener { e ->
                Log.e("Firestore", "Error updating recipe", e)
            }
    }

    override suspend fun getRecipeById(recipeId: String): Recipe? {
        return recipes.document(recipeId).get().await().toObjectOrNull(Recipe::class.java, ::finishRecipe)
    }

    override suspend fun getLatestRecipeOfTheMonth(): RecipeOfTheMonth? {
        return firestore.collection(FirestorePaths.RECIPE_OF_THE_MONTH)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(1)
            .get()
            .await()
            .documents
            .firstOrNull()
            ?.let { doc -> doc.toObject(RecipeOfTheMonth::class.java)?.apply { id = doc.id } }
    }
}

private fun finishRecipe(recipe: Recipe, doc: DocumentSnapshot): Recipe = recipe.normalizedFromFirestore(doc.id)

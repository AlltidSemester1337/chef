package com.formulae.chef.feature.collection

import android.util.Log
import com.formulae.chef.feature.model.Recipe
import com.formulae.chef.feature.model.isOwnedBy
import com.formulae.chef.services.persistence.LikeRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What the recipe screen shows about likes. Never who liked. */
data class RecipeLikeState(
    val count: Int,
    val isLiked: Boolean,
    /** False on the user's own recipe, which shows only the count. */
    val canLike: Boolean
)

/**
 * The likes of the open recipe. A tap is shown at once and written after it, one write at a time per
 * recipe, so that fast taps cannot count twice. A failed write puts back what the server last had.
 */
class RecipeLikeStateHolder(
    private val repository: LikeRepository,
    private val scope: CoroutineScope
) {
    private data class Key(val uid: String, val recipeId: String)

    private class Entry(val key: Key, val canLike: Boolean, var savedCount: Int, var savedLiked: Boolean) {
        var wantedLiked = savedLiked

        fun toState(): RecipeLikeState {
            val others = (savedCount - if (savedLiked) 1 else 0).coerceAtLeast(0)
            return RecipeLikeState(others + if (wantedLiked) 1 else 0, wantedLiked, canLike)
        }
    }

    private val _state = MutableStateFlow<RecipeLikeState?>(null)

    /** Null shows nothing: not a shared recipe, signed out, still loading or not loadable. */
    val state: StateFlow<RecipeLikeState?> = _state.asStateFlow()

    private val _saveFailed = MutableStateFlow(false)
    val saveFailed: StateFlow<Boolean> = _saveFailed.asStateFlow()

    private var current: Entry? = null
    private var loadJob: Job? = null

    // Recipes with a write under way. Opening one again continues with it, without reading.
    private val saving = mutableMapOf<Key, Entry>()

    /** At most two reads: the count, and the user's own mark on someone else's recipe. */
    fun onRecipeOpened(uid: String?, recipe: Recipe) {
        clear()
        val recipeId = recipe.id ?: return
        if (uid == null || !recipe.isFavourite) return
        val key = Key(uid, recipeId)
        saving[key]?.let {
            show(it)
            return
        }
        val canLike = !recipe.isOwnedBy(uid)
        loadJob = scope.launch {
            try {
                coroutineScope {
                    val count = async { repository.loadCount(recipeId) }
                    val liked = canLike && repository.isLiked(uid, recipeId)
                    show(Entry(key, canLike, count.await(), liked))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load the likes of $recipeId", e)
            }
        }
    }

    fun clear() {
        loadJob?.cancel()
        current = null
        _state.value = null
    }

    fun onToggle() {
        val entry = current ?: return
        if (!entry.canLike) return
        entry.wantedLiked = !entry.wantedLiked
        publish(entry)
        if (entry.key in saving) return
        saving[entry.key] = entry
        scope.launch { save(entry) }
    }

    fun onSaveFailureShown() {
        _saveFailed.value = false
    }

    private suspend fun save(entry: Entry) {
        try {
            while (entry.wantedLiked != entry.savedLiked) {
                val liked = entry.wantedLiked
                entry.savedCount = repository.setLiked(entry.key.uid, entry.key.recipeId, liked)
                entry.savedLiked = liked
                publish(entry)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save a like of ${entry.key.recipeId}", e)
            entry.wantedLiked = entry.savedLiked
            publish(entry)
            _saveFailed.value = true
        } finally {
            saving.remove(entry.key)
        }
    }

    private fun show(entry: Entry) {
        current = entry
        publish(entry)
    }

    private fun publish(entry: Entry) {
        if (current === entry) _state.value = entry.toState()
    }

    private companion object {
        const val TAG = "RecipeLikeStateHolder"
    }
}

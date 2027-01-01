package com.formulae.chef.feature.model

import java.security.MessageDigest

private const val SAVED_COPY_ID_BYTES = 16

/** The recipe a saved copy points at: the original, also when this recipe is a copy itself. */
val Recipe.originalRecipeId: String? get() = copyId ?: id

/**
 * Document ID of [uid]'s copy of a recipe. It follows from the two, so saving again (another
 * device, a restart) writes the same document instead of a second one. Hashed, so that the uid
 * cannot be read from the ID once the copy is orphaned by an account deletion.
 */
fun savedCopyId(uid: String, originalRecipeId: String): String =
    MessageDigest.getInstance("SHA-256")
        .digest("$uid/$originalRecipeId".toByteArray())
        .take(SAVED_COPY_ID_BYTES)
        .joinToString("") { "%02x".format(it) }

/**
 * [uid]'s own copy of this recipe. The video is left behind: only the recipe-of-the-month job may
 * set it (firestore.rules).
 */
fun Recipe.asSavedCopy(uid: String, savedAt: String): Recipe {
    val original = requireNotNull(originalRecipeId) { "Only a stored recipe can be copied" }
    return copyOf(
        id = savedCopyId(uid, original),
        uid = uid,
        copyId = original,
        isFavourite = true,
        updatedAt = savedAt,
        videoUrl = null
    )
}

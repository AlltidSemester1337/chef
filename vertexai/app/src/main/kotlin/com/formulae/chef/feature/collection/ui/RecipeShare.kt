package com.formulae.chef.feature.collection.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.Toast
import com.formulae.chef.feature.collection.parseTips
import com.formulae.chef.feature.model.Recipe
import com.formulae.chef.feature.model.scaledToServings

/** The reader of a shared text never sees the app's notices about AI, so the text says it. */
internal const val SHARE_AI_NOTICE = "AI-generated recipe. It may contain mistakes, so use your own judgment."

internal const val SHARE_SIGNATURE = "Shared from Chef"

internal const val SHARE_LINK_INTRO = "Get the full recipe on Chef (you may need to sign in):"

/**
 * What the share button sends to other apps: a short invitation with a link when the recipe has a
 * page on the web, otherwise the whole recipe, as a chat is no place for a long text.
 */
internal fun buildRecipeShareText(
    recipe: Recipe,
    servings: Int?,
    webBaseUrl: String = "",
    isVariant: Boolean = false
): String {
    val link = recipeWebLink(recipe, webBaseUrl, isVariant) ?: return fullRecipeText(recipe, servings)
    val teaser = listOfNotNull(
        "🍳 ${recipe.title.trim()}",
        formatPrepCookTime(recipe.prepTime, recipe.cookingTime)
    )
    return teaser.joinToString("\n") + "\n\n$SHARE_LINK_INTRO\n$link"
}

/** [recipe] as plain text without image or IDs, with the quantities scaled to [servings] as on screen. */
private fun fullRecipeText(recipe: Recipe, servings: Int?): String {
    val scaled = recipe.scaledToServings(servings)
    val servingsText = when (servings) {
        null -> recipe.servings?.trim()?.takeIf { it.isNotEmpty() }
        1 -> "1 serving"
        else -> "$servings servings"
    }
    val header = listOfNotNull(
        scaled.title.trim(),
        servingsText,
        formatPrepCookTime(scaled.prepTime, scaled.cookingTime)
    )
    val ingredients = scaled.ingredients.mapNotNull { ingredient ->
        listOfNotNull(ingredient.quantity, ingredient.unit, ingredient.name)
            .filter { it.isNotBlank() }
            .joinToString(" ") { it.trim() }
            .takeIf { it.isNotEmpty() }
            ?.let { "- $it" }
    }
    val steps = scaled.instructions
        .filter { it.isNotBlank() }
        .mapIndexed { index, step -> "${index + 1}. ${step.trim()}" }
    val tips = scaled.tipsAndTricks?.let { parseTips(it) }.orEmpty().map { "- $it" }
    val footer = listOfNotNull(SHARE_AI_NOTICE.takeIf { scaled.aiGenerated == true }, SHARE_SIGNATURE)

    return listOf(
        header,
        section("Ingredients", ingredients),
        section("Instructions", steps),
        section("Tips", tips),
        footer
    )
        .filter { it.isNotEmpty() }
        .joinToString("\n\n") { it.joinToString("\n") }
}

/**
 * Where [recipe] can be read on the web, or null when there is no page showing what is shared: the
 * web has only saved recipes that are shared with the community, and never their variants.
 */
private fun recipeWebLink(recipe: Recipe, webBaseUrl: String, isVariant: Boolean): String? {
    val base = webBaseUrl.trim().trimEnd('/')
    val id = recipe.id
    if (base.isEmpty() || id.isNullOrBlank() || !recipe.isFavourite || isVariant) return null
    return "$base/r/$id"
}

private fun section(heading: String, lines: List<String>): List<String> =
    if (lines.isEmpty()) emptyList() else listOf(heading) + lines

/** Opens Android's share sheet with [text]. */
internal fun shareRecipeText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, text)
    try {
        context.startActivity(Intent.createChooser(send, "Share recipe"))
    } catch (e: ActivityNotFoundException) {
        Log.e("RecipeShare", "Nothing to share the recipe with", e)
        Toast.makeText(context, "No app available to share with.", Toast.LENGTH_SHORT).show()
    }
}

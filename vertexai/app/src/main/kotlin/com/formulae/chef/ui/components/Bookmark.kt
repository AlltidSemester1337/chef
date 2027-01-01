package com.formulae.chef.ui.components

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.ui.graphics.vector.ImageVector
import com.formulae.chef.R

internal fun bookmarkIcon(isSaved: Boolean): ImageVector =
    if (isSaved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder

/** What tapping the bookmark does, for screen readers. */
@StringRes
internal fun bookmarkAction(isSaved: Boolean): Int =
    if (isSaved) R.string.remove_saved_recipe else R.string.save_recipe

@StringRes
internal fun bookmarkStateName(isSaved: Boolean): Int =
    if (isSaved) R.string.recipe_saved else R.string.recipe_not_saved

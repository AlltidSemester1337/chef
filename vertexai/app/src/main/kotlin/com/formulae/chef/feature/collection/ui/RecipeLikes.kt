package com.formulae.chef.feature.collection.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.formulae.chef.R
import com.formulae.chef.feature.collection.RecipeLikeState
import com.formulae.chef.ui.theme.AppTypography
import com.formulae.chef.ui.theme.Terracotta200
import com.formulae.chef.ui.theme.Terracotta600
import com.formulae.chef.ui.theme.TextPrimary
import com.formulae.chef.ui.theme.TextSecondary

/**
 * A heart, unlike the bookmark that saves a recipe and the thumb on chat replies. A button on others'
 * recipes; on the user's own, only the number, and nothing before the first like.
 */
@Composable
internal fun RecipeLikes(state: RecipeLikeState, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    if (!state.canLike && state.count < 1) return
    val countText = pluralStringResource(R.plurals.like_count, state.count, state.count)

    Spacer(modifier = Modifier.height(8.dp))
    if (!state.canLike) {
        Row(
            modifier = modifier.semantics(mergeDescendants = true) {},
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.FavoriteBorder,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(16.dp)
            )
            Text(text = countText, style = AppTypography.bodyMedium.copy(color = TextSecondary))
        }
        return
    }

    val label = stringResource(if (state.isLiked) R.string.liked else R.string.like)
    val description = if (state.count < 1) {
        stringResource(R.string.like_description)
    } else {
        stringResource(R.string.like_description_with_count, countText)
    }
    val stateText = stringResource(if (state.isLiked) R.string.liked else R.string.not_liked)
    OutlinedButton(
        onClick = onToggle,
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics {
                contentDescription = description
                stateDescription = stateText
            },
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, Terracotta200)
    ) {
        // TalkBack reads the button's description and state instead.
        Row(
            modifier = Modifier.clearAndSetSemantics {},
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (state.isLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                contentDescription = null,
                tint = Terracotta600,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = if (state.count < 1) {
                    label
                } else {
                    stringResource(
                        R.string.like_label_with_count,
                        label,
                        state.count
                    )
                },
                style = AppTypography.labelLarge.copy(color = TextPrimary)
            )
        }
    }
}

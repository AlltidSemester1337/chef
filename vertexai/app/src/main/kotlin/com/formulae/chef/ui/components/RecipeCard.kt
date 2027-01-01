package com.formulae.chef.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil.compose.rememberAsyncImagePainter
import com.formulae.chef.ui.theme.AppTypography
import com.formulae.chef.ui.theme.GenerativeAISample
import com.formulae.chef.ui.theme.Terracotta100
import com.formulae.chef.ui.theme.Terracotta600
import com.formulae.chef.ui.theme.TextPrimary
import com.formulae.chef.ui.theme.White

private const val TITLE_MAX_LINES = 3

@Composable
fun RecipeCard(
    title: String,
    imageUrl: String?,
    showBookmark: Boolean = false,
    onBookmarkClick: (() -> Unit)? = null,
    // Whether the user has saved this recipe; null where the bookmark does something else.
    isSaved: Boolean? = null,
    bookmarkDescription: String? = null,
    onAddToListClick: (() -> Unit)? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(123.dp)
                .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                .background(Terracotta100)
        ) {
            if (!imageUrl.isNullOrEmpty()) {
                Image(
                    painter = rememberAsyncImagePainter(imageUrl),
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
            }

            // The 48 dp touch targets give the 32 dp buttons their 8 dp distance from the corner.
            Row(modifier = Modifier.align(Alignment.TopEnd)) {
                if (onAddToListClick != null) {
                    CardActionButton(
                        icon = Icons.Filled.PlaylistAdd,
                        contentDescription = "Add to list",
                        onClick = onAddToListClick
                    )
                }

                if (showBookmark) {
                    val description = bookmarkDescription ?: stringResource(bookmarkAction(isSaved == true))
                    val state = isSaved?.let { stringResource(bookmarkStateName(it)) }
                    CardActionButton(
                        icon = bookmarkIcon(isSaved == true),
                        contentDescription = description,
                        onClick = { onBookmarkClick?.invoke() },
                        tint = if (isSaved == true) Terracotta600 else TextPrimary,
                        modifier = Modifier.semantics { state?.let { stateDescription = it } }
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(bottomStart = 8.dp, bottomEnd = 8.dp))
                .background(Terracotta100)
                .padding(8.dp)
        ) {
            Text(
                text = title,
                style = AppTypography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontStyle = FontStyle.Italic,
                    color = TextPrimary
                ),
                // minLines == maxLines reserves exactly three lines of height, so the
                // title background is the same height for every card (#51) while
                // still scaling with the user's font size.
                minLines = TITLE_MAX_LINES,
                maxLines = TITLE_MAX_LINES,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CardActionButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = TextPrimary
) {
    IconButton(onClick = onClick, modifier = modifier.size(48.dp)) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(White),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(20.dp),
                tint = tint
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFFFDFC)
@Composable
private fun RecipeCardPreview() {
    GenerativeAISample {
        RecipeCard(
            title = "Creamy Tuscan Pasta with Sun-Dried Tomatoes",
            imageUrl = null,
            showBookmark = true,
            onBookmarkClick = {},
            onClick = {},
            modifier = Modifier.padding(16.dp)
        )
    }
}

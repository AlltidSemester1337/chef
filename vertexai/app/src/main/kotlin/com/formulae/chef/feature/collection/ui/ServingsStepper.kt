package com.formulae.chef.feature.collection.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.formulae.chef.ui.theme.AppTypography
import com.formulae.chef.ui.theme.Terracotta200
import com.formulae.chef.ui.theme.TextPrimary

/**
 * Compact "– 4 servings +" control. Has no leading padding so it lines up with the left edge of
 * the ingredient list below it (#58).
 */
@Composable
internal fun ServingsStepper(
    servings: Int,
    maxServings: Int,
    onServingsChanged: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        StepperButton(
            // At the start edge, so the control still lines up with the ingredient list.
            alignment = Alignment.CenterStart,
            icon = Icons.Default.Remove,
            contentDescription = "Decrease servings",
            enabled = servings > 1,
            onClick = { onServingsChanged(servings - 1) }
        )
        Text(
            text = if (servings == 1) "1 serving" else "$servings servings",
            style = AppTypography.labelMedium.copy(color = TextPrimary),
            // Screen readers announce the new count when it changes.
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        StepperButton(
            alignment = Alignment.CenterEnd,
            icon = Icons.Default.Add,
            contentDescription = "Increase servings",
            enabled = servings < maxServings,
            onClick = { onServingsChanged(servings + 1) }
        )
    }
}

/** A 32 dp button inside a 48 dp touch target. */
@Composable
private fun StepperButton(
    alignment: Alignment,
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(8.dp)
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(48.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = alignment
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(shape)
                .border(1.dp, Terracotta200, shape)
                .indication(interactionSource, ripple())
                .alpha(if (enabled) 1f else 0.38f),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = TextPrimary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PreviewServingsStepper() {
    ServingsStepper(servings = 4, maxServings = 30, onServingsChanged = {})
}

package com.formulae.chef.feature.chat.ui

import android.provider.Settings
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.formulae.chef.R
import com.formulae.chef.ui.theme.AppTypography
import com.formulae.chef.ui.theme.Terracotta600
import com.formulae.chef.ui.theme.TextSecondary

/** What Chef is doing while a reply is pending. No times or progress: they are not known. */
enum class ReplyPhase(val status: String) {
    THINKING("Chef is thinking…"),
    PREPARING_RECIPE("Preparing your recipe…")
}

/**
 * Shown on Chef's side of the chat until the reply is complete. Screen readers announce the status,
 * and the hat stands still when animations are turned off in the system settings.
 */
@Composable
fun ChefWorkingIndicator(phase: ReplyPhase, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
    ) {
        val context = LocalContext.current
        val animationsEnabled = remember(context) {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        }
        ChefHat(if (animationsEnabled) Modifier.rocking() else Modifier)
        Text(
            text = phase.status,
            style = AppTypography.bodyMedium.copy(color = TextSecondary)
        )
    }
}

@Composable
private fun ChefHat(modifier: Modifier = Modifier) {
    Icon(
        painter = painterResource(R.drawable.ic_chef_hat),
        contentDescription = null,
        tint = Terracotta600,
        modifier = modifier.size(28.dp)
    )
}

@Composable
private fun Modifier.rocking(): Modifier {
    val angle by rememberInfiniteTransition(label = "chefWorking").animateFloat(
        initialValue = -12f,
        targetValue = 12f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 600), RepeatMode.Reverse),
        label = "chefHatAngle"
    )
    // Read in the layer block, so the animation only redraws and never recomposes.
    return graphicsLayer { rotationZ = angle }
}

@Preview(showBackground = true)
@Composable
private fun ChefWorkingIndicatorPreview() {
    ChefWorkingIndicator(phase = ReplyPhase.PREPARING_RECIPE)
}

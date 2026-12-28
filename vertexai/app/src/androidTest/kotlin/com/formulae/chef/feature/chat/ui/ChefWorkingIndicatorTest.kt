package com.formulae.chef.feature.chat.ui

import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test

class ChefWorkingIndicatorTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun showsStatusInAPoliteLiveRegion() {
        // The animation never ends, so the test clock must not wait for it.
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            ChefWorkingIndicator(phase = ReplyPhase.THINKING)
        }

        composeTestRule.onNodeWithText(ReplyPhase.THINKING.status)
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
    }
}

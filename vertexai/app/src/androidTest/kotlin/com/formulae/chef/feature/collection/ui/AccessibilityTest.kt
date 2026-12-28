package com.formulae.chef.feature.collection.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.formulae.chef.feature.chat.ui.ChatBubbleItem
import com.formulae.chef.feature.chat.ui.ChatMessage
import com.formulae.chef.feature.chat.ui.MessageInput
import com.formulae.chef.feature.chat.ui.Participant
import com.formulae.chef.feature.model.Recipe
import com.formulae.chef.ui.components.SegmentedTabRow
import org.junit.Rule
import org.junit.Test

class AccessibilityTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun hasState(state: String) =
        SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, state)

    @Test
    fun servingsButtonsAre48Dp() {
        composeTestRule.setContent {
            ServingsStepper(servings = 4, maxServings = 30, onServingsChanged = {})
        }

        listOf("Decrease servings", "Increase servings").forEach {
            composeTestRule.onNodeWithContentDescription(it).assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        }
    }

    @Test
    fun tabsAre48DpHigh() {
        composeTestRule.setContent {
            SegmentedTabRow(tabs = listOf("Ingredients", "Instructions"), selectedIndex = 0, onTabSelected = {})
        }

        composeTestRule.onNodeWithText("Instructions").assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun microphoneIsA48DpTarget() {
        composeTestRule.setContent {
            MessageInput(onSendMessage = {})
        }

        composeTestRule.onNodeWithContentDescription("Voice input")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .assert(hasState("Not recording"))
    }

    @Test
    fun likeButtonTellsItsState() {
        composeTestRule.setContent {
            ChatBubbleItem(
                chatMessage = ChatMessage(text = "Hello", participant = Participant.MODEL, isLiked = true),
                onStarClicked = {},
                onLikeClicked = {},
                onRecipeClick = {},
                onRecipeStarredFromGrid = { _, _ -> }
            )
        }

        composeTestRule.onNodeWithContentDescription("Like response").assert(hasState("Liked"))
    }

    @Test
    fun cookingStepTellsWhetherItIsDone() {
        composeTestRule.setContent {
            val scrollState = rememberScrollState()
            Column {
                CookingModeContent(
                    recipe = Recipe(title = "Test", instructions = listOf("Chop.", "Fry.")),
                    showIngredients = false,
                    checkedSteps = setOf(0),
                    scrollState = scrollState,
                    onStepChecked = {},
                    onStepUnchecked = {}
                )
            }
        }

        composeTestRule.onNodeWithText("1. Chop.").assert(hasState("Done"))
        composeTestRule.onNodeWithText("2. Fry.").assert(hasState("Not done"))
    }
}

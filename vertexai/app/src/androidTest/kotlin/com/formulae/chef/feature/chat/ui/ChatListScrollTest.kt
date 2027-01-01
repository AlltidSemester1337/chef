package com.formulae.chef.feature.chat.ui

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.formulae.chef.feature.model.Recipe
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ChatListScrollTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val history = (1..10).map {
        ChatMessage(id = "old$it", text = "Older message $it", participant = Participant.USER)
    }
    private val question = ChatMessage(id = "q", text = "A question", participant = Participant.USER)
    private val longText = (1..80).joinToString("\n") { "Line $it of the reply" }

    private var messages by mutableStateOf(history)
    private var phase by mutableStateOf<ReplyPhase?>(null)
    private lateinit var listState: LazyListState

    private fun showChat() {
        // The working indicator never stops animating, so the test clock must not wait for it.
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            listState = rememberLazyListState()
            ChatList(
                chatMessages = messages,
                listState = listState,
                onStarClicked = {},
                onLikeClicked = {},
                onRecipeClick = {},
                onRecipeStarredFromGrid = { _, _ -> },
                workingPhase = phase,
                modifier = Modifier.height(400.dp).testTag("chat")
            )
        }
        settle()
    }

    private fun settle() {
        repeat(5) { composeTestRule.mainClock.advanceTimeByFrame() }
        composeTestRule.waitForIdle()
    }

    private fun send() {
        messages = messages + question
        phase = ReplyPhase.THINKING
        settle()
    }

    private fun receive(text: String) {
        messages = messages + ChatMessage(id = "a", text = text, participant = Participant.MODEL, isPending = true)
        settle()
    }

    private fun finish(reply: ChatMessage) {
        messages = messages.map { if (it.id == reply.id) reply else it }
        phase = null
        settle()
    }

    /** The first line sits at the top of the list, just inside its 16 dp content padding. */
    private fun assertStartsAtTop(text: String) {
        val list = composeTestRule.onNodeWithTag("chat").getUnclippedBoundsInRoot()
        val node = composeTestRule.onNodeWithText(text, substring = true).getUnclippedBoundsInRoot()
        assertEquals((list.top + 16.dp).value, node.top.value, 1f)
    }

    private fun assertAtBottom() {
        composeTestRule.runOnIdle {
            assertEquals(0, listState.firstVisibleItemIndex)
            assertEquals(0, listState.firstVisibleItemScrollOffset)
        }
    }

    @Test
    fun sendingShowsTheMessageAndTheIndicator() {
        showChat()
        composeTestRule.runOnIdle { listState.requestScrollToItem(5) }
        settle()

        send()

        assertAtBottom()
        composeTestRule.onNodeWithText("A question").assertIsDisplayed()
        composeTestRule.onNodeWithText(ReplyPhase.THINKING.status).assertIsDisplayed()
    }

    @Test
    fun aLongReplyStartsAtTheTopAndStaysThereWhenFinished() {
        showChat()
        send()

        receive(longText)
        assertStartsAtTop("Line 1 of the reply")

        finish(ChatMessage(id = "a", text = longText, participant = Participant.MODEL))
        assertStartsAtTop("Line 1 of the reply")
    }

    @Test
    fun aShortReplyIsShownAtTheBottom() {
        showChat()
        send()

        receive("A short reply")
        finish(ChatMessage(id = "a", text = "A short reply", participant = Participant.MODEL))

        assertAtBottom()
        composeTestRule.onNodeWithText("A short reply").assertIsDisplayed()
        composeTestRule.onNodeWithText("A question").assertIsDisplayed()
    }

    @Test
    fun longTextThatBecomesRecipeCardsLeavesTheCardsInView() {
        showChat()
        send()
        receive(longText)

        finish(
            ChatMessage(id = "a", participant = Participant.MODEL, recipes = listOf(Recipe(id = "r", title = "Stew")))
        )

        assertAtBottom()
        composeTestRule.onNodeWithText("Stew").assertIsDisplayed()
    }

    @Test
    fun aReplyDoesNotMoveAUserWhoHasScrolledUp() {
        showChat()
        send()
        composeTestRule.runOnIdle { listState.requestScrollToItem(6) }
        settle()
        val before = composeTestRule.onNodeWithText("Older message 6").getUnclippedBoundsInRoot()

        receive(longText)
        finish(ChatMessage(id = "a", text = longText, participant = Participant.MODEL))

        assertEquals(before, composeTestRule.onNodeWithText("Older message 6").getUnclippedBoundsInRoot())
    }

    @Test
    fun openingAChatWithHistoryShowsItsEnd() {
        messages = history + ChatMessage(id = "a", text = longText, participant = Participant.MODEL)

        showChat()

        assertAtBottom()
    }
}

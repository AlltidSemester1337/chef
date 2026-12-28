package com.formulae.chef.feature.chat

import com.formulae.chef.feature.chat.ui.ChatMessage
import com.formulae.chef.feature.chat.ui.Participant
import com.formulae.chef.feature.chat.ui.ReplyPhase
import com.formulae.chef.feature.model.Recipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatUiStateTest {

    @Test
    fun `initial state has no messages`() {
        val state = ChatUiState()

        assertTrue(state.messages.isEmpty())
    }

    @Test
    fun `addMessage appends message to list`() {
        val state = ChatUiState()

        state.addMessage(ChatMessage(text = "Hello"))

        assertEquals(1, state.messages.size)
        assertEquals("Hello", state.messages[0].text)
    }

    @Test
    fun `addMessage appends multiple messages in order`() {
        val state = ChatUiState()

        state.addMessage(ChatMessage(text = "First"))
        state.addMessage(ChatMessage(text = "Second"))

        assertEquals(2, state.messages.size)
        assertEquals("First", state.messages[0].text)
        assertEquals("Second", state.messages[1].text)
    }

    @Test
    fun `sending makes Chef think until there is a reply`() {
        val state = ChatUiState()
        assertNull(state.workingPhase)

        state.startReply()

        assertEquals(ReplyPhase.THINKING, state.workingPhase)
    }

    @Test
    fun `first reply is shown as pending text while Chef keeps working`() {
        val state = ChatUiState()
        val id = state.startReply()

        state.showInterimReply(textReply(id, "Use a sharp knife."))

        assertEquals("Use a sharp knife.", state.messages.single().text)
        assertTrue(state.messages.single().isPending)
        assertEquals(ReplyPhase.THINKING, state.workingPhase)
    }

    @Test
    fun `recipe shaped text changes the status to preparing`() {
        val state = ChatUiState()
        val id = state.startReply()

        state.showInterimReply(textReply(id, RECIPE_TEXT))

        assertEquals(ReplyPhase.PREPARING_RECIPE, state.workingPhase)
    }

    @Test
    fun `recipe replaces the interim text in place`() {
        val state = ChatUiState(listOf(ChatMessage(text = "A stew, please")))
        val id = state.startReply()
        state.showInterimReply(textReply(id, RECIPE_TEXT))

        state.finishReply(ChatMessage(id = id, participant = Participant.MODEL, recipes = listOf(Recipe(id = "r1"))))

        assertEquals(2, state.messages.size)
        assertEquals(id, state.messages[1].id)
        assertEquals("r1", state.messages[1].recipes.single().id)
        assertFalse(state.messages[1].isPending)
        assertNull(state.workingPhase)
    }

    @Test
    fun `reply without recipe keeps its text and AI marking`() {
        val state = ChatUiState()
        val id = state.startReply()
        val reply = textReply(id, "Use a sharp knife.")
        state.showInterimReply(reply)

        state.finishReply(reply)

        assertEquals(listOf(reply), state.messages)
        assertNull(state.workingPhase)
    }

    @Test
    fun `failure before a reply ends the waiting`() {
        val state = ChatUiState(listOf(ChatMessage(text = "Hi")))
        val id = state.startReply()

        state.endReply(id)

        assertNull(state.workingPhase)
        assertEquals(1, state.messages.size)
    }

    @Test
    fun `interim text becomes final when the reply is cancelled`() {
        val state = ChatUiState()
        val id = state.startReply()
        state.showInterimReply(textReply(id, "Use a sharp knife."))

        state.endReply(id)

        assertFalse(state.messages.single().isPending)
        assertNull(state.workingPhase)
    }

    @Test
    fun `two overlapping messages keep Chef working until both are done`() {
        val state = ChatUiState()
        val first = state.startReply()
        state.showInterimReply(textReply(first, RECIPE_TEXT))
        val second = state.startReply()
        assertEquals(ReplyPhase.THINKING, state.workingPhase)

        state.endReply(second)
        assertEquals(ReplyPhase.PREPARING_RECIPE, state.workingPhase)

        state.endReply(first)
        assertNull(state.workingPhase)
    }

    @Test
    fun `first of two overlapping replies keeps its place`() {
        val state = ChatUiState()
        val first = state.startReply()
        state.showInterimReply(textReply(first, "First"))
        state.addMessage(ChatMessage(text = "Another question"))
        val second = state.startReply()

        state.finishReply(textReply(first, "First"))

        assertEquals(listOf("First", "Another question"), state.messages.map { it.text })
        assertEquals(listOf(second), state.pendingReplies.map { it.id })
    }

    @Test
    fun `replaceLastPendingMessage sets isPending false on last message`() {
        val state = ChatUiState()
        state.addMessage(ChatMessage(text = "Done", isPending = false))
        state.addMessage(ChatMessage(text = "Pending", isPending = true))

        state.replaceLastPendingMessage()

        assertFalse(state.messages.last().isPending)
        assertEquals(2, state.messages.size)
    }

    @Test
    fun `replaceLastPendingMessage on empty state does not crash`() {
        val state = ChatUiState()

        state.replaceLastPendingMessage()

        assertTrue(state.messages.isEmpty())
    }

    @Test
    fun `updateStarredMessage marks matching message as starred`() {
        val msg = ChatMessage(text = "Here is a recipe", participant = Participant.MODEL, isStarred = false)
        val state = ChatUiState(listOf(msg))

        state.updateStarredMessage(msg, isStarred = true)

        assertTrue(state.messages[0].isStarred)
    }

    @Test
    fun `updateStarredMessage does not affect other messages`() {
        val msg1 = ChatMessage(id = "m1", text = "First", isStarred = false)
        val msg2 = ChatMessage(id = "m2", text = "Second", isStarred = false)
        val state = ChatUiState(listOf(msg1, msg2))

        state.updateStarredMessage(msg1, isStarred = true)

        assertTrue(state.messages[0].isStarred)
        assertFalse(state.messages[1].isStarred)
    }

    @Test
    fun `updateMessageRecipes replaces recipe list on matching message`() {
        val messageId = "msg-1"
        val initial = ChatMessage(id = messageId, participant = Participant.MODEL, recipes = emptyList())
        val state = ChatUiState(listOf(initial))
        val updatedRecipes = listOf(
            Recipe(id = "r1", title = "Pasta", imageUrl = "https://example.com/pasta.jpg")
        )

        state.updateMessageRecipes(messageId, updatedRecipes)

        assertEquals(1, state.messages[0].recipes.size)
        assertEquals("Pasta", state.messages[0].recipes[0].title)
        assertEquals("https://example.com/pasta.jpg", state.messages[0].recipes[0].imageUrl)
    }

    @Test
    fun `updateMessageRecipes preserves other message fields`() {
        val messageId = "msg-1"
        val initial = ChatMessage(
            id = messageId,
            participant = Participant.MODEL,
            starredRecipeIds = setOf("r1"),
            recipes = emptyList()
        )
        val state = ChatUiState(listOf(initial))

        state.updateMessageRecipes(messageId, listOf(Recipe(id = "r1", title = "Pasta")))

        assertEquals(setOf("r1"), state.messages[0].starredRecipeIds)
    }

    @Test
    fun `updateMessageRecipes does nothing for unknown message id`() {
        val state = ChatUiState(listOf(ChatMessage(id = "msg-1", participant = Participant.MODEL)))

        state.updateMessageRecipes("nonexistent", listOf(Recipe(title = "Pasta")))

        assertTrue(state.messages[0].recipes.isEmpty())
    }

    @Test
    fun `updateRecipeImage sets imageUrl on matching recipe`() {
        val messageId = "msg-1"
        val recipe = Recipe(id = "r1", title = "Pasta")
        val state =
            ChatUiState(listOf(ChatMessage(id = messageId, participant = Participant.MODEL, recipes = listOf(recipe))))

        state.updateRecipeImage(messageId, "r1", "https://example.com/pasta.jpg")

        assertEquals("https://example.com/pasta.jpg", state.messages[0].recipes[0].imageUrl)
    }

    @Test
    fun `updateRecipeImage does not affect other recipes`() {
        val messageId = "msg-1"
        val recipes = listOf(Recipe(id = "r1", title = "Pasta"), Recipe(id = "r2", title = "Pizza"))
        val state = ChatUiState(listOf(ChatMessage(id = messageId, participant = Participant.MODEL, recipes = recipes)))

        state.updateRecipeImage(messageId, "r1", "https://example.com/pasta.jpg")

        assertNull(state.messages[0].recipes[1].imageUrl)
    }

    @Test
    fun `updateRecipeImage does nothing for unknown message id`() {
        val messageId = "msg-1"
        val recipe = Recipe(id = "r1", title = "Pasta")
        val state =
            ChatUiState(listOf(ChatMessage(id = messageId, participant = Participant.MODEL, recipes = listOf(recipe))))

        state.updateRecipeImage("nonexistent", "r1", "https://example.com/pasta.jpg")

        assertNull(state.messages[0].recipes[0].imageUrl)
    }

    @Test
    fun `markRecipeImageFailed adds recipe id to failedImageRecipeIds`() {
        val messageId = "msg-1"
        val state = ChatUiState(listOf(ChatMessage(id = messageId, participant = Participant.MODEL)))

        state.markRecipeImageFailed(messageId, "r1")

        assertTrue(state.messages[0].failedImageRecipeIds.contains("r1"))
    }

    @Test
    fun `markRecipeImageFailed does not affect other messages`() {
        val msg1 = ChatMessage(id = "msg-1", participant = Participant.MODEL)
        val msg2 = ChatMessage(id = "msg-2", participant = Participant.MODEL)
        val state = ChatUiState(listOf(msg1, msg2))

        state.markRecipeImageFailed("msg-1", "r1")

        assertTrue(state.messages[1].failedImageRecipeIds.isEmpty())
    }

    @Test
    fun `markRecipeImageFailed does nothing for unknown message id`() {
        val state = ChatUiState(listOf(ChatMessage(id = "msg-1", participant = Participant.MODEL)))

        state.markRecipeImageFailed("nonexistent", "r1")

        assertTrue(state.messages[0].failedImageRecipeIds.isEmpty())
    }

    @Test
    fun `updateRecipeStarred adds recipe id to starred set`() {
        val messageId = "msg-1"
        val state = ChatUiState(
            listOf(ChatMessage(id = messageId, participant = Participant.MODEL))
        )

        state.updateRecipeStarred(messageId, "r1", isStarred = true)

        assertTrue(state.messages[0].starredRecipeIds.contains("r1"))
    }

    @Test
    fun `updateRecipeStarred can star multiple recipes independently`() {
        val messageId = "msg-1"
        val state = ChatUiState(
            listOf(ChatMessage(id = messageId, participant = Participant.MODEL))
        )

        state.updateRecipeStarred(messageId, "r1", isStarred = true)
        state.updateRecipeStarred(messageId, "r2", isStarred = true)

        assertTrue(state.messages[0].starredRecipeIds.contains("r1"))
        assertTrue(state.messages[0].starredRecipeIds.contains("r2"))
    }

    @Test
    fun `updateRecipeStarred removes recipe id from starred set`() {
        val messageId = "msg-1"
        val state = ChatUiState(
            listOf(ChatMessage(id = messageId, participant = Participant.MODEL, starredRecipeIds = setOf("r1", "r2")))
        )

        state.updateRecipeStarred(messageId, "r1", isStarred = false)

        assertFalse(state.messages[0].starredRecipeIds.contains("r1"))
        assertTrue(state.messages[0].starredRecipeIds.contains("r2"))
    }

    @Test
    fun `updateRecipeStarred does nothing for unknown message id`() {
        val messageId = "msg-1"
        val state = ChatUiState(listOf(ChatMessage(id = messageId, participant = Participant.MODEL)))

        state.updateRecipeStarred("nonexistent", "r1", isStarred = true)

        assertTrue(state.messages[0].starredRecipeIds.isEmpty())
    }

    @Test
    fun `updateMessageLiked marks matching message as liked`() {
        val msg = ChatMessage(id = "m1", participant = Participant.MODEL, isLiked = false)
        val state = ChatUiState(listOf(msg))

        state.updateMessageLiked("m1", isLiked = true)

        assertTrue(state.messages[0].isLiked)
    }

    @Test
    fun `updateMessageLiked does not affect other messages`() {
        val msg1 = ChatMessage(id = "m1", participant = Participant.MODEL, isLiked = false)
        val msg2 = ChatMessage(id = "m2", participant = Participant.MODEL, isLiked = false)
        val state = ChatUiState(listOf(msg1, msg2))

        state.updateMessageLiked("m1", isLiked = true)

        assertTrue(state.messages[0].isLiked)
        assertFalse(state.messages[1].isLiked)
    }

    @Test
    fun `updateMessageLiked does nothing for unknown message id`() {
        val msg = ChatMessage(id = "m1", participant = Participant.MODEL, isLiked = false)
        val state = ChatUiState(listOf(msg))

        state.updateMessageLiked("nonexistent", isLiked = true)

        assertFalse(state.messages[0].isLiked)
    }

    private fun textReply(id: String, text: String) = ChatMessage(
        id = id,
        text = text,
        participant = Participant.MODEL,
        aiGenerated = true,
        aiModel = "test-model"
    )

    private companion object {
        const val RECIPE_TEXT = "## Stew\n\nIngredients:\n- 1 onion\n\nInstructions:\n1. Chop it."
    }
}

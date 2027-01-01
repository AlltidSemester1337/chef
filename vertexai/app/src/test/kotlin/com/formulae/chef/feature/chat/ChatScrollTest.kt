package com.formulae.chef.feature.chat

import com.formulae.chef.feature.chat.ui.ChatMessage
import com.formulae.chef.feature.chat.ui.Participant
import com.formulae.chef.feature.model.Recipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatScrollTest {

    private val question = ChatMessage(id = "q", text = "A question", participant = Participant.USER)
    private val reply = ChatMessage(id = "a", text = "A reply", participant = Participant.MODEL, isPending = true)
    private val position = MessagePosition(overflow = 0, size = 2000)

    private fun decide(
        previous: List<ChatMessage>?,
        current: List<ChatMessage>,
        atBottom: Boolean = true,
        position: MessagePosition? = this.position
    ) = decideChatScroll(previous, current, atBottom) { position }

    @Test
    fun `opening a chat with history shows the bottom`() {
        assertEquals(ChatScroll.Bottom, decide(null, listOf(question, reply), atBottom = false))
        assertEquals(ChatScroll.Bottom, decide(emptyList(), listOf(question, reply)))
    }

    @Test
    fun `an empty chat does not scroll`() {
        assertEquals(ChatScroll.Stay, decide(null, emptyList()))
    }

    @Test
    fun `sending shows the bottom even after scrolling up`() {
        val next = question.copy(id = "q2")

        assertEquals(ChatScroll.Bottom, decide(listOf(question), listOf(question, next), atBottom = false))
    }

    @Test
    fun `a new reply is placed when the user is at the bottom`() {
        assertEquals(
            ChatScroll.Answer("a", before = null, atBottom = true),
            decide(listOf(question), listOf(question, reply))
        )
    }

    @Test
    fun `a new reply does not move a user who has scrolled up`() {
        assertEquals(ChatScroll.Stay, decide(listOf(question), listOf(question, reply), atBottom = false))
    }

    @Test
    fun `an error reply is placed like any reply`() {
        val error = ChatMessage(id = "e", text = "Sorry", participant = Participant.ERROR)

        assertEquals(
            ChatScroll.Answer("e", before = null, atBottom = true),
            decide(listOf(question), listOf(question, error))
        )
    }

    @Test
    fun `text becoming recipe cards places the reply again`() {
        val cards = reply.copy(text = "", isPending = false, recipes = listOf(Recipe(id = "r")))

        assertEquals(
            ChatScroll.Answer("a", position, atBottom = false),
            decide(listOf(question, reply), listOf(question, cards), atBottom = false)
        )
    }

    @Test
    fun `a changed reply that is off screen is left alone`() {
        val done = reply.copy(isPending = false)

        assertEquals(
            ChatScroll.Stay,
            decide(listOf(question, reply), listOf(question, done), position = null)
        )
    }

    @Test
    fun `images, likes and saves do not scroll`() {
        val cards = reply.copy(recipes = listOf(Recipe(id = "r")))
        val updated = cards.copy(
            recipes = listOf(Recipe(id = "r", imageUrl = "https://example.com/image.png")),
            isLiked = true,
            starredRecipeIds = setOf("r")
        )

        assertEquals(ChatScroll.Stay, decide(listOf(question, cards), listOf(question, updated)))
    }

    @Test
    fun `a change to the user's own message does not scroll`() {
        val pending = question.copy(isPending = true)

        assertEquals(ChatScroll.Stay, decide(listOf(pending), listOf(question)))
    }

    @Test
    fun `a new reply is shown from its first line`() {
        assertEquals(0, targetOverflow(ChatScroll.Answer("a", before = null, atBottom = true), newSize = 2000))
    }

    @Test
    fun `a long reply keeps its place when it grows`() {
        val reading = ChatScroll.Answer("a", MessagePosition(overflow = 700, size = 2000), atBottom = false)

        assertEquals(700, targetOverflow(reading, newSize = 2100))
    }

    @Test
    fun `a reply that shrinks under the reader is shown from its first line`() {
        val reading = ChatScroll.Answer("a", MessagePosition(overflow = 700, size = 2000), atBottom = false)

        assertEquals(0, targetOverflow(reading, newSize = 300))
    }

    @Test
    fun `a reply peeking up from below keeps its place when the user reads older messages`() {
        val reading = ChatScroll.Answer("a", MessagePosition(overflow = -900, size = 2000), atBottom = false)

        assertEquals(-900, targetOverflow(reading, newSize = 300))
    }

    @Test
    fun `a user at the end of a long reply stays there`() {
        val atEnd = ChatScroll.Answer("a", MessagePosition(overflow = 700, size = 2000), atBottom = true)

        assertNull(targetOverflow(atEnd, newSize = 2100))
    }

    @Test
    fun `a whole reply at the bottom that grows too tall is shown from its first line`() {
        val whole = ChatScroll.Answer("a", MessagePosition(overflow = -10, size = 900), atBottom = true)

        assertEquals(0, targetOverflow(whole, newSize = 1000))
    }
}

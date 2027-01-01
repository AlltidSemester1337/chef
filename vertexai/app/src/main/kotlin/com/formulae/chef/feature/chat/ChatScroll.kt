package com.formulae.chef.feature.chat

import com.formulae.chef.feature.chat.ui.ChatMessage
import com.formulae.chef.feature.chat.ui.Participant

/**
 * Where a message is in the list: [overflow] is how far its top edge is above the top of the
 * visible area (negative when it is below it), [size] is its height. Both in pixels.
 */
data class MessagePosition(val overflow: Int, val size: Int)

/** How the chat list reacts to a change in its messages. */
sealed interface ChatScroll {
    /** Leave the view alone. */
    data object Stay : ChatScroll

    /** Show the newest end of the conversation. */
    data object Bottom : ChatScroll

    /**
     * Place the reply [id]; [targetOverflow] says where, once its new height is known.
     * [before] is where it was before it changed, or null for a reply that has just arrived.
     */
    data class Answer(val id: String, val before: MessagePosition?, val atBottom: Boolean) : ChatScroll
}

/**
 * Decides how to scroll when the messages go from [previous] to [current] (both oldest first).
 * [atBottom] and [positionOf] describe the list as the user sees it, before the change is laid out.
 *
 * - Opening the chat, or sending a message, shows the bottom.
 * - A new reply is placed only if the user is at the bottom, not reading something older.
 * - A reply that changes its layout (interim text becoming the final message or recipe cards) is
 *   placed again, if it is on screen. Images, likes and saves do not change its height.
 */
fun decideChatScroll(
    previous: List<ChatMessage>?,
    current: List<ChatMessage>,
    atBottom: Boolean,
    positionOf: (String) -> MessagePosition?
): ChatScroll {
    if (previous.isNullOrEmpty()) return if (current.isEmpty()) ChatScroll.Stay else ChatScroll.Bottom

    val previousById = previous.associateBy { it.id }
    val added = current.filterNot { it.id in previousById }
    if (added.any { it.participant == Participant.USER }) return ChatScroll.Bottom
    added.lastOrNull()?.let { reply ->
        return if (atBottom) ChatScroll.Answer(reply.id, before = null, atBottom = true) else ChatScroll.Stay
    }

    val changed = current.lastOrNull { message ->
        message.participant != Participant.USER && previousById.getValue(message.id).hasOtherLayoutThan(message)
    } ?: return ChatScroll.Stay
    val before = positionOf(changed.id) ?: return ChatScroll.Stay
    return ChatScroll.Answer(changed.id, before, atBottom)
}

/**
 * The [MessagePosition.overflow] to give the reply of [scroll], now [newSize] pixels high, or null
 * to show the bottom of the list. The list stops at its ends, so 0 (first line at the top) shows a
 * reply that fits in the view at the bottom, where it has always been.
 */
fun targetOverflow(scroll: ChatScroll.Answer, newSize: Int): Int? {
    val before = scroll.before ?: return 0
    val shrunk = newSize < before.size
    val startWasHidden = before.overflow > 0
    return when {
        // What the user was reading is gone, so start over from the first line.
        shrunk && startWasHidden -> 0
        // Scrolled to the end of a long reply: stay there.
        scroll.atBottom && startWasHidden -> null
        scroll.atBottom -> 0
        // Keep the lines on screen where they are.
        else -> before.overflow
    }
}

private fun ChatMessage.hasOtherLayoutThan(other: ChatMessage): Boolean =
    text != other.text || isPending != other.isPending || recipes.map { it.id } != other.recipes.map { it.id }

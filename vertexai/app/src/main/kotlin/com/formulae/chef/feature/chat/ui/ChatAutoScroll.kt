package com.formulae.chef.feature.chat.ui

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.formulae.chef.feature.chat.ChatScroll
import com.formulae.chef.feature.chat.MessagePosition
import com.formulae.chef.feature.chat.decideChatScroll
import com.formulae.chef.feature.chat.targetOverflow

/** A scroll this small still counts as being at the bottom. */
private val BOTTOM_TOLERANCE = 48.dp

/**
 * Scrolls a chat list (reverseLayout, newest message first, keyed by message id) as [messages]
 * change, following [decideChatScroll]. [leadingItemCount] is the number of items below the newest
 * message. It only scrolls: focus, including accessibility focus, is not moved. Nothing is
 * animated.
 */
@Composable
internal fun ChatAutoScroll(listState: LazyListState, messages: List<ChatMessage>, leadingItemCount: Int = 0) {
    val tolerance = with(LocalDensity.current) { BOTTOM_TOLERANCE.roundToPx() }
    val seen = remember(listState) { SeenMessages() }
    // Decided during composition: the list has not yet been laid out with the new messages.
    val scroll = remember(listState, messages) {
        Snapshot.withoutReadObservation {
            val atBottom = !listState.isScrollInProgress &&
                listState.firstVisibleItemIndex == 0 &&
                listState.firstVisibleItemScrollOffset <= tolerance
            decideChatScroll(seen.messages, messages, atBottom, listState::positionOf)
        }.also { seen.messages = messages }
    }

    LaunchedEffect(listState, messages) {
        when (scroll) {
            ChatScroll.Stay -> Unit
            ChatScroll.Bottom -> listState.scrollToItem(0)
            is ChatScroll.Answer -> {
                val index = messages.asReversed().indexOfFirst { it.id == scroll.id }
                // Puts the reply on screen and lays it out, so that its new height is known.
                listState.scrollToItem(leadingItemCount + index)
                val position = listState.positionOf(scroll.id) ?: return@LaunchedEffect
                val target = targetOverflow(scroll, position.size)
                if (target == null) {
                    listState.scrollToItem(0)
                } else {
                    listState.scrollBy((position.overflow - target).toFloat())
                }
            }
        }
    }
}

private class SeenMessages {
    var messages: List<ChatMessage>? = null
}

// In a reversed list, offsets are counted from the bottom, so an item's top edge is offset + size.
private fun LazyListState.positionOf(messageId: String): MessagePosition? {
    val info = layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.key == messageId } ?: return null
    val visibleTop = info.viewportEndOffset - info.afterContentPadding
    return MessagePosition(overflow = item.offset + item.size - visibleTop, size = item.size)
}

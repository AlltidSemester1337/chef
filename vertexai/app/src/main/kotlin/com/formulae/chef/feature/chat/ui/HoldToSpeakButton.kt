package com.formulae.chef.feature.chat.ui

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

/**
 * 48 dp microphone target: touch users hold it to speak. Screen readers get a button that starts
 * the recording when activated, as a timed hold is hard to perform with them.
 */
@Composable
internal fun HoldToSpeakButton(
    isRecording: Boolean,
    onStartRecording: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .size(48.dp)
            .pointerInput(Unit) {
                detectTapGestures(onLongPress = { onStartRecording() })
            }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = "Voice input"
                stateDescription = if (isRecording) "Recording" else "Not recording"
                onClick(label = "Start recording") {
                    onStartRecording()
                    true
                }
            },
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

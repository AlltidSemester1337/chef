package com.formulae.chef.feature.feedback

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import com.formulae.chef.BuildConfig

/** Opens the user's email app. Returns false when there is none. */
internal fun openFeedbackEmail(context: Context): Boolean = try {
    val mailto = buildFeedbackMailto(BuildConfig.VERSION_NAME, Build.VERSION.RELEASE)
    context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse(mailto)))
    true
} catch (e: ActivityNotFoundException) {
    false
}

@Composable
internal fun NoEmailAppDialog(onDismiss: () -> Unit) {
    val clipboardManager = LocalClipboardManager.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("No email app found") },
        text = { SelectionContainer { Text("Send your feedback to $FEEDBACK_ADDRESS") } },
        confirmButton = {
            TextButton(
                onClick = {
                    clipboardManager.setText(AnnotatedString(FEEDBACK_ADDRESS))
                    onDismiss()
                }
            ) { Text("Copy address") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

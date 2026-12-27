package com.formulae.chef.feature.useraccount.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.formulae.chef.R
import com.formulae.chef.feature.useraccount.AccountDeletionUiState
import com.formulae.chef.feature.useraccount.ui.components.InputField
import com.formulae.chef.ui.theme.AppTypography

/** Says what deleting the account does and asks for the password. Stays open while deleting. */
@Composable
internal fun DeleteAccountDialog(
    state: AccountDeletionUiState,
    onPasswordChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.delete_account_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(stringResource(R.string.delete_account_explanation))
                InputField(
                    label = stringResource(R.string.password),
                    placeholder = stringResource(R.string.password_placeholder),
                    value = state.password,
                    onValueChange = onPasswordChange,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false
                    )
                )
                state.error?.let {
                    Text(
                        text = stringResource(it),
                        style = AppTypography.bodyMedium.copy(color = MaterialTheme.colorScheme.error)
                    )
                }
            }
        },
        confirmButton = {
            if (state.inProgress) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp))
            } else {
                TextButton(onClick = onConfirm) {
                    Text(stringResource(R.string.delete_account_confirm), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !state.inProgress) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

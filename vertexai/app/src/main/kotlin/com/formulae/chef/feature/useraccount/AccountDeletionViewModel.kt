package com.formulae.chef.feature.useraccount

import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.formulae.chef.R
import com.formulae.chef.services.authentication.UserSessionService
import com.formulae.chef.services.backend.AccountDeletionService
import com.formulae.chef.services.backend.BackendException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "AccountDeletionViewModel"
private const val USER_NOT_FOUND = "ERROR_USER_NOT_FOUND"

data class AccountDeletionUiState(
    val password: String = "",
    val inProgress: Boolean = false,
    @StringRes val error: Int? = null,
    /** The account is gone and the user is signed out; the screen should leave. */
    val deleted: Boolean = false
)

class AccountDeletionViewModel(
    private val userSessionService: UserSessionService,
    private val deletionService: AccountDeletionService,
    private val localAccountData: LocalAccountData
) : ViewModel() {

    private val _uiState = MutableStateFlow(AccountDeletionUiState())
    val uiState: StateFlow<AccountDeletionUiState> = _uiState.asStateFlow()

    // A deletion request got no answer, so the account may be gone. Kept when the dialog closes.
    private var unconfirmed = false

    fun onPasswordChange(password: String) {
        _uiState.update { it.copy(password = password) }
    }

    fun onDismiss() {
        if (!_uiState.value.inProgress) _uiState.value = AccountDeletionUiState()
    }

    /**
     * @param stopScreens ends the work of screens that save user data. Called only once the
     *   password has been accepted.
     */
    fun submit(stopScreens: () -> Unit) {
        val state = _uiState.value
        if (state.inProgress || state.deleted) return
        if (state.password.isBlank()) {
            _uiState.value = state.copy(error = R.string.delete_account_missing_password)
            return
        }
        _uiState.value = state.copy(inProgress = true, error = null)
        viewModelScope.launch {
            if (reauthenticate(state.password)) delete(stopScreens)
        }
    }

    private suspend fun reauthenticate(password: String): Boolean =
        try {
            userSessionService.reauthenticate(password)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Type only: Firebase messages can contain the email address.
            Log.e(TAG, "Re-authentication failed: ${e.javaClass.simpleName}")
            // An earlier attempt deleted the account, but its answer never arrived.
            if (e is FirebaseAuthInvalidUserException && e.errorCode == USER_NOT_FOUND) {
                finish()
            } else {
                fail(
                    when (e) {
                        // Firebase may answer like this for an account that no longer exists.
                        is FirebaseAuthInvalidCredentialsException ->
                            if (unconfirmed) {
                                R.string.delete_account_wrong_password_unconfirmed
                            } else {
                                R.string.delete_account_wrong_password
                            }
                        is FirebaseNetworkException -> offlineMessage()
                        is FirebaseTooManyRequestsException -> R.string.too_many_attempts_error
                        else -> R.string.delete_account_failed
                    }
                )
            }
            false
        }

    private suspend fun delete(stopScreens: () -> Unit) {
        try {
            stopScreens()
            localAccountData.finishPendingWrites()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Could not finish pending writes: ${e.javaClass.simpleName}")
            fail(if (e is IOException) offlineMessage() else R.string.delete_account_failed)
            return
        }
        try {
            deletionService.deleteAccount()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Account deletion failed: ${e.javaClass.simpleName}")
            if (e is IOException) unconfirmed = true
            fail(
                when (e) {
                    is BackendException.RecentSignInRequired -> R.string.delete_account_password_again
                    is BackendException.DeletionIncomplete -> R.string.delete_account_incomplete
                    // The request may have reached the server, so do not promise anything.
                    is IOException -> R.string.delete_account_unconfirmed
                    else -> R.string.delete_account_failed
                }
            )
            return
        }
        finish()
    }

    private fun offlineMessage() =
        if (unconfirmed) R.string.delete_account_unconfirmed else R.string.delete_account_offline

    private fun fail(@StringRes error: Int) {
        _uiState.update { it.copy(password = "", inProgress = false, error = error) }
    }

    private fun finish() {
        localAccountData.scheduleCacheClear()
        userSessionService.signOut()
        _uiState.value = AccountDeletionUiState(deleted = true)
    }
}

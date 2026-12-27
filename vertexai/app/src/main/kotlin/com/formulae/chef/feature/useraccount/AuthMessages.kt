package com.formulae.chef.feature.useraccount

import androidx.annotation.StringRes
import com.formulae.chef.R
import com.formulae.chef.services.authentication.UserSessionService
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import kotlinx.coroutines.CancellationException

/** What to tell the user about a failed sign-in. Never the text of the exception. */
@StringRes
internal fun signInErrorMessage(error: Exception): Int = when (error) {
    // Same as for a wrong password, so that it does not reveal which accounts exist.
    is FirebaseAuthInvalidUserException -> R.string.invalid_credentials_error
    // Firebase rejects empty fields with this.
    is IllegalArgumentException -> R.string.missing_credentials_error
    is FirebaseNetworkException -> R.string.network_error
    is FirebaseTooManyRequestsException -> R.string.too_many_attempts_error
    else -> R.string.sign_in_generic_error
}

/**
 * Asks for a password reset email and returns the reply to show. The reply must be the same
 * whether or not the account exists. [onError] gets the failures, for logging.
 */
@StringRes
internal suspend fun requestPasswordReset(
    userSessionService: UserSessionService,
    email: String,
    onError: (Exception) -> Unit
): Int {
    val address = email.trim()
    if (address.isEmpty()) return R.string.reset_password_missing_email
    return try {
        userSessionService.sendPasswordResetEmail(address)
        R.string.reset_password_sent
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        onError(e)
        when (e) {
            is FirebaseAuthInvalidUserException -> R.string.reset_password_sent
            is FirebaseAuthInvalidCredentialsException -> R.string.reset_password_invalid_email
            is FirebaseNetworkException -> R.string.network_error
            else -> R.string.reset_password_generic_error
        }
    }
}

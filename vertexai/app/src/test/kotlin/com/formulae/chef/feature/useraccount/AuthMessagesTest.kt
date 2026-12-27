package com.formulae.chef.feature.useraccount

import com.formulae.chef.R
import com.formulae.chef.services.authentication.UserSessionService
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class AuthMessagesTest {

    private val unknownUser = FirebaseAuthInvalidUserException("ERROR_USER_NOT_FOUND", "no such user")
    private val network = FirebaseNetworkException("offline")

    @Test
    fun `sign-in errors are explained without revealing whether the account exists`() {
        assertEquals(R.string.invalid_credentials_error, signInErrorMessage(unknownUser))
        assertEquals(R.string.network_error, signInErrorMessage(network))
        assertEquals(
            R.string.too_many_attempts_error,
            signInErrorMessage(FirebaseTooManyRequestsException("slow down"))
        )
        assertEquals(R.string.missing_credentials_error, signInErrorMessage(IllegalArgumentException("empty")))
        assertEquals(R.string.sign_in_generic_error, signInErrorMessage(RuntimeException("boom")))
    }

    @Test
    fun `reset is requested for the trimmed address`() = runTest {
        val session = FakeSession()

        val message = requestPasswordReset(session, "  name@email.com ") {}

        assertEquals(listOf("name@email.com"), session.resetRequests)
        assertEquals(R.string.reset_password_sent, message)
    }

    @Test
    fun `reset gives the same reply when there is no such account`() = runTest {
        val message = requestPasswordReset(FakeSession(unknownUser), "name@email.com") {}

        assertEquals(R.string.reset_password_sent, message)
    }

    @Test
    fun `reset without an address asks for one and sends nothing`() = runTest {
        val session = FakeSession()

        val message = requestPasswordReset(session, "   ") {}

        assertEquals(R.string.reset_password_missing_email, message)
        assertEquals(emptyList<String>(), session.resetRequests)
    }

    @Test
    fun `reset failures are explained and reported for logging`() = runTest {
        val malformed = FirebaseAuthInvalidCredentialsException("ERROR_INVALID_EMAIL", "bad address")
        val expected = mapOf(
            malformed to R.string.reset_password_invalid_email,
            network to R.string.network_error,
            RuntimeException("boom") to R.string.reset_password_generic_error
        )
        expected.forEach { (error, message) ->
            val logged = mutableListOf<Exception>()

            assertEquals(message, requestPasswordReset(FakeSession(error), "name@email.com") { logged.add(it) })
            assertEquals(listOf<Exception>(error), logged)
        }
    }
}

private class FakeSession(private val resetError: Exception? = null) : UserSessionService {
    val resetRequests = mutableListOf<String>()

    override val currentUser: Flow<FirebaseUser?> = flowOf(null)
    override var anonymousSession: Boolean = false
    override suspend fun sendPasswordResetEmail(email: String) {
        resetRequests.add(email)
        resetError?.let { throw it }
    }

    override suspend fun signInEmailPassword(email: String, password: String): FirebaseUser? = null
    override suspend fun signInUid(uid: String): FirebaseUser? = null
    override suspend fun createUser(email: String, password: String): FirebaseUser = error("Not used")
    override fun signOut() = Unit
    override suspend fun reauthenticate(password: String) = Unit
}

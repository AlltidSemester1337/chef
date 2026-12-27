package com.formulae.chef.feature.useraccount

import com.formulae.chef.R
import com.formulae.chef.services.authentication.UserSessionService
import com.formulae.chef.services.backend.AccountDeletionService
import com.formulae.chef.services.backend.BackendException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseUser
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AccountDeletionViewModelTest {

    private val calls = mutableListOf<String>()
    private var reauthError: Exception? = null
    private var pendingWritesError: Exception? = null
    private var deletionError: Exception? = null
    private var deletionGate: CompletableDeferred<Unit>? = null

    private val session = object : UserSessionService {
        override val currentUser: Flow<FirebaseUser?> = flowOf(null)
        override var anonymousSession = false
        override suspend fun reauthenticate(password: String) {
            calls += "reauthenticate $password"
            reauthError?.let { throw it }
        }
        override fun signOut() {
            calls += "signOut"
        }
        override suspend fun signInEmailPassword(email: String, password: String): FirebaseUser? = null
        override suspend fun sendPasswordResetEmail(email: String) = Unit
        override suspend fun signInUid(uid: String): FirebaseUser? = null
        override suspend fun createUser(email: String, password: String): FirebaseUser = error("Not used")
    }

    private val deletionService = AccountDeletionService {
        calls += "delete"
        deletionGate?.await()
        deletionError?.let { throw it }
    }

    private val localData = object : LocalAccountData {
        override suspend fun finishPendingWrites() {
            calls += "finishPendingWrites"
            pendingWritesError?.let { throw it }
        }
        override fun scheduleCacheClear() {
            calls += "scheduleCacheClear"
        }
    }

    @Before
    fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun submit(password: String = "secret-password"): AccountDeletionViewModel {
        val viewModel = AccountDeletionViewModel(session, deletionService, localData)
        viewModel.onPasswordChange(password)
        viewModel.submit { calls += "stopScreens" }
        return viewModel
    }

    private fun assertStillSignedIn(viewModel: AccountDeletionViewModel, error: Int) {
        val state = viewModel.uiState.value
        assertEquals(error, state.error)
        assertFalse(state.inProgress)
        assertFalse(state.deleted)
        assertEquals("", state.password)
        assertFalse("signOut" in calls)
        assertFalse("scheduleCacheClear" in calls)
    }

    @Test
    fun `success re-authenticates, stops writers, deletes and signs out in that order`() {
        val viewModel = submit()

        assertEquals(
            listOf(
                "reauthenticate secret-password",
                "stopScreens",
                "finishPendingWrites",
                "delete",
                "scheduleCacheClear",
                "signOut"
            ),
            calls
        )
        assertTrue(viewModel.uiState.value.deleted)
    }

    @Test
    fun `empty password calls nothing`() {
        val viewModel = submit(password = "  ")

        assertTrue(calls.isEmpty())
        assertEquals(R.string.delete_account_missing_password, viewModel.uiState.value.error)
    }

    @Test
    fun `wrong password deletes and stops nothing`() {
        reauthError = FirebaseAuthInvalidCredentialsException("ERROR_WRONG_PASSWORD", "wrong")

        val viewModel = submit()

        assertStillSignedIn(viewModel, R.string.delete_account_wrong_password)
        assertEquals(listOf("reauthenticate secret-password"), calls)
    }

    @Test
    fun `no network at re-authentication deletes nothing`() {
        reauthError = FirebaseNetworkException("offline")

        val viewModel = submit()

        assertStillSignedIn(viewModel, R.string.delete_account_offline)
        assertFalse("delete" in calls)
    }

    @Test
    fun `writes that cannot reach the server stop the deletion`() {
        pendingWritesError = IOException("timeout")

        val viewModel = submit()

        assertStillSignedIn(viewModel, R.string.delete_account_offline)
        assertFalse("delete" in calls)
    }

    @Test
    fun `old sign-in asks for the password again`() {
        deletionError = BackendException.RecentSignInRequired()

        assertStillSignedIn(submit(), R.string.delete_account_password_again)
    }

    @Test
    fun `incomplete deletion can be retried`() {
        deletionError = BackendException.DeletionIncomplete()
        val viewModel = submit()
        assertStillSignedIn(viewModel, R.string.delete_account_incomplete)

        deletionError = null
        viewModel.onPasswordChange("secret-password")
        viewModel.submit {}

        assertTrue(viewModel.uiState.value.deleted)
    }

    @Test
    fun `network failure during deletion does not claim that nothing happened`() {
        deletionError = IOException("reset")

        assertStillSignedIn(submit(), R.string.delete_account_unconfirmed)
    }

    @Test
    fun `after an unanswered request no message claims that nothing was deleted`() {
        deletionError = IOException("reset")
        val viewModel = submit()
        viewModel.onDismiss()

        fun retry() {
            viewModel.onPasswordChange("secret-password")
            viewModel.submit {}
        }
        reauthError = FirebaseAuthInvalidCredentialsException("ERROR_INVALID_CREDENTIAL", "invalid")
        retry()
        assertStillSignedIn(viewModel, R.string.delete_account_wrong_password_unconfirmed)

        reauthError = FirebaseNetworkException("offline")
        retry()
        assertStillSignedIn(viewModel, R.string.delete_account_unconfirmed)
    }

    @Test
    fun `an account already deleted is signed out`() {
        reauthError = FirebaseAuthInvalidUserException("ERROR_USER_NOT_FOUND", "gone")

        val viewModel = submit()

        assertTrue(viewModel.uiState.value.deleted)
        assertTrue("signOut" in calls)
        assertFalse("delete" in calls)
    }

    @Test
    fun `a second submit or dismiss while deleting does nothing`() {
        deletionGate = CompletableDeferred()
        val viewModel = submit()

        viewModel.submit { calls += "stopScreens" }
        viewModel.onDismiss()

        assertTrue(viewModel.uiState.value.inProgress)
        assertEquals(1, calls.count { it == "delete" })
        assertEquals(1, calls.count { it.startsWith("reauthenticate") })
        deletionGate?.complete(Unit)
        assertTrue(viewModel.uiState.value.deleted)
    }
}

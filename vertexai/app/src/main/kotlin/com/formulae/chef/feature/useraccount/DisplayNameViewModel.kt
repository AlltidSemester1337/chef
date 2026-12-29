package com.formulae.chef.feature.useraccount

import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.formulae.chef.R
import com.formulae.chef.feature.model.DisplayName
import com.formulae.chef.services.persistence.ProfileRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "DisplayNameViewModel"
internal const val DISPLAY_NAME_WRITE_TIMEOUT_MS = 10_000L

data class DisplayNameUiState(
    val visible: Boolean = false,
    /** What is in the text field. */
    val input: String = "",
    /** The name others see now; null when there is none or it could not be read. */
    val currentName: String? = null,
    /** Loading or saving. */
    val busy: Boolean = false,
    @StringRes val error: Int? = null,
    /** To show once, after the dialog has closed. */
    @StringRes val message: Int? = null
)

/** The dialog where the user sets, changes or removes their public name. */
class DisplayNameViewModel(private val repository: ProfileRepository) : ViewModel() {

    private val _uiState = MutableStateFlow(DisplayNameUiState())
    val uiState: StateFlow<DisplayNameUiState> = _uiState.asStateFlow()

    private var uid: String? = null
    private var job: Job? = null

    fun open(uid: String) {
        job?.cancel()
        this.uid = uid
        _uiState.value = DisplayNameUiState(visible = true, busy = true)
        job = viewModelScope.launch {
            _uiState.value = try {
                val name = repository.loadDisplayName(uid)
                DisplayNameUiState(visible = true, input = name.orEmpty(), currentName = name)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Could not read the display name", e)
                DisplayNameUiState(visible = true, error = R.string.display_name_load_failed)
            }
        }
    }

    fun onInputChange(input: String) {
        _uiState.update { it.copy(input = input, error = null) }
    }

    /** Also stops waiting for the server; a write already made is still sent. */
    fun dismiss() {
        job?.cancel()
        _uiState.value = DisplayNameUiState()
    }

    fun onMessageShown() {
        _uiState.update { it.copy(message = null) }
    }

    fun save() {
        if (_uiState.value.busy) return
        val name = DisplayName.normalize(_uiState.value.input)
        val problem = DisplayName.problem(name)
        if (problem != null) {
            _uiState.update { it.copy(error = problem.message()) }
            return
        }
        write(R.string.display_name_saved, R.string.display_name_save_failed) { uid ->
            repository.saveDisplayName(uid, name)
        }
    }

    fun remove() {
        if (_uiState.value.busy) return
        write(R.string.display_name_removed, R.string.display_name_remove_failed) { uid ->
            repository.removeDisplayName(uid)
        }
    }

    private fun write(@StringRes done: Int, @StringRes failed: Int, change: suspend (uid: String) -> Unit) {
        val uid = uid ?: return
        _uiState.update { it.copy(busy = true, error = null) }
        job = viewModelScope.launch {
            try {
                // Firestore keeps an unsent write and sends it later, so a timeout is not a failure.
                val confirmed = withTimeoutOrNull(DISPLAY_NAME_WRITE_TIMEOUT_MS) {
                    change(uid)
                    true
                } ?: false
                _uiState.value = DisplayNameUiState(
                    message = if (confirmed) done else R.string.display_name_pending
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Could not change the display name", e)
                _uiState.update { it.copy(busy = false, error = failed) }
            }
        }
    }

    private fun DisplayName.Problem.message() = when (this) {
        DisplayName.Problem.TOO_SHORT -> R.string.display_name_too_short
        DisplayName.Problem.TOO_LONG -> R.string.display_name_too_long
        DisplayName.Problem.INVALID_CHARACTERS -> R.string.display_name_invalid
        DisplayName.Problem.CONTAINS_AT_SIGN -> R.string.display_name_at_sign
    }
}

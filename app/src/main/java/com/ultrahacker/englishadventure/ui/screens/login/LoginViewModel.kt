package com.ultrahacker.englishadventure.ui.screens.login

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultrahacker.englishadventure.data.repo.RepoResult
import com.ultrahacker.englishadventure.di.AppContainer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

sealed interface LoginUiState {
    data object Idle : LoginUiState
    data object Loading : LoginUiState
    data class Error(val cause: String) : LoginUiState

    /** Credential Manager failed; UI should launch the legacy picker. */
    data object LegacyFallback : LoginUiState

    /** Auth done; [isNewUser] routes to PROFILE_SETUP or HOME. */
    data class Done(val isNewUser: Boolean) : LoginUiState
}

/**
 * Google sign-in orchestrator. After a successful auth it checks whether a
 * profile doc already exists (observeProfile first emission) to decide the
 * next destination. No RECORD_AUDIO or other runtime permissions here.
 */
class LoginViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow<LoginUiState>(LoginUiState.Idle)
    val state: StateFlow<LoginUiState> = _state.asStateFlow()

    fun signIn(activityContext: Context) {
        if (_state.value is LoginUiState.Loading) return
        _state.value = LoginUiState.Loading
        viewModelScope.launch {
            when (val result = container.authRepository.signInWithGoogle(activityContext)) {
                is RepoResult.Success -> routeAfterAuth(result.data.uid)
                is RepoResult.Error -> when {
                    // User dismissed the account sheet: return quietly to idle.
                    result.cause == "cancelled" -> _state.value = LoginUiState.Idle
                    // Device broker broken -> retry with legacy GoogleSignIn.
                    result.cause == "sign_in_failed" -> _state.value = LoginUiState.LegacyFallback
                    else -> _state.value = LoginUiState.Error(result.cause)
                }
            }
        }
    }

    /** Completes the legacy GoogleSignIn flow started from the UI launcher. */
    fun onLegacyResult(data: android.content.Intent?) {
        if (_state.value !is LoginUiState.LegacyFallback) return
        _state.value = LoginUiState.Loading
        viewModelScope.launch {
            when (val result = container.authRepository.completeLegacySignIn(data)) {
                is RepoResult.Success -> routeAfterAuth(result.data.uid)
                is RepoResult.Error -> _state.value =
                    if (result.cause == "cancelled") LoginUiState.Idle
                    else LoginUiState.Error(result.cause)
            }
        }
    }

    fun retry(activityContext: Context) = signIn(activityContext)

    fun reset() {
        _state.value = LoginUiState.Idle
    }

    private suspend fun routeAfterAuth(uid: String) {
        val existingProfile = try {
            container.profileRepository.observeProfile(uid).first() != null
        } catch (_: Throwable) {
            null // listener error: unknown, treat as new user (ensureProfile is transactional + idempotent)
        }
        _state.value = LoginUiState.Done(isNewUser = existingProfile != true)
    }
}

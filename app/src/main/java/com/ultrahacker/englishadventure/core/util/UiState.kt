package com.ultrahacker.englishadventure.core.util

/**
 * Generic one-shot screen state for foundation screens.
 *
 * [UiState.Error.message] is always user-facing and must never contain internal
 * exception details.
 */
sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

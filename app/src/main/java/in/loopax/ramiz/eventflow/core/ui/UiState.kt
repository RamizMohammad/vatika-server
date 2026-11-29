package `in`.loopax.ramiz.eventflow.core.ui

import `in`.loopax.ramiz.eventflow.core.net.ApiError

/** What a screen is showing. StateView knows how to draw each of these. */
sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Content<T>(val data: T) : UiState<T>
    data object Empty : UiState<Nothing>
    data class Error(val error: ApiError) : UiState<Nothing>
}

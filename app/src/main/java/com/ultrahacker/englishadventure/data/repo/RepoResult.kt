package com.ultrahacker.englishadventure.data.repo

/**
 * Repository-level result wrapper. [Error.cause] is a coarse machine-readable
 * category (e.g. "not_enough_stars"); human copy is chosen by the UI layer.
 */
sealed interface RepoResult<out T> {
    data class Success<T>(val data: T) : RepoResult<T>
    data class Error(val cause: String) : RepoResult<Nothing>

    /** True when this is a [Success]. */
    val isSuccess: Boolean
        get() = this is Success

    companion object {
        fun <T> success(data: T): RepoResult<T> = Success(data)
        fun error(cause: String): RepoResult<Nothing> = Error(cause)
    }
}

/** Maps the success channel; errors pass through untouched. */
inline fun <T, R> RepoResult<T>.map(transform: (T) -> R): RepoResult<R> = when (this) {
    is RepoResult.Success -> RepoResult.Success(transform(data))
    is RepoResult.Error -> this
}

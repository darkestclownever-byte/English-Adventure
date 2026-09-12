package com.ultrahacker.englishadventure.ui.screens.splash

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.firestore.FirebaseFirestore
import com.ultrahacker.englishadventure.di.AppContainer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

/** Where splash should send the player next. */
sealed interface SplashDestination {
    data object Login : SplashDestination
    data object NoInternet : SplashDestination
    data object Home : SplashDestination
    /** Profile document missing — needs onboarding even though already signed in. */
    data object ProfileSetup : SplashDestination
}

/**
 * Decides the post-splash route:
 *  1. offline -> NO_INTERNET;
 *  2. no signed-in user -> LOGIN (guest mode does not exist by design);
 *  3. signed-in user -> probe Firestore reachability with a single fetch of
 *     `users/{uid}` -> HOME. If the probe fails while still online we stay
 *     forgiving and continue to HOME.
 */
class SplashViewModel(private val container: AppContainer) : ViewModel() {

    private val _destination = MutableStateFlow<SplashDestination?>(null)
    val destination: StateFlow<SplashDestination?> = _destination.asStateFlow()

    init {
        decide()
    }

    /** Re-runs the decision (used when returning to splash from retry flows). */
    fun decide() {
        _destination.value = null
        viewModelScope.launch {
            delay(MIN_DISPLAY_MS)
            val online = container.networkMonitor.isOnline.value
            val user = container.authRepository.authState.value

            val decision = when {
                !online -> SplashDestination.NoInternet
                user == null -> SplashDestination.Login
                else -> {
                    val docSnapshot = runCatching {
                        withTimeout(PROBE_TIMEOUT_MS) {
                            FirebaseFirestore.getInstance()
                                .collection(USERS_COLLECTION)
                                .document(user.uid)
                                .get()
                                .await()
                        }
                    }.getOrNull()
                    when {
                        // Document exists → user has completed onboarding
                        docSnapshot?.exists() == true -> SplashDestination.Home
                        // Document missing but online → profile was never created or was deleted
                        // Force onboarding to ensure profile exists before any gameplay
                        container.networkMonitor.isOnline.value -> SplashDestination.ProfileSetup
                        // Offline and no profile → can't proceed (no cached data)
                        else -> SplashDestination.NoInternet
                    }
                }
            }
            _destination.value = decision
        }
    }

    private companion object {
        const val MIN_DISPLAY_MS = 400L
        const val PROBE_TIMEOUT_MS = 6_000L
        const val USERS_COLLECTION = "users"
    }
}

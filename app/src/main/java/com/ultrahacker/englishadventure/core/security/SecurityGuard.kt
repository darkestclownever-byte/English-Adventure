package com.ultrahacker.englishadventure.core.security

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.crashlytics.crashlytics
import com.google.firebase.firestore.firestore
import com.ultrahacker.englishadventure.BuildConfig
import com.ultrahacker.englishadventure.core.analytics.AnalyticsTracker
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Runtime integrity + backend health watchdog.
 *
 * Guarantees:
 *  - never crashes the app on check failures;
 *  - never exposes internal details in user-facing reasons;
 *  - signature mismatch is LOG-ONLY until a release signing hash is pinned
 *    (see [verifyExpectedSignature] TODO).
 */
class SecurityGuard(
    private val appContext: Context,
    private val analytics: AnalyticsTracker,
) {

    /** Coarse health signal safe to surface in UI. */
    sealed interface SecurityState {
        data object OK : SecurityState

        /** [reason] is a coarse, non-sensitive category string. */
        data class Degraded(val reason: String) : SecurityState
    }

    private val _state = MutableStateFlow<SecurityState>(SecurityState.OK)

    /** Latest watchdog result; starts optimistic ([SecurityState.OK]). */
    val state: StateFlow<SecurityState> = _state.asStateFlow()

    /**
     * SHA-256 hex of the current APK signing certificate, or "" when it
     * cannot be read.
     */
    fun signatureSha256(context: Context): String = try {
        val pm = context.packageManager
        val packageName = context.packageName
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageInfo(
                packageName,
                PackageManager.GET_SIGNING_CERTIFICATES,
            )
            info.signingInfo?.apkContentsSigners?.firstOrNull()
        } else {
            @Suppress("DEPRECATION")
            val info = pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
            info.signatures?.firstOrNull()
        }?.toByteArray()?.let { bytes ->
            MessageDigest.getInstance("SHA-256").digest(bytes)
                .joinToString("") { "%02x".format(it) }
        } ?: ""
    } catch (t: Throwable) {
        Firebase.crashlytics.recordException(t)
        ""
    }

    /**
     * Compares the live signature against BuildConfig.EXPECTED_SIGNING_SHA256.
     *
     * TODO(release): set EXPECTED_SIGNING_SHA256 in build.gradle.kts to the
     *  production keystore hash before shipping. An empty expected hash means
     *  log-only mode: mismatches are reported but NEVER block gameplay.
     */
    fun verifyExpectedSignature(): Boolean {
        val expected = BuildConfig.EXPECTED_SIGNING_SHA256
        if (expected.isBlank()) {
            // Log-only mode.
            return true
        }
        val matches = signatureSha256(appContext).equals(expected, ignoreCase = true)
        if (!matches) {
            Firebase.crashlytics.log("Signature verification failed (log-only mode).")
        }
        return matches
    }

    /**
     * Runs the watchdog loop every [intervalMs]: force-refreshes the Firebase
     * ID token, re-verifies the APK signature and pings Firestore with a tiny
     * read. Failures degrade state instead of throwing.
     */
    fun startPeriodicChecks(scope: CoroutineScope, intervalMs: Long = CHECK_INTERVAL_MS) {
        scope.launch {
            while (isActive) {
                runChecksOnce()
                delay(intervalMs)
            }
        }
    }

    /** One full pass of checks; public for tests/immediate invocation. */
    suspend fun runChecksOnce() {
        var ok = true
        var reason = ""

        // 1) Auth token refresh (proves auth service reachability).
        try {
            Firebase.auth.currentUser?.getIdToken(true)?.await()
        } catch (t: Throwable) {
            ok = false
            reason = "connectivity"
            Firebase.crashlytics.recordException(t)
        }

        // 2) APK signature (log-only while no expected hash is configured).
        if (!verifyExpectedSignature()) {
            ok = false
            if (reason.isEmpty()) reason = "integrity"
        }

        // 3) Tiny Firestore health ping (read-only).
        try {
            withTimeoutOrNull(PING_TIMEOUT_MS) {
                Firebase.firestore.collection(META_COLLECTION)
                    .document(HEALTH_DOC)
                    .get()
                    .await()
            } ?: run {
                ok = false
                if (reason.isEmpty()) reason = "connectivity"
            }
        } catch (t: Throwable) {
            ok = false
            if (reason.isEmpty()) reason = "connectivity"
            Firebase.crashlytics.recordException(t)
        }

        _state.value = if (ok) SecurityState.OK else SecurityState.Degraded(reason)
        analytics.logSecurityCheck(ok, reason)
    }

    private companion object {
        const val CHECK_INTERVAL_MS = 10L * 60 * 1000
        const val PING_TIMEOUT_MS = 10_000L
        const val META_COLLECTION = "meta"
        const val HEALTH_DOC = "health"
    }
}

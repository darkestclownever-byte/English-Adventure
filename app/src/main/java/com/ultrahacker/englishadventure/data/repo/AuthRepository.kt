package com.ultrahacker.englishadventure.data.repo

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.ultrahacker.englishadventure.BuildConfig
import com.ultrahacker.englishadventure.core.analytics.AnalyticsTracker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.tasks.await

/**
 * Google Sign-In via Credential Manager + Firebase Auth.
 *
 * Deliberately NO anonymous/guest mode anywhere: kids' progress is always
 * attached to a real account so it can sync across devices.
 */
class AuthRepository(private val analytics: AnalyticsTracker) {

    private companion object {
        const val TAG = "AuthRepository"
    }

    private val auth = FirebaseAuth.getInstance()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _authState: StateFlow<FirebaseUser?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { trySend(it.currentUser) }
        auth.addAuthStateListener(listener)
        send(auth.currentUser)
        awaitClose { auth.removeAuthStateListener(listener) }
    }.stateIn(scope, kotlinx.coroutines.flow.SharingStarted.Eagerly, auth.currentUser)

    /** Hot flow of the signed-in user (null when signed out). */
    val authState: StateFlow<FirebaseUser?> = _authState

    /**
     * Launches the Credential Manager Google sign-in sheet and exchanges the
     * resulting ID token with Firebase.
     *
     * @param activityContext must be an Activity context.
     * @throws GetCredentialCancellationException-shaped errors propagate as
     *  [RepoResult.Error] categories, never raw exceptions.
     */
    suspend fun signInWithGoogle(activityContext: Context): RepoResult<FirebaseUser> = try {
        val credentialManager = CredentialManager.create(activityContext)
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(BuildConfig.SERVER_CLIENT_ID)
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        val response = credentialManager.getCredential(activityContext, request)
        exchangeGoogleIdToken(response.credential)
    } catch (t: androidx.credentials.exceptions.GetCredentialCancellationException) {
        RepoResult.error("cancelled")
    } catch (t: Exception) {
        Log.w(TAG, "Credential Manager sign-in failed, legacy fallback available", t)
        FirebaseCrashlytics.getInstance().recordException(t)
        RepoResult.error("sign_in_failed")
    }

    /**
     * Intent for the legacy GoogleSignIn account-picker flow. Used as an
     * automatic fallback when the device's Credential Manager broker is
     * broken (seen on some heavily-modified GMS devices).
     */
    fun legacySignInIntent(activityContext: Context): Intent {
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(BuildConfig.SERVER_CLIENT_ID)
            .requestEmail()
            .build()
        return GoogleSignIn.getClient(activityContext, gso).signInIntent
    }

    /** Completes the legacy flow: extracts the ID token and signs in to Firebase. */
    suspend fun completeLegacySignIn(data: Intent?): RepoResult<FirebaseUser> = try {
        val account = GoogleSignIn.getSignedInAccountFromIntent(data).await()
        val idToken = requireNotNull(account.idToken) { "legacy sign-in returned null idToken" }
        val firebaseCredential = GoogleAuthProvider.getCredential(idToken, null)
        val result = auth.signInWithCredential(firebaseCredential).await()
        RepoResult.success(result.user!!)
    } catch (t: Exception) {
        Log.w(TAG, "Legacy Google sign-in failed", t)
        FirebaseCrashlytics.getInstance().recordException(t)
        if (t.message?.contains("canceled", ignoreCase = true) == true ||
            t.message?.contains("cancelled", ignoreCase = true) == true
        ) RepoResult.error("cancelled") else RepoResult.error("sign_in_failed")
    }

    private suspend fun exchangeGoogleIdToken(credential: androidx.credentials.Credential): RepoResult<FirebaseUser> {
        return if (credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            val googleCredential = GoogleIdTokenCredential.createFrom(credential.data)
            val firebaseCredential =
                GoogleAuthProvider.getCredential(googleCredential.idToken, null)
            val result = auth.signInWithCredential(firebaseCredential).await()
            RepoResult.success(result.user!!)
        } else {
            RepoResult.error("unsupported_credential")
        }
    }

    /** Signs out of Firebase. Local profile caches are cleared separately. */
    suspend fun signOut(context: Context) {
        runCatching {
            CredentialManager.create(context)
                .clearCredentialState(ClearCredentialStateRequest())
        }
        auth.signOut()
    }

    /**
     * Permanently deletes the signed-in account through the authenticated
     * callable. Server-side cleanup must succeed before local sign-out occurs.
     */
    suspend fun deleteAccount(context: Context): RepoResult<Unit> {
        if (auth.currentUser == null) return RepoResult.error("not_signed_in")
        return try {
            FirebaseFunctions.getInstance("us-central1")
                .getHttpsCallable("deleteUserAccount")
                .call()
                .await()
            signOut(context)
            RepoResult.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Exception) {
            Log.e(TAG, "Account deletion request failed", t)
            FirebaseCrashlytics.getInstance().recordException(t)
            RepoResult.error("account_deletion_failed")
        }
    }
}

package com.example.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val TAG = "Auth"
private const val AUTH_PREFS_NAME = "auth_prefs"
private const val KEY_LAST_EMAIL = "last_email"

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Persists the last signed-in Google email locally so the app can display a one-tap
 * re-sign-in hint if an OS/emulator update clears Firebase Auth state.
 * Blank emails are ignored so transient states never erase the stored address.
 */
fun saveLastSignedInEmail(context: Context, email: String?) {
    val cleanEmail = email?.trim().orEmpty()
    if (cleanEmail.isEmpty()) return
    context.applicationContext
        .getSharedPreferences(AUTH_PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_LAST_EMAIL, cleanEmail)
        .apply()
}

fun getLastSignedInEmail(context: Context): String? {
    return context.applicationContext
        .getSharedPreferences(AUTH_PREFS_NAME, Context.MODE_PRIVATE)
        .getString(KEY_LAST_EMAIL, null)
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
}

/**
 * Clears the persisted last email. Call ONLY on explicit user sign-out.
 */
fun clearLastSignedInEmail(context: Context) {
    context.applicationContext
        .getSharedPreferences(AUTH_PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .remove(KEY_LAST_EMAIL)
        .apply()
}

/**
 * Automatically signs in using a previously authorized Google account if available,
 * and otherwise opens the native Android Credential Manager picker displaying ALL
 * Google accounts saved on the device so the user can choose which email to use.
 *
 * Logs real exception messages with Log.w("Auth", ...) and never forces logout
 * when Firebase.auth.currentUser != null.
 */
fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope,
    showAllDeviceAccountsIfNoneAuthorized: Boolean = true
) {
    val existingUser = Firebase.auth.currentUser
    if (existingUser != null) {
        saveLastSignedInEmail(context, existingUser.email)
        onAuthSuccess()
        return
    }
    val activity = context.findActivity() ?: run {
        Log.w(TAG, "attemptAutoSignIn skipped: no Activity found in context")
        onUnauthenticated()
        return
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (e: Exception) {
        Log.w(TAG, "attemptAutoSignIn failed: missing default_web_client_id (${e.message})", e)
        onUnauthenticated()
        return
    }

    scope.launch {
        val currentAfterLaunch = Firebase.auth.currentUser
        if (currentAfterLaunch != null) {
            saveLastSignedInEmail(context, currentAfterLaunch.email)
            onAuthSuccess()
            return@launch
        }
        try {
            // Step 1: Fast zero-tap sign-in with an already-authorized Google account
            val authorizedOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(true)
                .setServerClientId(clientId)
                .setAutoSelectEnabled(true)
                .build()
            val authorizedRequest = GetCredentialRequest.Builder()
                .addCredentialOption(authorizedOption)
                .build()

            val credential = credentialManager.getCredential(activity, authorizedRequest).credential
            if (signInWithGoogleCredential(context, credential)) {
                onAuthSuccess()
            } else {
                Log.w(TAG, "attemptAutoSignIn: unexpected credential type ${credential.type}")
                if (Firebase.auth.currentUser != null) onAuthSuccess() else onUnauthenticated()
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Auto sign-in dismissed by user: ${e.message}")
            if (Firebase.auth.currentUser != null) onAuthSuccess() else onUnauthenticated()
        } catch (e: NoCredentialException) {
            Log.w(TAG, "No authorized Google credential found: ${e.message}")
            // Never force logout or interrupt an already-restored Firebase session
            if (Firebase.auth.currentUser != null) {
                saveLastSignedInEmail(context, Firebase.auth.currentUser?.email)
                onAuthSuccess()
                return@launch
            }
            if (!showAllDeviceAccountsIfNoneAuthorized) {
                onUnauthenticated()
                return@launch
            }
            // Step 2: No previously authorized account — show ALL Google accounts saved on the device
            try {
                val allAccountsOption = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(clientId)
                    .setAutoSelectEnabled(true)
                    .build()
                val allAccountsRequest = GetCredentialRequest.Builder()
                    .addCredentialOption(allAccountsOption)
                    .build()
                val credential = credentialManager.getCredential(activity, allAccountsRequest).credential
                if (signInWithGoogleCredential(context, credential)) {
                    onAuthSuccess()
                } else {
                    Log.w(TAG, "Saved accounts picker returned unexpected credential type: ${credential.type}")
                    if (Firebase.auth.currentUser != null) onAuthSuccess() else onUnauthenticated()
                }
            } catch (cancel: GetCredentialCancellationException) {
                Log.w(TAG, "Saved accounts picker dismissed by user: ${cancel.message}")
                if (Firebase.auth.currentUser != null) onAuthSuccess() else onUnauthenticated()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (fallbackErr: Exception) {
                Log.w(TAG, "Saved Google accounts picker unavailable: ${fallbackErr.message}", fallbackErr)
                if (Firebase.auth.currentUser != null) onAuthSuccess() else onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Auto sign-in failed: ${e.message}", e)
            if (Firebase.auth.currentUser != null) {
                saveLastSignedInEmail(context, Firebase.auth.currentUser?.email)
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {}
) {
    val activity = context.findActivity() ?: run {
        Log.w(TAG, "onGoogleSignInClicked failed: no Activity found in context")
        onAuthError("تعذر فتح نافذة تسجيل الدخول بدون سياق Activity")
        return
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (e: Exception) {
        Log.w(TAG, "onGoogleSignInClicked failed: missing default_web_client_id (${e.message})", e)
        onAuthError("إعدادات Google Sign-In غير متوفرة: default_web_client_id مفقود")
        return
    }
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()
    scope.launch {
        try {
            val credential = credentialManager.getCredential(activity, request).credential
            if (signInWithGoogleCredential(context, credential)) {
                onAuthSuccess()
            } else {
                Log.w(TAG, "Google Sign-In returned unexpected credential type: ${credential.type}")
                onAuthError("نوع بيانات الاعتماد غير متوقع")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            onAuthCancelled()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Google Sign-In failed: ${e.message}", e)
            onAuthError(e.localizedMessage ?: "فشل تسجيل الدخول باستخدام Google")
        }
    }
}

private suspend fun signInWithGoogleCredential(
    context: Context,
    credential: androidx.credentials.Credential
): Boolean {
    return if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        val googleCredential = GoogleIdTokenCredential.createFrom(credential.data)
        val authResult = Firebase.auth
            .signInWithCredential(GoogleAuthProvider.getCredential(googleCredential.idToken, null))
            .await()
        val email = authResult.user?.email ?: googleCredential.id
        saveLastSignedInEmail(context, email)
        true
    } else {
        false
    }
}

fun signOut(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    context: Context? = null,
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(TAG, "Failed to clear credential state: ${e.message}", e)
            } finally {
                if (context != null) {
                    clearLastSignedInEmail(context)
                }
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}

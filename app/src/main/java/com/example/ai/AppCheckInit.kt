package com.example.ai

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.example.R
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.AppCheckProviderFactory
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val TAG = "AppCheckInit"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val DEBUG_FACTORY_CLASS = "com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory"

@Volatile
private var isAppCheckConfigured = false

/**
 * Configures Firebase App Check off the critical first-frame render path so
 * MainActivity commits its initial SurfaceSyncGroup frame well within 1000ms.
 */
suspend fun configureAppCheckAsync(context: Context, intent: Intent?) {
    if (isAppCheckConfigured) return
    val appContext = context.applicationContext
    val debugToken = if (BuildConfig.DEBUG) intent?.getStringExtra(DEBUG_TOKEN_EXTRA) else null
    withContext(Dispatchers.IO) {
        if (isAppCheckConfigured) return@withContext
        try {
            if (FirebaseApp.getApps(appContext).isEmpty()) {
                FirebaseApp.initializeApp(appContext)
            }
            if (BuildConfig.DEBUG && !debugToken.isNullOrEmpty()) {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = appContext.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                // Synchronous commit() on IO thread guarantees token is persisted before factory install.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                Log.d(TAG, "App Check debug secret configured successfully.")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to prepare Firebase App Check storage", if (BuildConfig.DEBUG) e else null)
            return@withContext
        }
        installAppCheckFactory(appContext)
    }
}

/**
 * Configures Firebase App Check before any Firebase AI Logic calls.
 */
fun configureAppCheck(context: Context, intent: Intent?) {
    if (isAppCheckConfigured) return
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                Log.d(TAG, "App Check debug secret configured successfully.")
            } else {
                Log.w(TAG, "No debug token found in Intent extra.")
            }
        }
        installAppCheckFactory(context)
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", if (BuildConfig.DEBUG) e else null)
    }
}

private fun installAppCheckFactory(context: Context) {
    if (isAppCheckConfigured) return
    try {
        if (BuildConfig.DEBUG) {
            // Loaded reflectively in debug builds only so firebase-appcheck-debug is excluded from Release.
            val factoryClass = Class.forName(DEBUG_FACTORY_CLASS)
            val factory = factoryClass.getMethod("getInstance").invoke(null) as? AppCheckProviderFactory
                ?: throw IllegalStateException("DebugAppCheckProviderFactory returned null")
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(factory)
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
            isAppCheckConfigured = true
        } else {
            val siteKey = context.getString(R.string.recaptcha_site_key)
            if (siteKey.isNotBlank()) {
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                )
                isAppCheckConfigured = true
            } else {
                Log.e(TAG, "App Check site key is blank.")
            }
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to install Firebase App Check provider factory", if (BuildConfig.DEBUG) e else null)
    }
}

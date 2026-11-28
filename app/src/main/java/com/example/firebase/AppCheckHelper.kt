package com.example.firebase

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import java.util.UUID

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"
private const val PLAY_STORE_PACKAGE = "com.android.vending"

fun isInstalledFromPlayStore(context: Context): Boolean {
    return runCatching {
        val installer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getInstallerPackageName(context.packageName)
        }
        installer == PLAY_STORE_PACKAGE
    }.getOrDefault(false)
}

fun isUsingDebugAppCheckProvider(context: Context): Boolean {
    return BuildConfig.DEBUG || !isInstalledFromPlayStore(context)
}

fun getFirebaseProjectId(context: Context): String {
    return runCatching {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        FirebaseApp.getInstance().options.projectId.orEmpty()
    }.getOrDefault("")
}

fun getOrCreateDebugToken(context: Context, intentToken: String? = null): String? {
    return runCatching {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        val prefs = context.getSharedPreferences(
            "$DEBUG_STORE_PREFIX$persistenceKey",
            Context.MODE_PRIVATE
        )
        val cleanIntentToken = intentToken?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanIntentToken != null) {
            prefs.edit()
                .putString(DEBUG_SECRET_KEY, cleanIntentToken)
                .commit()
            return@runCatching cleanIntentToken
        }

        val existing = prefs.getString(DEBUG_SECRET_KEY, null)?.trim()?.takeIf { it.isNotEmpty() }
        if (existing != null) {
            return@runCatching existing
        }

        val generated = UUID.randomUUID().toString()
        prefs.edit()
            .putString(DEBUG_SECRET_KEY, generated)
            .commit()
        generated
    }.onFailure { e ->
        Log.e(TAG, "Failed to read or create App Check debug secret", e)
    }.getOrNull()
}

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        if (isUsingDebugAppCheckProvider(context)) {
            val intentDebugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            val activeToken = getOrCreateDebugToken(context, intentDebugToken)
            if (!intentDebugToken.isNullOrEmpty()) {
                Log.d(TAG, "App Check debug secret configured from Intent extra.")
            } else if (!activeToken.isNullOrEmpty()) {
                Log.d(TAG, "App Check debug secret ready for DebugAppCheckProviderFactory.")
            } else {
                Log.w(TAG, "No debug token configured.")
            }

            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            val resId = context.resources.getIdentifier(
                RECAPTCHA_SITE_KEY_RES,
                "string",
                context.packageName
            )
            if (resId != 0) {
                val siteKey = context.getString(resId)
                if (siteKey.isNotBlank()) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                } else {
                    Log.e(TAG, "recaptcha_site_key resource string is blank.")
                }
            } else {
                Log.e(TAG, "recaptcha_site_key string resource not found in package.")
            }
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

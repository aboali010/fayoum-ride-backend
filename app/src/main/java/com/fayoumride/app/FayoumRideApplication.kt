package com.fayoumride.app

import android.app.Application
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.AppCheckProviderFactory
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.google.firebase.crashlytics.FirebaseCrashlytics

/**
 * Initializes Firebase security/reporting before activities or services use
 * other Firebase SDKs.
 *
 * App Check uses Play Integrity in release builds and the debug provider in
 * debug builds. The debug provider is loaded reflectively because its
 * artifact is deliberately debugImplementation-only and must not ship in a
 * release APK/AAB. Console enforcement must remain off until valid tokens
 * are observed from the intended release signing certificate and debug
 * tokens are allow-listed for development installs.
 *
 * Crashlytics collection is explicitly enabled. Only non-personal build
 * metadata is attached; never add a user ID, email, phone, or location here.
 */
class FayoumRideApplication : Application() {
    override fun onCreate() {
        super.onCreate()

        val firebaseApp = FirebaseApp.initializeApp(this)
        if (firebaseApp == null) {
            Log.w(TAG, "FirebaseApp was not initialized; check google-services.json")
            return
        }

        configureCrashlytics()
        installAppCheck()
    }

    private fun configureCrashlytics() {
        runCatching {
            FirebaseCrashlytics.getInstance().apply {
                setCrashlyticsCollectionEnabled(true)
                setCustomKey("build_type", if (BuildConfig.DEBUG) "debug" else "release")
                setCustomKey("version_name", BuildConfig.VERSION_NAME)
                setCustomKey("version_code", BuildConfig.VERSION_CODE)
                log("Fayoum Ride application initialized")
            }
        }.onFailure { error ->
            Log.w(TAG, "Crashlytics configuration failed", error)
        }
    }

    private fun installAppCheck() {
        runCatching {
            val factory: AppCheckProviderFactory = if (BuildConfig.DEBUG) {
                val debugFactoryClass = Class.forName(
                    "com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory"
                )
                debugFactoryClass.getMethod("getInstance").invoke(null)
                    as AppCheckProviderFactory
            } else {
                PlayIntegrityAppCheckProviderFactory.getInstance()
            }
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(factory)
        }.onFailure { error ->
            // App Check must not make the app unusable before console
            // enforcement is deliberately enabled. Record a non-fatal so
            // token/provider problems are visible during rollout.
            Log.w(TAG, "App Check provider installation failed", error)
            runCatching {
                FirebaseCrashlytics.getInstance().recordException(error)
            }
        }
    }

    private companion object {
        const val TAG = "FayoumRideApp"
    }
}

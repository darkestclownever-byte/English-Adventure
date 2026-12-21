package com.ultrahacker.englishadventure

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.work.Configuration
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.ultrahacker.englishadventure.core.ads.AdMobManager
import com.ultrahacker.englishadventure.di.AppContainer

/**
 * Application entry point: boots Firebase, App Check, Crashlytics/Analytics,
 * and AdMob; exposes the manual DI container.
 */
class EnglishAdventureApp : Application(), Configuration.Provider {

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setMinimumLoggingLevel(if (BuildConfig.DEBUG) Log.DEBUG else Log.INFO)
            .build()

    /** Lazily-built manual dependency graph. */
    lateinit var appContainer: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()

        // 1) Default Firebase app.
        FirebaseApp.initializeApp(this)

        // 1b) App Check: Play Integrity in release, Debug provider in debug.
        //     Enforcement is toggled in the Firebase console; initializing here
        //     ensures every request carries an App Check token either way.
        val isDebuggable = (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
            if (isDebuggable) {
                DebugAppCheckProviderFactory.getInstance()
            } else {
                PlayIntegrityAppCheckProviderFactory.getInstance()
            },
        )

        // 2) Telemetry collection (explicit for clarity + remote control via console).
        FirebaseCrashlytics.getInstance().isCrashlyticsCollectionEnabled = true
        FirebaseAnalytics.getInstance(this).setAnalyticsCollectionEnabled(true)

        // 3) Manual DI graph.
        appContainer = AppContainer(this)

        // 4) AdMob SDK: starts only when this build has configured ad IDs.
        AdMobManager.get(this).initialize()
    }

    companion object {
        /** Convenience accessor from anywhere with any Context. */
        fun container(context: Context): AppContainer =
            (context.applicationContext as EnglishAdventureApp).appContainer
    }
}


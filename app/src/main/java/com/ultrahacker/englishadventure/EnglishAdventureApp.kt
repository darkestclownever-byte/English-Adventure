package com.ultrahacker.englishadventure

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.Firebase
import com.google.firebase.appcheck.appcheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.ultrahacker.englishadventure.core.ads.AdMobManager
import com.ultrahacker.englishadventure.di.AppContainer

/**
 * Application entry point: boots Firebase, App Check, Crashlytics/Analytics
 * collection and the notification channel; exposes the manual DI container.
 */
class EnglishAdventureApp : Application() {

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
        Firebase.appCheck.installAppCheckProviderFactory(
            if (isDebuggable) {
                DebugAppCheckProviderFactory.getInstance()
            } else {
                PlayIntegrityAppCheckProviderFactory.getInstance()
            },
        )

        // 2) Telemetry collection (explicit for clarity + remote control via console).
        FirebaseCrashlytics.getInstance().isCrashlyticsCollectionEnabled = true
        FirebaseAnalytics.getInstance(this).setAnalyticsCollectionEnabled(true)

        // 3) Notifications channel for learning reminders.
        createNotificationChannels()

        // 5) Manual DI graph.
        appContainer = AppContainer(this)

        // 6) AdMob SDK: pre-loads rewarded + interstitial ads for responsive UX.
        AdMobManager.get(this).initialize()
    }

    private fun createNotificationChannels() {
        val channel = NotificationChannel(
            CHANNEL_LEARNING_REMINDERS,
            getString(R.string.channel_learning_reminders),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = getString(R.string.channel_learning_reminders_desc)
        }
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_LEARNING_REMINDERS = "learning_reminders"

        /** Convenience accessor from anywhere with any Context. */
        fun container(context: Context): AppContainer =
            (context.applicationContext as EnglishAdventureApp).appContainer
    }
}


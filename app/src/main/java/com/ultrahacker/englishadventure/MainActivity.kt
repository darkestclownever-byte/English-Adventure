package com.ultrahacker.englishadventure

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.rememberNavController
import com.ultrahacker.englishadventure.ui.navigation.AppNavHost
import com.ultrahacker.englishadventure.ui.screens.common.OfflineGate
import com.ultrahacker.englishadventure.ui.screens.common.collectSettings
import com.ultrahacker.englishadventure.ui.theme.EnglishAdventureTheme

/**
 * Single-activity host. Edge-to-edge, settings-driven theming, and kicks off
 * the SecurityGuard watchdog for the lifetime of this activity.
 *
 * Network: a global [OfflineGate] wraps the whole NavHost. If the device goes
 * offline on ANY screen, a blocking overlay appears immediately. Connectivity
 * return auto-navigates back to splash so auth/online checks re-run cleanly.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = EnglishAdventureApp.container(this)
        val settingsRepository = container.userSettingsRepository
        val securityGuard = container.securityGuard

        setContent {
            val settings by settingsRepository.settingsFlow.collectAsState(
                initial = com.ultrahacker.englishadventure.data.settings.UserSettings(),
            )
            val networkOnline by container.networkMonitor.isOnline.collectAsState()
            val settingsState = collectSettings()

            EnglishAdventureTheme(reducedMotion = settings.reducedMotion) {
                val navController = rememberNavController()
                OfflineGate(
                    isOnline = networkOnline,
                    lang = settingsState.lang,
                    navController = navController,
                ) {
                    AppNavHost(navController = navController)
                }
            }
        }

        // Periodic integrity + backend health checks (10-minute ticker).
        // Uses the activity lifecycle scope so checks stop with the activity.
        securityGuard.startPeriodicChecks(scope = lifecycleScope)
    }
}

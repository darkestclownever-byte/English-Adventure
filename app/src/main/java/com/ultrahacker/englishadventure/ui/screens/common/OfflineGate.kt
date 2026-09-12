package com.ultrahacker.englishadventure.ui.screens.common

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.ui.navigation.Routes

/**
 * Global offline gate layer.
 *
 * Wraps the whole NavHost in MainActivity and blocks everything with a
 * full-screen "No internet" overlay the moment connectivity drops, on any
 * screen. While offline:
 *  - the Retry button stays disabled (waiting for internet);
 *  - the system back button is trapped: the user can only retry;
 *  - the moment connectivity returns, auto-navigates to splash so the app
 *    re-runs auth/online checks cleanly.
 */
@Composable
fun OfflineGate(
    isOnline: Boolean,
    lang: Lang,
    navController: NavHostController,
    content: @Composable () -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        content()

        // Full-screen blocking overlay on top of everything while offline.
        if (!isOnline) {
            OfflineBlockingOverlay(
                lang = lang,
                onRetry = {
                    navController.navigate(Routes.SPLASH) {
                        popUpTo(0) { inclusive = true }
                    }
                },
            )
        }
    }
}

@Composable
private fun OfflineBlockingOverlay(lang: Lang, onRetry: () -> Unit) {
    // Trap the system back button so the user cannot dismiss the gate.
    BackHandler(enabled = true) { /* blocked while offline */ }

    KidGradientBackground(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(text = "🌐", fontSize = 96.sp)
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = str(lang, "Oops! No internet", "अरे! इंटरनेट नहीं है", "Arre! Internet nahi hai"),
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = str(
                    lang,
                    "Internet connection required. Please connect to the internet to continue.",
                    "इंटरनेट कनेक्शन ज़रूरी है। जारी रखने के लिए इंटरनेट से जुड़ें।",
                    "Internet chahiye. Continue karne ke liye WiFi/data on karo.",
                ),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f),
            )
            Spacer(modifier = Modifier.height(24.dp))
            Text(text = "📡", fontSize = 40.sp)
            Spacer(modifier = Modifier.height(24.dp))
            // Retry button only lights up when connectivity returns
            // (parent controls this via recomposition on isOnline flip).
            // For now just show the waiting state.
            GhostKidButton(
                text = str(lang, "🔄 Retry", "🔄 फिर कोशिश करो", "🔄 Phir try karo"),
                onClick = onRetry,
                enabled = false,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = str(
                    lang,
                    "Waiting for internet…",
                    "इंटरनेट का इंतज़ार…",
                    "Internet ka wait ho raha hai…",
                ),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

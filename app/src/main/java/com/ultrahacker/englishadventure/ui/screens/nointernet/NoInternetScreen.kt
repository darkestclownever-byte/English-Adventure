package com.ultrahacker.englishadventure.ui.screens.nointernet

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.ui.screens.common.GhostKidButton
import com.ultrahacker.englishadventure.ui.screens.common.KidGradientBackground
import com.ultrahacker.englishadventure.ui.screens.common.appContainer
import com.ultrahacker.englishadventure.ui.screens.common.collectSettings
import com.ultrahacker.englishadventure.ui.screens.common.str

/**
 * Offline wall: big art + friendly trilingual copy. The Retry button only
 * lights up once connectivity returns; the screen also auto-hops back to the
 * splash decision the moment `isOnline` flips true.
 */
@Composable
fun NoInternetScreen(onBackToSplash: () -> Unit) {
    val container = appContainer()
    val settings = collectSettings()
    val lang = settings.lang

    // Track online flips; auto-navigate back to splash decision when reconnected.
    var onlineNow by remember { mutableStateOf(container.networkMonitor.isOnline.value) }
    LaunchedEffect(Unit) {
        container.networkMonitor.isOnline.collect { onlineNow = it }
    }
    LaunchedEffect(onlineNow) {
        if (onlineNow) onBackToSplash()
    }

    BackHandler(enabled = true) { /* trap back while offline: kids cannot proceed */ }

    NoInternetContent(
        lang = lang,
        online = onlineNow,
        onRetry = { if (onlineNow) onBackToSplash() },
    )
}

@Composable
private fun NoInternetContent(lang: Lang, online: Boolean, onRetry: () -> Unit) {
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
            Text(text = if (online) "✅" else "📡", fontSize = 40.sp)
            Spacer(modifier = Modifier.height(24.dp))
            GhostKidButton(
                text = str(lang, "🔄 Retry", "🔄 फिर कोशिश करो", "🔄 Phir try karo"),
                onClick = onRetry,
                enabled = online,
                modifier = Modifier.fillMaxWidth(),
            )
            if (!online) {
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
}

@Preview(showBackground = true)
@Composable
private fun NoInternetPreview() {
    NoInternetContent(lang = Lang.EN, online = false, onRetry = {})
}

package com.ultrahacker.englishadventure.ui.screens.leaderboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.data.model.UserProfile
import com.ultrahacker.englishadventure.domain.LeagueTiers
import com.ultrahacker.englishadventure.ui.screens.common.KidTopBar
import com.ultrahacker.englishadventure.ui.screens.common.pulseIf
import com.ultrahacker.englishadventure.ui.screens.common.str

/** Curated tier colours (bronze -> master). */
private val TIER_COLORS = mapOf(
    LeagueTiers.BRONZE to Color(0xFFCD7F32),
    LeagueTiers.SILVER to Color(0xFFA8B0B8),
    LeagueTiers.GOLD to Color(0xFFFFC93C),
    LeagueTiers.PLATINUM to Color(0xFF7FDBDA),
    LeagueTiers.DIAMOND to Color(0xFF4FC3F7),
    LeagueTiers.MASTER to Color(0xFFAB47BC),
)

private fun tierEmoji(id: String): String = when (id) {
    LeagueTiers.BRONZE -> "🥉"
    LeagueTiers.SILVER -> "🥈"
    LeagueTiers.GOLD -> "🥇"
    LeagueTiers.PLATINUM -> "💠"
    LeagueTiers.DIAMOND -> "💎"
    else -> "👑"
}

/** Standalone LEAGUE route (thin wrapper; same content as the leaderboard tab). */
@Composable
fun LeagueScreen(onBack: () -> Unit) {
    val profile = rememberMyProfile()
    val settings = com.ultrahacker.englishadventure.ui.screens.common.collectSettings()
    Column(modifier = Modifier.fillMaxSize()) {
        KidTopBar(
            title = str(settings.lang, "🏅 My League", "🏅 मेरी लीग", "🏅 Meri League"),
            backContentDesc = str(settings.lang, "Back", "वापस", "Wapas"),
            onBack = onBack,
        )
        LeagueContent(profile = profile, lang = settings.lang)
    }
}

@Composable
private fun rememberMyProfile(): UserProfile? {
    val container = com.ultrahacker.englishadventure.ui.screens.common.appContainer()
    val user by container.authRepository.authState.collectAsState()
    var profile by remember { mutableStateOf<UserProfile?>(null) }
    LaunchedEffect(user?.uid) {
        val uid = user?.uid ?: return@LaunchedEffect
        runCatching {
            container.profileRepository.observeProfile(uid)
                .collect { loaded -> profile = loaded }
        }
    }
    return profile
}

/**
 * The six-tier ladder with my-tier highlight and gentle, never-punitive
 * promotion/demotion explainers.
 */
@Composable
fun LeagueContent(profile: UserProfile?, lang: Lang, modifier: Modifier = Modifier) {
    val myTierId = profile?.league ?: LeagueTiers.BRONZE
    val reducedMotion = com.ultrahacker.englishadventure.ui.screens.common.collectSettings().reducedMotion

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(modifier = Modifier.height(4.dp))

        // Ladder (top tier first).
        LeagueTiers.ALL.asReversed().forEach { tier ->
            val isMine = tier.id == myTierId
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (isMine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                border = if (isMine) androidx.compose.foundation.BorderStroke(3.dp, tierColor(tier.id)) else null,
                modifier = Modifier.fillMaxWidth().pulseIf(enabled = isMine && !reducedMotion),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(tierColor(tier.id)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(text = tierEmoji(tier.id), fontSize = 22.sp)
                    }
                    Text(
                        text = tier.name.get(lang),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    if (isMine) {
                        Surface(shape = RoundedCornerShape(12.dp), color = tierColor(tier.id)) {
                            Text(
                                text = str(lang, "You are here ⭐", "तुम यहाँ हो ⭐", "Tum yahan ho ⭐"),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }
        }

        // Promotion explainer.
        InfoCard(
            emoji = "🎉",
            text = str(
                lang,
                "Top 3 promote up! Finish the week in the top 3 to climb a league!",
                "टॉप 3 अपरेज! हफ़्ते के टॉप 3 में रहो और एक लीग ऊपर जाओ!",
                "Top 3 promote! Hafte ke top 3 mein raho aur ek league upar jao!",
            ),
        )

        // Gentle demotion explainer — supportive tone only.
        InfoCard(
            emoji = "🤗",
            text = str(
                lang,
                "Sometimes ranks dip — that's okay! A soft reminder from below: tomorrow you'll try again 😊",
                "कभी-कभी रैंक गिरती है - कोई बात नहीं! नीचे से प्यार से याद दिलाना: कल फिर try करना 😊",
                "Kabhi rank gir jaati hai — koi baat nahi! Neeche wale ko pyaar se reminder — kal phir try! 😊",
            ),
        )

        // Weekly reset explainer.
        InfoCard(
            emoji = "🔄",
            text = str(
                lang,
                "Every Monday a new week starts: everyone's weekly XP begins fresh at 0 — a new chance for all!",
                "हर सोमवार नया हफ़्ता: सबकी weekly XP 0 से शुरू — सबका बराबर मौका!",
                "Har Monday naya week: sabki weekly XP 0 se shuru — sabka barabar mauka!",
            ),
        )

        Spacer(modifier = Modifier.height(24.dp))
    }
}

private fun tierColor(id: String): Color = TIER_COLORS[id] ?: Color.Gray

@Composable
private fun InfoCard(emoji: String, text: String) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(text = emoji, fontSize = 24.sp)
            Text(text = text, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Start)
        }
    }
}

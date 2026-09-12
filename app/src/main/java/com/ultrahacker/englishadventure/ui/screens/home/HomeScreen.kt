package com.ultrahacker.englishadventure.ui.screens.home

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.data.model.UserProfile
import com.ultrahacker.englishadventure.ui.navigation.Routes
import com.ultrahacker.englishadventure.ui.screens.common.BannerAd
import com.ultrahacker.englishadventure.ui.screens.common.AnimatedCounterText
import com.ultrahacker.englishadventure.ui.screens.common.AvatarBubble
import com.ultrahacker.englishadventure.ui.screens.common.LoadingBox
import com.ultrahacker.englishadventure.ui.screens.common.StatPill
import com.ultrahacker.englishadventure.ui.screens.common.appContainer
import com.ultrahacker.englishadventure.ui.screens.common.collectSettings
import com.ultrahacker.englishadventure.ui.screens.common.screenViewModel
import com.ultrahacker.englishadventure.ui.screens.common.str
import com.ultrahacker.englishadventure.ui.theme.KidPalette

/**
 * Kid dashboard: greeting, animated stat pills, big colorful action cards and
 * a bottom navigation bar. All copy is language-aware.
 */
@Composable
fun HomeScreen(
    onStartLesson: (lessonId: String) -> Unit,
    onNavigate: (route: String) -> Unit,
    onOpenTab: (route: String) -> Unit,
) {
    val container = appContainer()
    val viewModel: HomeViewModel = screenViewModel { HomeViewModel(container) }
    val state by viewModel.state.collectAsState()
    val settings = collectSettings()
    val lang = settings.lang
    val animate = !settings.reducedMotion

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (state.loading && state.profile == null) {
            LoadingBox(
                modifier = Modifier.weight(1f),
                label = str(lang, "Loading your adventure…", "आपका एडवेंचर लोड हो रहा है…", "Adventure load ho raha hai…"),
            )
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp),
            ) {
                Spacer(modifier = Modifier.height(14.dp))
                GreetingRow(profile = state.profile, avatarEmoji = state.avatarEmoji, lang = lang)
                Spacer(modifier = Modifier.height(12.dp))
                StatsRow(state = state, animate = animate)
                Spacer(modifier = Modifier.height(16.dp))
                ActionCards(state = state, lang = lang, onStartLesson = onStartLesson, onNavigate = onNavigate)
                Spacer(modifier = Modifier.height(20.dp))
            }
        }

        BottomTabs(lang = lang, onOpenTab = onOpenTab)
    }
}

@Composable
private fun GreetingRow(profile: UserProfile?, avatarEmoji: String, lang: Lang) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AvatarBubble(emoji = avatarEmoji, size = 54.dp)
        Column {
            Text(
                text = str(lang, "Hey ", "अरे ", "Hey ") + (profile?.displayName?.ifBlank { null } ?: str(lang, "Explorer", "एक्सप्लोरर", "Explorer")) + "! 👋",
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                text = str(lang, "Ready for today's quest? 🗺️", "आज के क्वेस्ट के लिए तैयार? 🗺️", "Aaj ke quest ke liye ready? 🗺️"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
            )
        }
    }
}

@Composable
private fun StatsRow(state: HomeUiState, animate: Boolean) {
    val profile = state.profile
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        StatPill(
            emoji = "🔥",
            value = profile?.streakCurrent ?: 0,
            label = str(Lang.EN, "", "", ""),
            animate = animate,
            containerColor = KidPalette.CoralOrange.copy(alpha = 0.18f),
            contentColor = KidPalette.InkText,
            modifier = Modifier.weight(1f),
        )
        StatPill(
            emoji = "⭐",
            value = profile?.stars ?: 0,
            label = "",
            animate = animate,
            containerColor = KidPalette.StarGold.copy(alpha = 0.25f),
            modifier = Modifier.weight(1f),
        )
        StatPill(
            emoji = "⚡",
            value = profile?.xpTotal ?: 0,
            label = "XP",
            animate = animate,
            containerColor = KidPalette.SkyBlue.copy(alpha = 0.2f),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ActionCards(
    state: HomeUiState,
    lang: Lang,
    onStartLesson: (String) -> Unit,
    onNavigate: (String) -> Unit,
) {
    // ---- Continue Learning hero card ---------------------------------------
    val next = state.nextLesson
    HeroCard(
        title = if (next != null) {
            next.title.get(lang)
        } else {
            str(lang, "All worlds cleared! 🏆", "सारी दुनिया जीत ली! 🏆", "Saari duniya jeet li! 🏆")
        },
        subtitle = if (next != null) {
            str(lang, "Continue Learning", "सीखना जारी रखें", "Seekhna jaari rakho") +
                " • " + (state.nextLessonWorld?.emoji ?: "") + " " + (state.nextLessonWorld?.title?.get(lang) ?: "")
        } else {
            str(lang, "You are a superstar!", "तुम सुपरस्टार हो!", "Tum superstar ho!")
        },
        enabled = next != null,
        onClick = { next?.let { onStartLesson(it.id) } },
    )

    CardGridRow(
        left = ActionCardData(emoji = "🗺️", title = str(lang, "Adventure Map", "एडवेंचर मैप", "Adventure Map"), background = KidPalette.SkyBlue.copy(alpha = 0.22f), onClick = { onNavigate(Routes.MAP) }),
        right = ActionCardData(emoji = "🎮", title = str(lang, "Games Hub", "गेम्स हब", "Games Hub"), background = KidPalette.CoralOrange.copy(alpha = 0.2f), onClick = { onNavigate(Routes.GAMES_HUB) }),
    )

    val daily = state.dailyState
    val dailyTarget = daily?.target ?: state.dailyDef?.target ?: 1
    val dailyProgress = daily?.progress ?: 0
    CardGridRow(
        left = ActionCardData(
            emoji = "📅",
            title = str(lang, "Daily Challenge", "डेली चैलेंज", "Daily Challenge"),
            subtitle = when {
                daily != null && daily.claimed -> str(lang, "Claimed ✓", "मिल गया ✓", "Mil gaya ✓")
                else -> "$dailyProgress/$dailyTarget " + str(lang, "today", "आज", "aaj")
            },
            background = KidPalette.StarGold.copy(alpha = 0.25f),
            onClick = { onNavigate(Routes.DAILY_CHALLENGE) },
        ),
        right = ActionCardData(emoji = "📚", title = str(lang, "Story Mode", "स्टोरी मोड", "Story Mode"), background = KidPalette.SoftLavender, onClick = { onNavigate(Routes.STORIES) }),
    )

    CardGridRow(
        left = ActionCardData(emoji = "🔤", title = str(lang, "Vocabulary", "शब्दावली", "Vocabulary"), background = KidPalette.CorrectGreen.copy(alpha = 0.2f), onClick = { onNavigate(Routes.VOCABULARY) }),
        right = ActionCardData(emoji = "🏆", title = str(lang, "Leaderboard", "लीडरबोर्ड", "Leaderboard"), background = KidPalette.SkyBlue.copy(alpha = 0.22f), onClick = { onNavigate(Routes.LEADERBOARD) }),
    )

    // Earn Stars: rewarded-ad entry point. Premium placement because
    // it's the kid-facing conversion funnel.
    CardGridRow(
        left = ActionCardData(
            emoji = "🎬",
            title = str(lang, "Watch & Earn", "देखो & कमाओ", "Watch & Earn"),
            subtitle = str(lang, "Free stars ⭐", "मुफ्त सितारे ⭐", "Free stars ⭐"),
            background = KidPalette.StarGold.copy(alpha = 0.3f),
            onClick = { onNavigate(Routes.EARN_STARS) },
        ),
        right = ActionCardData(emoji = "🛍️", title = str(lang, "Star Shop", "स्टार दुकान", "Star Shop"), background = KidPalette.SoftLavender, onClick = { onNavigate(Routes.SHOP) }),
    )

    HeroCard(
        title = str(lang, "My Mistakes 🩹", "मेरी गलतियाँ 🩹", "Meri galtiyan 🩹"),
        subtitle = str(lang, "Practice and fix them!", "अभ्यास करो और ठीक करो!", "Practice karo aur theek karo!"),
        enabled = true,
        onClick = { onNavigate(Routes.MY_MISTAKES) },
        containerColor = KidPalette.WrongRed.copy(alpha = 0.14f),
    )
}

private data class ActionCardData(
    val emoji: String,
    val title: String,
    val subtitle: String = "",
    val background: Color,
    val onClick: () -> Unit,
)

@Composable
private fun CardGridRow(left: ActionCardData, right: ActionCardData) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        SmallActionCard(data = left, modifier = Modifier.weight(1f))
        SmallActionCard(data = right, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun HeroCard(
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit,
    containerColor: Color = Color.Transparent,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(24.dp),
        color = if (containerColor == Color.Transparent) Color.Transparent else containerColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                .background(
                    brush = Brush.horizontalGradient(
                        listOf(KidPalette.SkyBlue.copy(alpha = 0.85f), KidPalette.CorrectGreen.copy(alpha = 0.75f)),
                    ),
                )
                .padding(18.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text = title, style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 2)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.9f),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                )
            }
        }
    }
}

@Composable
private fun SmallActionCard(data: ActionCardData, modifier: Modifier = Modifier) {
    Surface(
        onClick = data.onClick,
        shape = RoundedCornerShape(22.dp),
        color = data.background,
        modifier = modifier.height(132.dp),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(text = data.emoji, fontSize = 38.sp)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = data.title,
                style = MaterialTheme.typography.titleSmall,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
            if (data.subtitle.isNotBlank()) {
                Text(
                    text = data.subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

private enum class BottomTab(val route: String, val emoji: String) {
    HOME(Routes.HOME, "🏠"),
    MAP(Routes.MAP, "🗺️"),
    LEADERBOARD(Routes.LEADERBOARD, "🏆"),
    PROFILE(Routes.PROFILE, "👤"),
}

@Composable
private fun BottomTabs(lang: Lang, onOpenTab: (String) -> Unit) {
    val labels = mapOf(
        BottomTab.HOME to str(lang, "Home", "होम", "Home"),
        BottomTab.MAP to str(lang, "Map", "मैप", "Map"),
        BottomTab.LEADERBOARD to str(lang, "Ranks", "रैंक", "Ranks"),
        BottomTab.PROFILE to str(lang, "Profile", "प्रोफ़ाइल", "Profile"),
    )
    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
        BottomTab.entries.forEach { tab ->
            NavigationBarItem(
                selected = tab == BottomTab.HOME,
                onClick = { if (tab != BottomTab.HOME) onOpenTab(tab.route) },
                icon = { Text(text = tab.emoji, fontSize = 22.sp) },
                label = { Text(labels[tab] ?: "") },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                ),
            )
        }
    }
}

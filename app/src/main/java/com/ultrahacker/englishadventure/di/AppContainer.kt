package com.ultrahacker.englishadventure.di

import android.content.Context
import com.google.firebase.firestore.FirebaseFirestore
import com.ultrahacker.englishadventure.core.analytics.AnalyticsTracker
import com.ultrahacker.englishadventure.core.network.NetworkMonitor
import com.ultrahacker.englishadventure.core.security.SecurityGuard
import com.ultrahacker.englishadventure.core.speech.SpeechRecognitionManager
import com.ultrahacker.englishadventure.core.tts.TextToSpeechManager
import com.ultrahacker.englishadventure.data.repo.AchievementRepository
import com.ultrahacker.englishadventure.data.repo.AuthRepository
import com.ultrahacker.englishadventure.data.repo.ChallengeRepository
import com.ultrahacker.englishadventure.data.repo.ContentRepository
import com.ultrahacker.englishadventure.data.repo.LeaderboardRepository
import com.ultrahacker.englishadventure.data.repo.MistakeRepository
import com.ultrahacker.englishadventure.data.repo.ProfileRepository
import com.ultrahacker.englishadventure.data.repo.ProgressRepository
import com.ultrahacker.englishadventure.data.repo.ShopRepository
import com.ultrahacker.englishadventure.data.repo.VocabularyRepository
import com.ultrahacker.englishadventure.data.repo.AdRewardRepository
import com.ultrahacker.englishadventure.data.repo.ServerRewardsClient
import com.ultrahacker.englishadventure.data.repo.ServerEconomyClient
import com.ultrahacker.englishadventure.data.settings.UserSettingsRepository

/**
 * Manual dependency container (no Hilt/KSP by design).
 *
 * All singletons are lazily constructed; the application context is held
 * exactly once here and passed down.
 */
class AppContainer(private val appContext: Context) {

    /** Application context — usable wherever a UI Activity is not required. */
    val applicationContext: Context get() = appContext.applicationContext

    // ---- core ---------------------------------------------------------------
    val networkMonitor: NetworkMonitor by lazy { NetworkMonitor(appContext) }

    val analyticsTracker: AnalyticsTracker by lazy {
        AnalyticsTracker(com.google.firebase.analytics.FirebaseAnalytics.getInstance(appContext))
    }

    val securityGuard: SecurityGuard by lazy { SecurityGuard(appContext, analyticsTracker) }

    /** Fresh TTS instance per consumer (screens must call shutdown on dispose). */
    fun newTextToSpeechManager(): TextToSpeechManager = TextToSpeechManager(appContext)

    val speechRecognitionManager: SpeechRecognitionManager by lazy {
        SpeechRecognitionManager(appContext)
    }

    // ---- settings / content -------------------------------------------------
    val userSettingsRepository: UserSettingsRepository by lazy {
        UserSettingsRepository(appContext)
    }

    val contentRepository: ContentRepository by lazy { ContentRepository(appContext) }

    // ---- auth + data --------------------------------------------------------
    val authRepository: AuthRepository by lazy { AuthRepository(analyticsTracker) }

    private val firestore: FirebaseFirestore by lazy { FirebaseFirestore.getInstance() }

    val serverEconomyClient: ServerEconomyClient by lazy { ServerEconomyClient() }

    val profileRepository: ProfileRepository by lazy {
        ProfileRepository(firestore, serverEconomyClient)
    }

    val leaderboardRepository: LeaderboardRepository by lazy { LeaderboardRepository(firestore) }

    val progressRepository: ProgressRepository by lazy { ProgressRepository(firestore, serverRewardsClient) }

    val mistakeRepository: MistakeRepository by lazy { MistakeRepository(firestore) }

    val achievementRepository: AchievementRepository by lazy {
        AchievementRepository(contentRepository, profileRepository, analyticsTracker)
    }

    val challengeRepository: ChallengeRepository by lazy {
        ChallengeRepository(firestore, contentRepository)
    }

    val shopRepository: ShopRepository by lazy {
        ShopRepository(firestore, contentRepository, analyticsTracker, serverEconomyClient)
    }

    val serverRewardsClient: ServerRewardsClient by lazy { ServerRewardsClient() }

    val adRewardRepository: AdRewardRepository by lazy { AdRewardRepository() }

    val vocabularyRepository: VocabularyRepository by lazy {
        VocabularyRepository(firestore, contentRepository, serverEconomyClient)
    }
}



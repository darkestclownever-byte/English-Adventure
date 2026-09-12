package com.ultrahacker.englishadventure.data.repo

import com.ultrahacker.englishadventure.core.analytics.AnalyticsTracker
import com.ultrahacker.englishadventure.data.model.AchievementDef
import com.ultrahacker.englishadventure.data.model.UserProfile

/**
 * Evaluates achievement definitions (bundled assets) against a profile and
 * unlocks the newly satisfied ones.
 *
 * NOTE(deviation): "perfect_tests" has no dedicated counter in UserStats yet;
 * it is approximated by testsCompleted until Phase 2 adds a perfectTests
 * stat server-side.
 */
class AchievementRepository(
    private val contentRepository: ContentRepository,
    private val profileRepository: ProfileRepository,
    private val analytics: AnalyticsTracker,
) {

    /** Validated achievement catalogue from assets. */
    fun loadDefs(): List<AchievementDef> = contentRepository.achievements()

    /**
     * Finds achievement defs newly satisfied by [profile] but not yet present
     * in its achievements list.
     */
    fun evaluate(profile: UserProfile): List<AchievementDef> {
        val held = profile.achievements.toSet()
        return loadDefs().filter { def ->
            def.id !in held && isSatisfied(def, profile)
        }
    }

    /**
     * Persists + announces all newly satisfied achievements; returns their
     * ids. Star rewards are granted by the caller alongside.
     */
    suspend fun unlockNew(profile: UserProfile): List<String> {
        val unlocked = evaluate(profile)
        unlocked.forEach { def ->
            profileRepository.addAchievement(profile.uid, def.id)
            analytics.logAchievementUnlocked(def.id)
        }
        return unlocked.map { it.id }
    }

    private fun isSatisfied(def: AchievementDef, profile: UserProfile): Boolean {
        val value = when (def.conditionType) {
            "lessons_completed" -> profile.stats.lessonsCompleted
            "streak_days" -> profile.streakCurrent
            "xp_total" -> profile.xpTotal
            // TODO(phase-2): track real perfect-test count instead of proxying testsCompleted.
            "perfect_tests" -> profile.stats.testsCompleted
            "games_played" -> profile.stats.gamesPlayed
            "stories_completed" -> profile.stats.storiesCompleted
            "vocab_learned" -> profile.stats.vocabLearned
            else -> return false
        }
        return value >= def.threshold
    }
}

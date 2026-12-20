package com.ultrahacker.englishadventure.data.repo

import com.ultrahacker.englishadventure.core.analytics.AnalyticsTracker
import com.ultrahacker.englishadventure.data.model.AchievementDef
import com.ultrahacker.englishadventure.data.model.UserProfile

/**
 * Evaluates achievement definitions (bundled assets) against a profile and
 * unlocks the newly satisfied ones.
 *
 * Achievement criteria are mirrored by the server; its callable rechecks
 * eligibility before adding the badge and crediting stars.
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
     * Requests server-verified claims for all newly satisfied achievements
     * and returns the ids whose claims succeeded.
     */
    suspend fun unlockNew(profile: UserProfile): List<String> {
        val newlyClaimed = mutableListOf<String>()
        for (def in evaluate(profile)) {
            val result = profileRepository.addAchievement(profile.uid, def.id)
            if (result.isSuccess) {
                newlyClaimed += def.id
                analytics.logAchievementUnlocked(def.id)
            }
        }
        return newlyClaimed
    }

    private fun isSatisfied(def: AchievementDef, profile: UserProfile): Boolean {
        val value = when (def.conditionType) {
            "lessons_completed" -> profile.stats.lessonsCompleted
            "streak_days" -> profile.streakCurrent
            "xp_total" -> profile.xpTotal
            "perfect_tests" -> profile.stats.perfectTests
            "games_played" -> profile.stats.gamesPlayed
            "stories_completed" -> profile.stats.storiesCompleted
            "vocab_learned" -> profile.stats.vocabLearned
            else -> return false
        }
        return value >= def.threshold
    }
}

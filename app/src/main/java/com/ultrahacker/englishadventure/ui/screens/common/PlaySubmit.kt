package com.ultrahacker.englishadventure.ui.screens.common

import android.os.SystemClock
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.data.model.AttemptKinds
import com.ultrahacker.englishadventure.data.model.AttemptRequest
import com.ultrahacker.englishadventure.data.model.RewardResult
import com.ultrahacker.englishadventure.di.AppContainer
import kotlinx.coroutines.flow.first

/**
 * Shared submission pipeline for games / stories / revision sessions.
 *
 * Centralises: uid resolution, attempt assembly (with anti-cheat-safe real
 * elapsed time), reward submission, stat bumps, activity-best recording
 * (`game_<id>`/`story_<id>` progress keys) and daily-challenge progress.
 * Every network touch is best-effort: gameplay never crashes on failure.
 */
suspend fun submitPlayAttempt(
    container: AppContainer,
    itemId: String,
    kind: String,
    scorePct: Int,
    correct: Int,
    total: Int,
    startedElapsedMs: Long,
    /** Firestore progress key for best-score records; defaults to [itemId]. */
    bestKey: String = itemId,
    /** Whether finishing this activity advances today's daily challenge. */
    countAsDailyProgress: Boolean = true,
): RewardResult {
    val uid = container.authRepository.authState.value?.uid
    if (uid == null) {
        return RewardResult(accepted = false, rejectReason = "not_signed_in")
    }

    var displayName = ""
    var avatarId = "fox"
    try {
        container.profileRepository.observeProfile(uid).first()?.let { profile ->
            displayName = profile.displayName
            avatarId = profile.avatarId.ifBlank { "fox" }
        }
    } catch (_: Throwable) {
        // cosmetic-only fields; proceed with defaults
    }

    val attempt = AttemptRequest(
        levelOrItemId = itemId,
        kind = kind,
        scorePct = scorePct.coerceIn(0, 100),
        correct = correct.coerceAtLeast(0),
        total = total.coerceAtLeast(0),
        durationMs = SystemClock.elapsedRealtime() - startedElapsedMs,
        clientEpochMs = System.currentTimeMillis(),
    )

    val reward = try {
        container.progressRepository.submitAttempt(
            uid = uid,
            attempt = attempt,
            isBoss = false,
            prevBest = null,
            displayName = displayName,
            avatarId = avatarId,
        )
    } catch (_: Throwable) {
        RewardResult(accepted = false, rejectReason = "sync_failed")
    }

    if (reward.accepted) {
        // Lifetime counters (best-effort).
        try {
            when (kind) {
                AttemptKinds.GAME -> container.profileRepository.bumpStats(
                    uid = uid,
                    statDeltas = mapOf("gamesPlayed" to 1),
                )
                AttemptKinds.STORY -> container.profileRepository.bumpStats(
                    uid = uid,
                    statDeltas = mapOf("storiesCompleted" to 1),
                )
                else -> Unit
            }
        } catch (_: Throwable) {
        }
        // Best-score record so hubs can show "Best: N%" chips.
        try {
            container.progressRepository.recordActivityBest(uid, bestKey, scorePct)
        } catch (_: Throwable) {
        }
        // Daily challenge progress (any completed activity counts positively).
        if (countAsDailyProgress) {
            try {
                container.challengeRepository.incrementDaily(uid, 1)
            } catch (_: Throwable) {
            }
        }
    }
    return reward
}

// ---------------------------------------------------------------------------
// Praise / encourage rotations (kid-positive, never shaming)
// ---------------------------------------------------------------------------

private val PRAISE_LINES = listOf(
    Triple("Awesome! 🎉", "शाबाश! 🎉", "Awesome! 🎉"),
    Triple("Superb! ⭐", "शानदार! ⭐", "Superb! ⭐"),
    Triple("You rock! 💪", "तुम कमाल हो! 💪", "You rock! 💪"),
)

private val ENCOURAGE_LINES = listOf(
    Triple("Almost there! Try again 🌈", "बस थोड़ा और! फिर कोशिश करो 🌈", "Almost there! Try again 🌈"),
    Triple("Mistakes help us learn 🌱", "गलतियों से ही सीखते हैं 🌱", "Galtiyon se hi seekhte hain 🌱"),
    Triple("You've got this! 💫", "तुम कर सकते हो! 💫", "You've got this! 💫"),
)

/** Rotating praise line for correct answers. */
fun praiseFor(answerIndex: Int, lang: Lang): String {
    val p = PRAISE_LINES[answerIndex.mod(PRAISE_LINES.size)]
    return str(lang, p.first, p.second, p.third)
}

/** Rotating gentle encouragement for wrong answers. */
fun encourageFor(answerIndex: Int, lang: Lang): String {
    val e = ENCOURAGE_LINES[answerIndex.mod(ENCOURAGE_LINES.size)]
    return str(lang, e.first, e.second, e.third)
}

// ---------------------------------------------------------------------------
// Avatar catalog helpers (shared by Profile / Inventory / Leaderboard)
// ---------------------------------------------------------------------------

object AvatarCatalog {

    /** Avatars every kid owns from day one (shop avatars need purchase). */
    val FREE_BASE_IDS: Set<String> = setOf(
        "fox", "cat", "lion", "rabbit", "tiger", "penguin", "owl",
    )

    /** Resolves an avatar emoji by id, falling back to the friendly fox. */
    fun emojiFor(defs: List<com.ultrahacker.englishadventure.data.model.AvatarDef>, avatarId: String?): String =
        defs.firstOrNull { it.id == avatarId }?.emoji ?: "🦊"
}

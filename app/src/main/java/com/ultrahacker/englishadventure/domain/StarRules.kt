package com.ultrahacker.englishadventure.domain

/**
 * Pure scoring rules converting a score percentage into stars.
 *
 * Normal levels cap at 3 stars; boss levels use a stretched scale capped at 5.
 */
object StarRules {

    /** Stars for a normal level at [scorePct]. */
    fun scoreToStars(scorePct: Int, isBoss: Boolean): Int {
        val clamped = scorePct.coerceIn(0, 100)
        return if (isBoss) {
            when {
                clamped >= 90 -> 5
                clamped >= 75 -> 4
                clamped >= 60 -> 3
                clamped >= 45 -> 2
                clamped >= 30 -> 1
                else -> 0
            }
        } else {
            when {
                clamped >= 90 -> 3
                clamped >= 75 -> 2
                clamped >= 50 -> 1
                else -> 0
            }
        }
    }
}

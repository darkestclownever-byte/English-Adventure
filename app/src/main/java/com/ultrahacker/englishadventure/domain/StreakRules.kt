package com.ultrahacker.englishadventure.domain

import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Reward granted when a streak milestone is reached. */
data class StreakMilestone(
    val day: Int,
    val xp: Int,
    val stars: Int,
)

/**
 * Pure rules for daily-streak bookkeeping.
 *
 * Day keys are computed in IST by default (UTC+05:30) because the target
 * audience is India; pass [todayKey]'s offset explicitly if that changes.
 */
object StreakRules {

    private val MILESTONES = listOf(3, 7, 14, 30, 60, 100)

    private val REWARDS: Map<Int, Pair<Int, Int>> = mapOf(
        3 to (20 to 5),
        7 to (50 to 10),
        14 to (100 to 20),
        30 to (200 to 40),
        60 to (400 to 80),
        100 to (600 to 120),
    )

    /**
     * Returns the milestone hit exactly at day-streak [day], or null when
     * [day] is not one of the supported milestones.
     */
    fun milestoneFor(day: Int): StreakMilestone? {
        val reward = REWARDS[day] ?: return null
        return StreakMilestone(day = day, xp = reward.first, stars = reward.second)
    }

    /** All supported milestone days in ascending order. */
    fun milestoneDays(): List<Int> = MILESTONES

    /** "yyyy-MM-dd" key for [epochMs] at UTC offset [utcOffsetMin] minutes. */
    fun todayKey(epochMs: Long, utcOffsetMin: Int = DEFAULT_UTC_OFFSET_MIN): String {
        val zone = zoneFor(utcOffsetMin)
        val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
        return OffsetDateTime.ofInstant(Instant.ofEpochMilli(epochMs), zone).format(formatter)
    }

    /** Convenience: yesterday's key relative to [epochMs]. */
    fun yesterdayKey(epochMs: Long, utcOffsetMin: Int = DEFAULT_UTC_OFFSET_MIN): String =
        todayKey(epochMs - 24L * 60 * 60 * 1000, utcOffsetMin)

    /** True when both keys denote the same calendar day. */
    fun isSameDay(a: String, b: String): Boolean = a == b && a.isNotBlank()

    /** True when [dayKey] is exactly one day before [referenceKey] (ISO dates compare lexicographically). */
    fun isConsecutiveDay(previousKey: String, referenceKey: String): Boolean {
        if (previousKey.isBlank() || referenceKey.isBlank()) return false
        return try {
            val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
            val prev = java.time.LocalDate.parse(previousKey, formatter)
            val ref = java.time.LocalDate.parse(referenceKey, formatter)
            prev.plusDays(1) == ref
        } catch (_: Exception) {
            false
        }
    }

    private fun zoneFor(utcOffsetMin: Int): ZoneOffset =
        ZoneOffset.ofHoursMinutes(utcOffsetMin / 60, utcOffsetMin % 60)

    const val DEFAULT_UTC_OFFSET_MIN = 330 // UTC+05:30 (IST)
}

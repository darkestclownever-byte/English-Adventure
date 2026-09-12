package com.ultrahacker.englishadventure.core.util

import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.WeekFields

/**
 * Shared clock/week helpers.
 *
 * WEEK-ID CONTRACT: ids are derived client-side from the IST clock using the
 * ISO week scheme ("2025-W33"). Must stay byte-compatible with
 * ProgressRepository/LeaderboardRepository and the backend board keys.
 */

/** IST-anchored today key (same format as StreakRules.todayKey). */
fun currentDayKey(nowEpochMs: Long = System.currentTimeMillis()): String {
    val date = java.time.Instant.ofEpochMilli(nowEpochMs)
        .atZone(java.time.ZoneOffset.ofHoursMinutes(5, 30))
        .toLocalDate()
    return date.toString()
}

/** IST-anchored ISO week id, e.g. "2025-W33". */
fun currentWeekId(nowEpochMs: Long = System.currentTimeMillis()): String {
    val date = java.time.Instant.ofEpochMilli(nowEpochMs)
        .atZone(java.time.ZoneOffset.ofHoursMinutes(5, 30))
        .toLocalDate()
    val fields = WeekFields.ISO
    return "%04d-W%02d".format(
        date.get(fields.weekBasedYear()),
        date.get(fields.weekOfWeekBasedYear()),
    )
}

package com.ultrahacker.englishadventure.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ultrahacker.englishadventure.core.util.Lang
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.userSettingsStore: DataStore<Preferences> by preferencesDataStore(
    name = "user_settings",
)

/** Immutable snapshot of locally-persisted player/app settings. */
data class UserSettings(
    val lang: Lang = Lang.EN,
    val ttsEnabled: Boolean = true,
    val reducedMotion: Boolean = false,
    val parentPin: String = "",
    /** ADDITIVE (feature phase): parent-configured daily learning goal in minutes (10..60). */
    val dailyGoalMin: Int = 20,
    /** ADDITIVE (feature phase): parent toggle for learning-reminder notifications (WorkManager TODO). */
    val notifyReminders: Boolean = true,
)

/**
 * DataStore-backed app settings. Single source of truth for language, TTS,
 * motion and parental-control preferences; exposed as cold [Flow]s.
 */
class UserSettingsRepository(private val context: Context) {

    private object Keys {
        val LANG = stringPreferencesKey("lang")
        val TTS_ENABLED = stringPreferencesKey("tts_enabled")
        val REDUCED_MOTION = stringPreferencesKey("reduced_motion")
        val PARENT_PIN = stringPreferencesKey("parent_pin")
        val DAILY_GOAL_MIN = intPreferencesKey("daily_goal_min")
        val NOTIFY_REMINDERS = stringPreferencesKey("notify_reminders")
    }

    /** Emits the full settings snapshot on every change. */
    val settingsFlow: Flow<UserSettings> = context.userSettingsStore.data.map { prefs ->
        UserSettings(
            lang = Lang.from(prefs[Keys.LANG]),
            ttsEnabled = prefs[Keys.TTS_ENABLED]?.toBooleanStrictOrNull() ?: true,
            reducedMotion = prefs[Keys.REDUCED_MOTION]?.toBooleanStrictOrNull() ?: false,
            parentPin = prefs[Keys.PARENT_PIN].orEmpty(),
            dailyGoalMin = (prefs[Keys.DAILY_GOAL_MIN] ?: 20).coerceIn(10, 60),
            notifyReminders = prefs[Keys.NOTIFY_REMINDERS]?.toBooleanStrictOrNull() ?: true,
        )
    }

    suspend fun setLang(lang: Lang) {
        context.userSettingsStore.edit { it[Keys.LANG] = lang.name }
    }

    suspend fun setTtsEnabled(enabled: Boolean) {
        context.userSettingsStore.edit { it[Keys.TTS_ENABLED] = enabled.toString() }
    }

    suspend fun setReducedMotion(reduced: Boolean) {
        context.userSettingsStore.edit { it[Keys.REDUCED_MOTION] = reduced.toString() }
    }

    suspend fun setParentPin(pin: String) {
        context.userSettingsStore.edit { it[Keys.PARENT_PIN] = pin }
    }

    /** ADDITIVE (feature phase): persists the parent-configured daily goal. */
    suspend fun setDailyGoalMin(minutes: Int) {
        context.userSettingsStore.edit { it[Keys.DAILY_GOAL_MIN] = minutes.coerceIn(10, 60) }
    }

    /** ADDITIVE (feature phase): persists the reminder-notification preference. */
    suspend fun setNotifyReminders(enabled: Boolean) {
        context.userSettingsStore.edit { it[Keys.NOTIFY_REMINDERS] = enabled.toString() }
    }
}

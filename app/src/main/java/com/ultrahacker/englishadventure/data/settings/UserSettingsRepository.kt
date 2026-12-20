package com.ultrahacker.englishadventure.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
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
    }

    /** Emits the full settings snapshot on every change. */
    val settingsFlow: Flow<UserSettings> = context.userSettingsStore.data.map { prefs ->
        UserSettings(
            lang = Lang.from(prefs[Keys.LANG]),
            ttsEnabled = prefs[Keys.TTS_ENABLED]?.toBooleanStrictOrNull() ?: true,
            reducedMotion = prefs[Keys.REDUCED_MOTION]?.toBooleanStrictOrNull() ?: false,
            parentPin = prefs[Keys.PARENT_PIN].orEmpty(),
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

    /** Remove all local preferences after the account is permanently deleted. */
    suspend fun clearAll() {
        context.userSettingsStore.edit { it.clear() }
    }

}

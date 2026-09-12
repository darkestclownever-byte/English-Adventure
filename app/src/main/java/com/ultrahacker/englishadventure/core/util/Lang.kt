package com.ultrahacker.englishadventure.core.util

/**
 * Supported UI/content languages. Persisted in DataStore as lowercase name.
 */
enum class Lang {
    EN,
    HI,
    HINGLISH;

    companion object {
        /** Safe parse with fallback to [EN]. */
        fun from(raw: String?): Lang = entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: EN
    }
}

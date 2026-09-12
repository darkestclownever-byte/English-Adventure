package com.ultrahacker.englishadventure.core.util

import kotlinx.serialization.Serializable

/**
 * Trilingual text container used across all curriculum content.
 *
 * Fallback chain: requested language -> English -> empty string.
 */
@Serializable
data class TriText(
    val en: String = "",
    val hi: String = "",
    val hinglish: String = "",
) {
    /**
     * Resolves the text for [lang], falling back to English when the requested
     * translation is blank.
     */
    fun get(lang: Lang): String = when (lang) {
        Lang.HI -> hi.ifBlank { en }
        Lang.HINGLISH -> hinglish.ifBlank { en }
        Lang.EN -> en
    }.ifBlank { en }

    /** True when no translation is present at all. */
    fun isBlank(): Boolean = en.isBlank() && hi.isBlank() && hinglish.isBlank()
}

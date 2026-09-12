package com.ultrahacker.englishadventure.ui.navigation

/**
 * Central route registry for the whole app.
 *
 * Parameterised destinations use Nav-argument placeholders; the `fun`
 * builders produce concrete route strings for navigation calls.
 */
object Routes {
    // ---- flow entry ---------------------------------------------------------
    const val SPLASH = "splash"
    const val LOGIN = "login"
    const val NO_INTERNET = "no_internet"
    const val PROFILE_SETUP = "profile_setup"

    // ---- main hubs ----------------------------------------------------------
    const val HOME = "home"
    const val MAP = "map"
    const val GAMES_HUB = "games_hub"
    const val STORIES = "stories"
    const val VOCABULARY = "vocabulary"
    const val DAILY_CHALLENGE = "daily_challenge"
    const val LEADERBOARD = "leaderboard"
    const val LEAGUE = "league"
    const val PROFILE = "profile"
    const val STATS = "stats"
    const val ACHIEVEMENTS = "achievements"
    const val REVISION = "revision"
    const val MY_MISTAKES = "my_mistakes"

    /** Self-contained revision practice session (no nav args; builds its own queue). */
    const val REV_PRACTICE = "revision_practice"
    const val EARN_STARS = "earn_stars"
    const val SHOP = "shop"
    const val INVENTORY = "inventory"
    const val SETTINGS = "settings"
    const val PARENT_DASHBOARD = "parent_dashboard"

    // ---- parameterised ------------------------------------------------------
    const val WORLD = "world/{worldId}"
    const val LESSON = "lesson/{lessonId}"
    const val QUIZ = "quiz/{sessionId}"
    const val RESULT = "result/{sessionId}"
    const val GAME_WORD_CATCHER = "game/word_catcher"
    const val GAME_SENTENCE_BUILDER = "game/sentence_builder"
    const val GAME_GRAMMAR_BATTLE = "game/grammar_battle"
    const val STORY_READER = "story_reader/{storyId}"

    /** sessionId format: "{levelOrItemId}|{kind}|{questionCount}". */
    const val ARG_WORLD_ID = "worldId"
    const val ARG_LESSON_ID = "lessonId"
    const val ARG_SESSION_ID = "sessionId"
    const val ARG_STORY_ID = "storyId"

    fun world(worldId: String): String = "world/$worldId"
    fun lesson(lessonId: String): String = "lesson/$lessonId"

    /** Encodes a quiz session id; parts must not contain '|'. */
    fun quiz(levelOrItemId: String, kind: String, count: Int): String =
        "quiz/$levelOrItemId|$kind|$count"

    fun result(sessionId: String): String = "result/$sessionId"
    fun storyReader(storyId: String): String = "story_reader/$storyId"
}

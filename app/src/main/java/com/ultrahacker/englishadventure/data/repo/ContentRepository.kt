package com.ultrahacker.englishadventure.data.repo

import android.content.Context
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.ultrahacker.englishadventure.data.content.ContentValidator
import com.ultrahacker.englishadventure.data.model.AchievementDef
import com.ultrahacker.englishadventure.data.model.AvatarDef
import com.ultrahacker.englishadventure.data.model.DailyChallengeDef
import com.ultrahacker.englishadventure.data.model.LessonSpec
import com.ultrahacker.englishadventure.data.model.QuestionSpec
import com.ultrahacker.englishadventure.data.model.ShopItemDef
import com.ultrahacker.englishadventure.data.model.StorySpec
import com.ultrahacker.englishadventure.data.model.UnitSpec
import com.ultrahacker.englishadventure.data.model.VocabularyWord
import com.ultrahacker.englishadventure.data.model.WorldMeta
import kotlinx.serialization.json.Json

/**
 * Loads + validates all bundled curriculum content from `assets/content/`.
 *
 * Contract:
 *  - every parsed entity passes through [ContentValidator];
 *  - invalid entries are logged (Crashlytics non-fatal) and skipped;
 *  - missing asset files resolve to empty content, never exceptions;
 *  - everything is cached in memory after first read.
 */
class ContentRepository(private val appContext: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    // ---- caches -------------------------------------------------------------
    private var cachedWorlds: List<WorldMeta>? = null
    private val worldCache = HashMap<Int, WorldContent>()
    private var cachedStories: List<StorySpec>? = null
    private var cachedVocabulary: List<VocabularyWord>? = null
    private var cachedAchievements: List<AchievementDef>? = null
    private var cachedShopItems: List<ShopItemDef>? = null
    private var cachedChallenges: List<DailyChallengeDef>? = null
    private var cachedAvatars: List<AvatarDef>? = null
    private var cachedQuestionIndex: Map<String, Pair<LessonSpec, QuestionSpec>>? = null

    /** All valid worlds from assets/content/worlds.json. */
    fun worlds(): List<WorldMeta> =
        cachedWorlds ?: loadList<WorldMeta>("content/worlds.json")
            .filter { isValid(ContentValidator.validateWorld(it)) }
            .also { cachedWorlds = it }

    /** Units of a world parsed from its world_{n}.json document. */
    fun units(worldId: String): List<UnitSpec> = worldContent(parseOrder(worldId)).units

    /** Lessons of a world ordered by [LessonSpec.order]. */
    fun lessons(worldId: String): List<LessonSpec> = worldContent(parseOrder(worldId)).lessons

    /** Scans every world for the lesson with [lessonId]. */
    fun lesson(lessonId: String): LessonSpec? =
        worlds().asSequence()
            .map { worldContent(it.order).lessons }
            .flatMap { it.asSequence() }
            .firstOrNull { it.id == lessonId }

    /** All stories from assets/content/stories/stories.json. */
    fun stories(): List<StorySpec> =
        cachedStories ?: loadList<StorySpec>("content/stories/stories.json")
            .filter { isValid(ContentValidator.validateStory(it)) }
            .also { cachedStories = it }

    fun story(storyId: String): StorySpec? = stories().firstOrNull { it.id == storyId }

    /** Merged vocabulary pack from assets/content/vocabulary/vocab.json. */
    fun vocabulary(): List<VocabularyWord> =
        cachedVocabulary ?: loadList<VocabularyWord>("content/vocabulary/vocab.json")
            .filter { isValid(ContentValidator.validateVocabulary(it)) }
            .also { cachedVocabulary = it }

    /** Achievement rules from assets/content/achievements.json. */
    fun achievements(): List<AchievementDef> =
        cachedAchievements ?: loadList<AchievementDef>("content/achievements.json")
            .filter { isValid(ContentValidator.validateAchievement(it)) }
            .also { cachedAchievements = it }

    /** Shop catalogue from assets/content/shop_items.json. */
    fun shopItems(): List<ShopItemDef> =
        cachedShopItems ?: loadList<ShopItemDef>("content/shop_items.json")
            .filter { isValid(ContentValidator.validateShopItem(it)) }
            .also { cachedShopItems = it }

    /** Daily challenge pool from assets/content/daily_challenges.json. */
    fun dailyChallenges(): List<DailyChallengeDef> =
        cachedChallenges ?: loadList<DailyChallengeDef>("content/daily_challenges.json")
            .filter { isValid(ContentValidator.validateDailyChallenge(it)) }
            .also { cachedChallenges = it }

    /** All lessons across every world. */
    fun allLessons(): List<LessonSpec> =
        worlds().flatMap { worldContent(it.order).lessons }

    /** Selectable avatars from assets/content/avatars.json. */
    fun avatars(): List<AvatarDef> =
        cachedAvatars ?: loadList<AvatarDef>("content/avatars.json")
            .also { cachedAvatars = it }

    /**
     * ADDITIVE (feature phase): lazily-built id -> (owning lesson, question)
     * index across every world. Used by revision/mistake screens to resolve
     * full [QuestionSpec]s from bare question ids. Built once and cached.
     */
    @Synchronized
    fun allQuestionsById(): Map<String, Pair<LessonSpec, QuestionSpec>> {
        cachedQuestionIndex?.let { return it }
        val index = HashMap<String, Pair<LessonSpec, QuestionSpec>>()
        worlds().forEach { world ->
            worldContent(world.order).lessons.forEach { lesson ->
                lesson.questions.forEach { question ->
                    if (question.id.isNotBlank() && !index.containsKey(question.id)) {
                        index[question.id] = lesson to question
                    }
                }
            }
        }
        cachedQuestionIndex = index
        return index
    }

    // ---- internals ----------------------------------------------------------

    private class WorldContent(val units: List<UnitSpec>, val lessons: List<LessonSpec>)

    @Synchronized
    private fun worldContent(order: Int): WorldContent =
        worldCache.getOrPut(order) {
            // Tolerate missing world files -> empty world.
            val raw = loadFile<WorldFile>(worldFilePath(order)) ?: WorldFile()
            val lessons = raw.lessons.filter { isValid(ContentValidator.validateLesson(it)) }
            WorldContent(raw.units.filter { it.id.isNotBlank() }, lessons.sortedBy { it.order })
        }

    @kotlinx.serialization.Serializable
    private data class WorldFile(
        val units: List<UnitSpec> = emptyList(),
        val lessons: List<LessonSpec> = emptyList(),
    )

    private fun worldFilePath(order: Int): String =
        "content/world_${order.toString().padStart(2, '0')}.json"

    private inline fun <reified T : Any> loadList(path: String): List<T> =
        try {
            val text = appContext.assets.open(path).bufferedReader().use { it.readText() }
            json.decodeFromString(text)
        } catch (t: Throwable) {
            FirebaseCrashlytics.getInstance().recordException(t)
            emptyList()
        }

    private inline fun <reified T : Any> loadFile(path: String): T? =
        try {
            val text = appContext.assets.open(path).bufferedReader().use { it.readText() }
            json.decodeFromString(text)
        } catch (t: Throwable) {
            FirebaseCrashlytics.getInstance().recordException(t)
            null
        }

    private fun isValid(result: com.ultrahacker.englishadventure.data.content.ValidationResult): Boolean {
        if (!result.isValid) {
            result.errors.forEach { FirebaseCrashlytics.getInstance().log("content: $it") }
            return false
        }
        return true
    }

    private fun parseOrder(worldId: String): Int =
        worldId.substringAfterLast('_').toIntOrNull() ?: 1
}


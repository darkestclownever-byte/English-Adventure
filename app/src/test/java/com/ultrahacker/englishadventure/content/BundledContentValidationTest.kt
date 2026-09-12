package com.ultrahacker.englishadventure.content

import com.ultrahacker.englishadventure.data.content.ContentValidator
import com.ultrahacker.englishadventure.data.model.AchievementDef
import com.ultrahacker.englishadventure.data.model.AvatarDef
import com.ultrahacker.englishadventure.data.model.DailyChallengeDef
import com.ultrahacker.englishadventure.data.model.LessonSpec
import com.ultrahacker.englishadventure.data.model.ShopItemDef
import com.ultrahacker.englishadventure.data.model.StorySpec
import com.ultrahacker.englishadventure.data.model.VocabularyWord
import com.ultrahacker.englishadventure.data.model.WorldMeta
import kotlinx.serialization.json.Json
import org.junit.Test
import java.io.File

/**
 * Guards the SHIPPED curriculum: parses every bundled asset exactly like
 * [com.ultrahacker.englishadventure.data.repo.ContentRepository] does and
 * fails with a full report if any entity would be silently dropped on device.
 */
class BundledContentValidationTest {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val contentDir = File("src/main/assets/content")

    private fun read(path: String): String =
        File(contentDir, path).readText()

    @Test
    fun `every bundled world and lesson passes validation`() {
        val worlds: List<WorldMeta> = json.decodeFromString(read("worlds.json"))
        check(worlds.isNotEmpty()) { "worlds.json parsed to zero worlds!" }

        val allErrors = mutableListOf<String>()
        for (order in worlds.map { it.order }) {
            val fileName = "world_${order.toString().padStart(2, '0')}.json"
            val file = File(contentDir, fileName)
            if (!file.exists()) {
                allErrors += "$fileName MISSING for world order $order"
                continue
            }
            // Same shape the repo parses: {"units":[...],"lessons":[...]}
            @kotlinx.serialization.Serializable
            data class WorldFile(
                val units: List<com.ultrahacker.englishadventure.data.model.UnitSpec> = emptyList(),
                val lessons: List<LessonSpec> = emptyList(),
            )

            val worldFile = try {
                json.decodeFromString<WorldFile>(file.readText())
            } catch (t: Throwable) {
                allErrors += "$fileName PARSE FAILED: ${t.message}"
                continue
            }
            check(worldFile.lessons.isNotEmpty()) {
                "$fileName contains ZERO lessons (parse or shape mismatch)"
            }
            for (lesson in worldFile.lessons) {
                val result = ContentValidator.validateLesson(lesson)
                allErrors += result.errors.map { "$fileName -> $it" }
            }
        }
        check(allErrors.isEmpty()) {
            "Bundled content has ${allErrors.size} problem(s):\n" +
                allErrors.take(60).joinToString("\n")
        }
    }

    @Test
    fun `stories achievements shop avatars challenges vocabulary parse and validate`() {
        val errors = mutableListOf<String>()

        val stories = runCatching {
            json.decodeFromString<List<StorySpec>>(read("stories/stories.json"))
        }.onFailure { errors += "stories.json PARSE FAILED: ${it.message}" }
            .getOrDefault(emptyList())
        check(stories.isNotEmpty()) { "stories.json contains zero stories" }

        val achievements = runCatching {
            json.decodeFromString<List<AchievementDef>>(read("achievements.json"))
        }.onFailure { errors += "achievements.json: ${it.message}" }.getOrDefault(emptyList())
        check(achievements.isNotEmpty()) { "achievements.json empty" }

        val shop = runCatching {
            json.decodeFromString<List<ShopItemDef>>(read("shop_items.json"))
        }.onFailure { errors += "shop_items.json: ${it.message}" }.getOrDefault(emptyList())
        check(shop.isNotEmpty()) { "shop_items.json empty" }

        val avatars = runCatching {
            json.decodeFromString<List<AvatarDef>>(read("avatars.json"))
        }.onFailure { errors += "avatars.json: ${it.message}" }.getOrDefault(emptyList())
        check(avatars.isNotEmpty()) { "avatars.json empty" }

        val challenges = runCatching {
            json.decodeFromString<List<DailyChallengeDef>>(read("daily_challenges.json"))
        }.onFailure { errors += "daily_challenges.json: ${it.message}" }.getOrDefault(emptyList())
        check(challenges.isNotEmpty()) { "daily_challenges.json empty" }

        val vocabFiles = File(contentDir, "vocabulary").listFiles { f -> f.extension == "json" }
            .orEmpty()
        check(vocabFiles.isNotEmpty()) { "vocabulary/ has no json files" }
        var vocabCount = 0
        for (f in vocabFiles) {
            val words = runCatching {
                json.decodeFromString<List<VocabularyWord>>(f.readText())
            }.onFailure { errors += "${f.name}: ${it.message}" }.getOrDefault(emptyList())
            vocabCount += words.size
        }
        check(vocabCount >= 150) { "vocabulary too small: $vocabCount words" }

        check(errors.isEmpty()) { "Asset problems:\n${errors.joinToString("\n")}" }
    }
}

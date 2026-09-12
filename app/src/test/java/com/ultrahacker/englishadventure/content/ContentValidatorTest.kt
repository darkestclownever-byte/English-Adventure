package com.ultrahacker.englishadventure.content

import com.ultrahacker.englishadventure.core.util.TriText
import com.ultrahacker.englishadventure.data.content.ContentValidator
import com.ultrahacker.englishadventure.data.model.AchievementDef
import com.ultrahacker.englishadventure.data.model.DailyChallengeDef
import com.ultrahacker.englishadventure.data.model.LessonKinds
import com.ultrahacker.englishadventure.data.model.LessonSpec
import com.ultrahacker.englishadventure.data.model.QuestionSpec
import com.ultrahacker.englishadventure.data.model.QuestionTypes
import com.ultrahacker.englishadventure.data.model.ShopItemDef
import com.ultrahacker.englishadventure.data.model.StorySpec
import com.ultrahacker.englishadventure.data.model.VocabularyWord
import com.ultrahacker.englishadventure.data.model.WorldMeta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Structural validation for bundled content (data/content/ContentValidator.kt).
 * Objects are constructed directly — no asset IO involved.
 */
class ContentValidatorTest {

    private fun mcq(
        id: String = "q_mcq_1",
        options: List<String> = listOf("apple", "banana", "cat"),
        answer: String = "apple",
        difficulty: Int = 2,
    ) = QuestionSpec(
        id = id,
        type = QuestionTypes.MCQ,
        difficulty = difficulty,
        topicId = "t_present_simple",
        prompt = TriText(en = "Which one is a fruit?"),
        options = options,
        answer = answer,
    )

    private fun validLesson() = LessonSpec(
        id = "l_present_1",
        worldId = "world_1",
        unitId = "unit_1",
        order = 1,
        kind = LessonKinds.LESSON,
        topicId = "t_present_simple",
        title = TriText(en = "Present Simple"),
        xpReward = 20,
        starRewardMax = 3,
        questions = listOf(mcq()),
    )

    private fun validWorld() = WorldMeta(
        id = "world_1",
        order = 1,
        title = TriText(en = "Grammar Grove"),
        colorHex = "#4FC3F7",
    )

    private fun validStory() = StorySpec(
        id = "story_pets",
        title = TriText(en = "My Pet Dog"),
        steps = listOf(
            com.ultrahacker.englishadventure.data.model.StoryStep(type = "line", ttsEnglish = "I have a dog."),
        ),
    )

    private fun validVocab() = VocabularyWord(id = "w_dog", word = "dog", difficulty = 1)

    private fun validAchievement() = AchievementDef(
        id = "ach_first_lesson",
        conditionType = "lessons_completed",
        threshold = 1,
        starsReward = 5,
    )

    private fun validShopItem() = ShopItemDef(
        id = "hint_pack_small",
        type = "hint_pack",
        priceStars = 10,
        grantQty = 3,
    )

    private fun validDailyChallenge() = DailyChallengeDef(
        id = "daily_answer_5",
        title = TriText(en = "Answer five questions"),
        target = 5,
        xpReward = 100,
        starReward = 3,
    )

    // ---- Happy path -----------------------------------------------------------------

    @Test
    fun `valid content bundle passes every validator`() {
        assertTrue(ContentValidator.validateWorld(validWorld()).isValid)
        assertTrue(ContentValidator.validateLesson(validLesson()).isValid)
        assertTrue(ContentValidator.validateStory(validStory()).isValid)
        assertTrue(ContentValidator.validateVocabulary(validVocab()).isValid)
        assertTrue(ContentValidator.validateAchievement(validAchievement()).isValid)
        assertTrue(ContentValidator.validateShopItem(validShopItem()).isValid)
        assertTrue(ContentValidator.validateDailyChallenge(validDailyChallenge()).isValid)
        assertTrue(ContentValidator.validateQuestion(mcq()).isValid)
    }

    @Test
    fun `valid boss lesson passes`() {
        val boss = LessonSpec(
            id = "boss_world_1",
            worldId = "world_1",
            unitId = "unit_1",
            order = 5,
            kind = LessonKinds.BOSS,
            topicId = "t_present_simple",
            title = TriText(en = "Grammar Guardian"),
        )
        assertTrue(ContentValidator.validateLesson(boss).isValid)
    }

    // ---- Duplicate ids ----------------------------------------------------------------

    @Test
    fun `duplicate ids are reported`() {
        val duplicates = ContentValidator.duplicateIds(listOf("a", "b", "a", "b", "c"))
        assertEquals(setOf("duplicate id 'a'", "duplicate id 'b'"), duplicates.toSet())
    }

    @Test
    fun `unique ids produce no duplicate errors`() {
        assertTrue(ContentValidator.duplicateIds(listOf("x", "y", "z")).isEmpty())
    }

    // ---- Question-level guards -----------------------------------------------------------

    @Test
    fun `MCQ answer outside its options is caught`() {
        val bad = mcq(answer = "spaceship")
        val result = ContentValidator.validateQuestion(bad)
        assertFalse(result.isValid)
        assertTrue(result.errors.any { it.contains("MCQ options must contain the answer") })
    }

    @Test
    fun `TRUE_FALSE answer must be true or false`() {
        val bad = QuestionSpec(
            id = "q_tf_bad",
            type = QuestionTypes.TRUE_FALSE,
            topicId = "t_to_be",
            answer = "maybe",
        )
        val result = ContentValidator.validateQuestion(bad)
        assertFalse(result.isValid)

        val good = bad.copy(answer = "TRUE") // case-insensitive accepted
        assertTrue(ContentValidator.validateQuestion(good).isValid)
    }

    @Test
    fun `ODD_ONE_OUT requires at least three options`() {
        val bad = QuestionSpec(
            id = "q_odd_bad",
            type = QuestionTypes.ODD_ONE_OUT,
            topicId = "t_animals",
            options = listOf("cat", "dog"),
            answer = "cat",
        )
        val result = ContentValidator.validateQuestion(bad)
        assertFalse(result.isValid)
        assertTrue(result.errors.any { it.contains("needs >=3 options") })
    }

    @Test
    fun `question difficulty must be 1 to 3`() {
        val result = ContentValidator.validateQuestion(mcq(difficulty = 4))
        assertFalse(result.isValid)
        assertTrue(result.errors.any { it.contains("difficulty must be 1..3") })
    }

    @Test
    fun `blank question answer is caught`() {
        val bad = mcq(answer = "")
        assertFalse(ContentValidator.validateQuestion(bad).isValid)
    }

    // ---- Lesson-level guards ----------------------------------------------------------------

    @Test
    fun `blank TriText en title is caught`() {
        val lesson = LessonSpec(
            id = "l_no_title",
            worldId = "world_1",
            unitId = "unit_1",
            order = 1,
            topicId = "t_present_simple",
            title = TriText(), // en missing entirely
        )
        val result = ContentValidator.validateLesson(lesson)
        assertFalse(result.isValid)
        assertTrue(result.errors.any { it.contains("TriText.en must not be blank") })
    }

    @Test
    fun `unknown lesson kind is caught`() {
        val lesson = validLesson().copy(kind = "stealth")
        val result = ContentValidator.validateLesson(lesson)
        assertFalse(result.isValid)
        assertTrue(result.errors.any { it.contains("unknown kind 'stealth'") })
    }

    @Test
    fun `lesson xpReward out of range is caught`() {
        val greedy = validLesson().copy(xpReward = 501)
        assertFalse(ContentValidator.validateLesson(greedy).isValid)
    }

    @Test
    fun `lesson starRewardMax above five is caught`() {
        val result = ContentValidator.validateLesson(validLesson().copy(starRewardMax = 6))
        assertFalse(result.isValid)
    }

    // ---- Other validators ----------------------------------------------------------------------

    @Test
    fun `world with malformed colorHex is caught`() {
        val world = validWorld().copy(colorHex = "blue")
        val result = ContentValidator.validateWorld(world)
        assertFalse(result.isValid)
        assertTrue(result.errors.any { it.contains("bad colorHex") })
    }

    @Test
    fun `story with zero steps is caught`() {
        val empty = validStory().copy(steps = emptyList())
        assertFalse(ContentValidator.validateStory(empty).isValid)
    }

    @Test
    fun `shop item with unknown type or absurd price is caught`() {
        val wrongType = ContentValidator.validateShopItem(validShopItem().copy(type = "car"))
        assertFalse(wrongType.isValid)

        val tooPricey = ContentValidator.validateShopItem(validShopItem().copy(priceStars = 10_001))
        assertFalse(tooPricey.isValid)
    }

    @Test
    fun `achievement with unknown conditionType or zero threshold is caught`() {
        val badCondition = ContentValidator.validateAchievement(
            validAchievement().copy(conditionType = "world_domination"),
        )
        assertFalse(badCondition.isValid)

        val freeStars = ContentValidator.validateAchievement(validAchievement().copy(threshold = 0))
        assertFalse(freeStars.isValid)
    }

    @Test
    fun `daily challenge with target below one is caught`() {
        val result = ContentValidator.validateDailyChallenge(
            validDailyChallenge().copy(target = 0),
        )
        assertFalse(result.isValid)
    }

    @Test
    fun `daily challenge with blank en title is caught`() {
        val result = ContentValidator.validateDailyChallenge(
            validDailyChallenge().copy(title = TriText()),
        )
        assertFalse(result.isValid)
    }
}

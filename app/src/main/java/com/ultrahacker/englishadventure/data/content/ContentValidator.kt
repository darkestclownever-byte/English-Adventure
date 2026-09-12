package com.ultrahacker.englishadventure.data.content

import com.ultrahacker.englishadventure.core.util.TriText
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

/** Aggregated validation outcome; each entry names the offending item id. */
data class ValidationResult(val errors: List<String>) {
    val isValid: Boolean get() = errors.isEmpty()
}

/**
 * Pure structural validation for bundled content. Invalid entries are logged
 * and skipped by ContentRepository — never crash the app.
 */
object ContentValidator {

    private val VALID_QUESTION_TYPES = setOf(
        QuestionTypes.MCQ,
        QuestionTypes.FILL_BLANK,
        QuestionTypes.TRUE_FALSE,
        QuestionTypes.REARRANGE,
        QuestionTypes.LISTENING,
        QuestionTypes.SPELLING,
        QuestionTypes.ODD_ONE_OUT,
        QuestionTypes.MATCHING,
    )

    private val VALID_LESSON_KINDS = setOf(LessonKinds.LESSON, LessonKinds.BOSS)

    private val VALID_CONDITION_TYPES = setOf(
        "lessons_completed",
        "streak_days",
        "xp_total",
        "perfect_tests",
        "games_played",
        "stories_completed",
        "vocab_learned",
    )

    private val VALID_ITEM_TYPES = setOf("hint_pack", "avatar", "pet")

    fun validateWorld(world: WorldMeta): ValidationResult = build {
        requireId(world.id)
        check(world.order >= 1, "${world.id}: order must be >= 1")
        checkEn(world.id, world.title)
        check(world.colorHex.matches(COLOR_HEX_REGEX), "${world.id}: bad colorHex")
    }

    fun validateLesson(lesson: LessonSpec): ValidationResult = build {
        requireId(lesson.id)
        check(lesson.kind in VALID_LESSON_KINDS, "${lesson.id}: unknown kind '${lesson.kind}'")
        check(lesson.worldId.isNotBlank(), "${lesson.id}: blank worldId")
        check(lesson.unitId.isNotBlank(), "${lesson.id}: blank unitId")
        check(lesson.order >= 1, "${lesson.id}: order must be >= 1")
        check(lesson.topicId.isNotBlank(), "${lesson.id}: blank topicId")
        checkEn(lesson.id, lesson.title)
        check(lesson.xpReward in 0..500, "${lesson.id}: xpReward out of range")
        check(lesson.starRewardMax in 0..5, "${lesson.id}: starRewardMax out of range")
        lesson.questions.forEach { errors.addAll(validateQuestion(it).errors) }
    }

    fun validateQuestion(question: QuestionSpec): ValidationResult = build {
        requireId(question.id)
        check(question.type in VALID_QUESTION_TYPES, "${question.id}: unknown type '${question.type}'")
        check(question.topicId.isNotBlank(), "${question.id}: blank topicId")
        check(question.difficulty in 1..3, "${question.id}: difficulty must be 1..3")
        check(question.answer.isNotBlank(), "${question.id}: empty answer")
        when (question.type) {
            QuestionTypes.TRUE_FALSE ->
                check(
                    question.answer.equals("true", true) || question.answer.equals("false", true),
                    "${question.id}: TRUE_FALSE answer must be true/false",
                )
            QuestionTypes.MCQ -> check(
                question.options.contains(question.answer),
                "${question.id}: MCQ options must contain the answer",
            )
            QuestionTypes.ODD_ONE_OUT ->
                check(question.options.size >= 3, "${question.id}: ODD_ONE_OUT needs >=3 options")
            else -> Unit
        }
    }

    fun validateStory(story: StorySpec): ValidationResult = build {
        requireId(story.id)
        checkEn(story.id, story.title)
        check(story.steps.isNotEmpty(), "${story.id}: story has no steps")
    }

    fun validateVocabulary(word: VocabularyWord): ValidationResult = build {
        requireId(word.id)
        check(word.word.isNotBlank(), "${word.id}: blank word")
        check(word.difficulty in 1..3, "${word.id}: difficulty must be 1..3")
    }

    fun validateAchievement(def: AchievementDef): ValidationResult = build {
        requireId(def.id)
        check(def.conditionType in VALID_CONDITION_TYPES, "${def.id}: unknown conditionType")
        check(def.threshold > 0, "${def.id}: threshold must be > 0")
        check(def.starsReward in 0..100, "${def.id}: starsReward out of range")
    }

    fun validateShopItem(def: ShopItemDef): ValidationResult = build {
        requireId(def.id)
        check(def.type in VALID_ITEM_TYPES, "${def.id}: unknown type '${def.type}'")
        check(def.priceStars in 0..10_000, "${def.id}: priceStars out of range")
        check(def.grantQty >= 1, "${def.id}: grantQty must be >= 1")
    }

    fun validateDailyChallenge(def: DailyChallengeDef): ValidationResult = build {
        requireId(def.id)
        checkEn(def.id, def.title)
        check(def.target >= 1, "${def.id}: target must be >= 1")
        check(def.xpReward in 0..1_000, "${def.id}: xpReward out of range")
        check(def.starReward in 0..50, "${def.id}: starReward out of range")
    }

    /** Duplicate-id helper usable across any id list. */
    fun duplicateIds(ids: Collection<String>): List<String> =
        ids.groupingBy { it }.eachCount().filterValues { it > 1 }.keys.map { "duplicate id '$it'" }

    // ---- tiny builder helpers ----------------------------------------------
    private class Builder {
        val errors = mutableListOf<String>()

        fun add(error: String) {
            errors.add(error)
        }

        fun requireId(id: String) {
            if (id.isBlank()) errors.add("blank id")
        }

        fun check(condition: Boolean, message: String) {
            if (!condition) errors.add(message)
        }

        fun checkEn(ownerId: String, tri: TriText) {
            if (tri.en.isBlank()) errors.add("$ownerId: TriText.en must not be blank")
        }

        fun done(): ValidationResult = ValidationResult(errors.toList())
    }

    private inline fun build(block: Builder.() -> Unit): ValidationResult {
        val builder = Builder()
        builder.block()
        return builder.done()
    }

    private val COLOR_HEX_REGEX = Regex("^#[0-9A-Fa-f]{6}$")
}

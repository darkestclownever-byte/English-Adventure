package com.ultrahacker.englishadventure.data.model

import com.ultrahacker.englishadventure.core.util.TriText
import kotlinx.serialization.Serializable

/** Canonical question type identifiers for [QuestionSpec.type]. */
object QuestionTypes {
    const val MCQ = "MCQ"
    const val FILL_BLANK = "FILL_BLANK"
    const val TRUE_FALSE = "TRUE_FALSE"
    const val REARRANGE = "REARRANGE"
    const val LISTENING = "LISTENING"
    const val SPELLING = "SPELLING"
    const val ODD_ONE_OUT = "ODD_ONE_OUT"
    const val MATCHING = "MATCHING"
}

/** Lesson/boss discriminators for [LessonSpec.kind]. */
object LessonKinds {
    const val LESSON = "lesson"
    const val BOSS = "boss"
}

/** A themed world on the adventure map. */
@Serializable
data class WorldMeta(
    val id: String,
    /** 1-based display/lock ordering; world 1 is always unlocked. */
    val order: Int,
    val title: TriText = TriText(),
    val emoji: String = "",
    val colorHex: String = "#4FC3F7",
)

/** Grouping of lessons inside a world. */
@Serializable
data class UnitSpec(
    val id: String,
    val title: TriText = TriText(),
    val lessonIds: List<String> = emptyList(),
)

/** A fully self-contained playable level (lesson or boss). */
@Serializable
data class LessonSpec(
    val id: String,
    val worldId: String,
    val unitId: String,
    /** 1-based ordering inside its world; drives unlock gating. */
    val order: Int,
    /** One of [LessonKinds]: lesson | boss. */
    val kind: String = LessonKinds.LESSON,
    val topicId: String,
    val title: TriText = TriText(),
    val objective: TriText = TriText(),
    val explanations: List<ExplanationBlock> = emptyList(),
    val examples: List<ExampleLine> = emptyList(),
    val questions: List<QuestionSpec> = emptyList(),
    /** Escalating hints; tier 0 is the gentlest. */
    val hintTiers: List<TriText> = emptyList(),
    val xpReward: Int = 20,
    val starRewardMax: Int = 3,
)

/** A teach block shown before the questions. */
@Serializable
data class ExplanationBlock(
    val title: TriText = TriText(),
    val body: TriText = TriText(),
)

/** One bilingual example sentence. */
@Serializable
data class ExampleLine(
    val english: String,
    val hindi: String = "",
    val hinglish: String = "",
)

/** A single answerable question inside a lesson/story. */
@Serializable
data class QuestionSpec(
    val id: String,
    /**
     * One of [QuestionTypes]: MCQ, FILL_BLANK, TRUE_FALSE, REARRANGE, LISTENING,
     * SPELLING, ODD_ONE_OUT, MATCHING.
     */
    val type: String,
    val difficulty: Int = 1,
    val topicId: String,
    val prompt: TriText = TriText(),
    /** English text spoken via TTS for LISTENING questions. */
    val ttsPromptEnglish: String = "",
    /** Option texts for MCQ / ODD_ONE_OUT. */
    val options: List<String> = emptyList(),
    /**
     * Canonical correct answer text. TRUE_FALSE uses "true"/"false",
     * REARRANGE a space-joined sentence, MATCHING comma-joined "a=b,c=d".
     */
    val answer: String = "",
    /** Left/right pairs for MATCHING questions. */
    val pairs: List<PairSpec> = emptyList(),
    /** Scrambled word bank for REARRANGE questions. */
    val scrambledWords: List<String> = emptyList(),
    val explanation: TriText = TriText(),
    val hint: TriText = TriText(),
)

/** Left/right pair for MATCHING questions. */
@Serializable
data class PairSpec(
    val left: String,
    val right: String,
)

/** Selectable avatar definition (assets avatars.json). */
@Serializable
data class AvatarDef(
    val id: String,
    val emoji: String,
    val name: TriText = TriText(),
)

/** Purchasable shop item (assets shop_items.json). */
@Serializable
data class ShopItemDef(
    val id: String,
    val name: TriText = TriText(),
    val emoji: String = "",
    /** One of hint_pack | avatar | pet. */
    val type: String,
    val priceStars: Int,
    val grantQty: Int = 1,
)

/** Achievement rule (assets achievements.json). */
@Serializable
data class AchievementDef(
    val id: String,
    val title: TriText = TriText(),
    val description: TriText = TriText(),
    val emoji: String = "",
    /**
     * One of lessons_completed, streak_days, xp_total, perfect_tests,
     * games_played, stories_completed, vocab_learned.
     */
    val conditionType: String,
    val threshold: Int,
    val starsReward: Int = 5,
)

/** Vocabulary entry loaded from the bundled vocabulary asset packs. */
@Serializable
data class VocabularyWord(
    val id: String,
    val word: String,
    val meaningHi: String = "",
    val meaningHinglish: String = "",
    val exampleSentence: String = "",
    val category: String = "general",
    val difficulty: Int = 1,
    val emoji: String = "",
    val synonyms: List<String> = emptyList(),
    val antonyms: List<String> = emptyList(),
)

/** Interactive bilingual story loaded from the bundled stories assets. */
@Serializable
data class StorySpec(
    val id: String,
    val title: TriText = TriText(),
    val emoji: String = "",
    val steps: List<StoryStep> = emptyList(),
)

/** One step of a story: narration line or embedded question. */
@Serializable
data class StoryStep(
    /** One of line | question. */
    val type: String,
    val text: TriText = TriText(),
    val ttsEnglish: String = "",
    val vocabNotes: List<VocabNote> = emptyList(),
    val question: QuestionSpec? = null,
)

/** Inline vocabulary note inside a story step. */
@Serializable
data class VocabNote(
    val word: String,
    val meaningHi: String = "",
    val meaningHinglish: String = "",
)

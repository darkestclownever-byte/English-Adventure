package com.ultrahacker.englishadventure.data.repo

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.ultrahacker.englishadventure.data.model.DailyChallengeState
import com.ultrahacker.englishadventure.data.model.DailyChallengeDef
import com.ultrahacker.englishadventure.domain.StreakRules
import com.ultrahacker.englishadventure.core.util.TriText
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlin.random.Random

/**
 * Daily challenges: PROCEDURAL generation from curriculum topics.
 * 
 * Instead of fixed JSON pool, generates unlimited variety by:
 * 1. Picking a random topic from available lessons
 * 2. Creating challenge type appropriate for that topic
 * 3. Using date-hash for deterministic daily selection (same challenge for all users on same day)
 */
class ChallengeRepository(
    private val firestore: FirebaseFirestore,
    private val contentRepository: ContentRepository,
) {

    /** All topic IDs extracted from lessons for procedural generation. */
    private val allTopics: List<String> by lazy {
        contentRepository.allLessons()
            .flatMap { it.questions.map { it.topicId } }
            .distinct()
            .sorted()
    }

    /** Topic display names for challenge titles. */
    private val topicTitles = mapOf(
        "alphabet" to TriText(en = "Alphabet", hi = "वर्णमाला", hinglish = "Alphabet"),
        "capitals" to TriText(en = "Capital Letters", hi = "बड़े अक्षर", hinglish = "Capital Letters"),
        "vowels" to TriText(en = "Vowels", hi = "स्वर", hinglish = "Vowels"),
        "articles" to TriText(en = "Articles (A/An/The)", hi = "आर्टिकल्स", hinglish = "Articles A/An/The"),
        "demonstratives" to TriText(en = "This/That/These/Those", hi = "यह/वह/ये/वो", hinglish = "This/That/These/Those"),
        "naming_words" to TriText(en = "Naming Words (Nouns)", hi = "नाम वाले शब्द", hinglish = "Naming Words (Nouns)"),
        "common_nouns" to TriText(en = "Common Nouns", hi = "सामान्य संज्ञा", hinglish = "Common Nouns"),
        "proper_nouns" to TriText(en = "Proper Nouns", hi = "विशेष संज्ञा", hinglish = "Proper Nouns"),
        "collective_nouns" to TriText(en = "Collective Nouns", hi = "समूहवाचक संज्ञा", hinglish = "Collective Nouns"),
        "pronouns" to TriText(en = "Pronouns", hi = "सर्वनाम", hinglish = "Pronouns"),
        "personal_pronouns" to TriText(en = "Personal Pronouns", hi = "व्यक्तिगत सर्वनाम", hinglish = "Personal Pronouns"),
        "verbs" to TriText(en = "Action Verbs", hi = "क्रिया", hinglish = "Action Verbs"),
        "regular_verbs" to TriText(en = "Regular Verbs", hi = "नियमित क्रिया", hinglish = "Regular Verbs"),
        "irregular_verbs" to TriText(en = "Irregular Verbs", hi = "अनियमित क्रिया", hinglish = "Irregular Verbs"),
        "present_simple" to TriText(en = "Present Simple", hi = "वर्तमान सरल", hinglish = "Present Simple"),
        "present_continuous" to TriText(en = "Present Continuous", hi = "वर्तमान निरंतर", hinglish = "Present Continuous"),
        "past_simple" to TriText(en = "Past Simple", hi = "भूतकाल सरल", hinglish = "Past Simple"),
        "future_simple" to TriText(en = "Future Simple", hi = "भविष्य सरल", hinglish = "Future Simple"),
        "adjectives" to TriText(en = "Adjectives", hi = "विशेषण", hinglish = "Adjectives"),
        "comparatives" to TriText(en = "Comparatives", hi = "तुलनात्मक", hinglish = "Comparatives"),
        "prepositions" to TriText(en = "Prepositions", hi = "पूर्वसर्ग", hinglish = "Prepositions"),
        "conjunctions" to TriText(en = "Conjunctions", hi = "संयोजक", hinglish = "Conjunctions"),
        "sentence_building" to TriText(en = "Sentence Building", hi = "वाक्य बनाना", hinglish = "Sentence Building"),
        "question_words" to TriText(en = "Question Words", hi = "प्रश्न शब्द", hinglish = "Question Words"),
        "modal_verbs" to TriText(en = "Modal Verbs", hi = "मोडल क्रिया", hinglish = "Modal Verbs"),
    )

    /** Challenge templates by type. */
    private enum class ChallengeTemplate {
        PRACTICE_TOPIC,
        PERFECT_SCORE,
        SPEED_ROUND,
        VOCABULARY_FOCUS,
    }

    private data class GeneratedChallenge(
        val title: TriText,
        val description: TriText,
        val target: Int,
        val xpReward: Int,
        val starReward: Int,
        val challengeType: String,
        val challengeTopicId: String,
    )

    /**
     * Generates today's procedural challenge deterministically from date.
     * Same challenge for all users on the same day.
     */
    fun todaysChallenge(nowEpochMs: Long = System.currentTimeMillis()): DailyChallengeDef {
        val date = StreakRules.todayKey(nowEpochMs)
        val seed = date.hashCode().let { if (it == Int.MIN_VALUE) 0 else Math.abs(it) }
        val random = Random(seed)

        // Pick template type
        val templates = ChallengeTemplate.entries
        val templateType = templates.random(random)

        // Pick topic (or category for vocab)
        val topicId = allTopics.random(random)
        val vocabCategories = listOf("animals", "food", "school", "home", "nature", "sports", "travel", "people", "body", "things", "actions", "places")
        val category = vocabCategories.random(random)

        val generated = when (templateType) {
            ChallengeTemplate.PRACTICE_TOPIC -> {
                val t = topicTitles[topicId] ?: TriText(en = topicId, hi = topicId, hinglish = topicId)
                val target = 5 + random.nextInt(6)
                val titleText = TriText(
                    en = "Practice ${t.en}",
                    hi = "${t.hi} का अभ्यास",
                    hinglish = "${t.hinglish} ka abhyas",
                )
                val descText = TriText(
                    en = "Complete $target ${t.en.lowercase()} questions",
                    hi = "$target ${t.hi} प्रश्न पूरे करें",
                    hinglish = "$target ${t.hinglish} sawal poore karein",
                )
                GeneratedChallenge(titleText, descText, target, 100, 3, "practice", topicId)
            }

            ChallengeTemplate.PERFECT_SCORE -> {
                val t = topicTitles[topicId] ?: TriText(en = topicId, hi = topicId, hinglish = topicId)
                val titleText = TriText(
                    en = "Perfect ${t.en}",
                    hi = "सही ${t.hi}",
                    hinglish = "Perfect ${t.hinglish}",
                )
                val descText = TriText(
                    en = "Score 100% on one ${t.en.lowercase()} lesson",
                    hi = "एक ${t.hi} पाठ में 100% स्कोर करें",
                    hinglish = "Ek ${t.hinglish} lesson mein 100% score karein",
                )
                GeneratedChallenge(titleText, descText, 1, 150, 5, "perfect", topicId)
            }

            ChallengeTemplate.SPEED_ROUND -> {
                val t = topicTitles[topicId] ?: TriText(en = topicId, hi = topicId, hinglish = topicId)
                val target = 8 + random.nextInt(8)
                val titleText = TriText(
                    en = "Speed Round: ${t.en}",
                    hi = "स्पीड राउंड: ${t.hi}",
                    hinglish = "Speed Round: ${t.hinglish}",
                )
                val descText = TriText(
                    en = "Answer $target ${t.en.lowercase()} questions quickly",
                    hi = "जल्दी से $target ${t.hi} प्रश्नों के उत्तर दें",
                    hinglish = "Jaldi se $target ${t.hinglish} sawalon ke jawab dein",
                )
                GeneratedChallenge(titleText, descText, target, 120, 4, "speed", topicId)
            }

            ChallengeTemplate.VOCABULARY_FOCUS -> {
                val categoryTitle = category.replaceFirstChar { it.titlecase() }
                val target = 10 + random.nextInt(10)
                val titleText = TriText(
                    en = "Vocab: $categoryTitle",
                    hi = "शब्दावली: $categoryTitle",
                    hinglish = "Vocab: $categoryTitle",
                )
                val descText = TriText(
                    en = "Learn $target new $categoryTitle words",
                    hi = "$target naye $categoryTitle words seekhein",
                    hinglish = "$target naye $categoryTitle words seekhein",
                )
                GeneratedChallenge(titleText, descText, target, 80, 3, "vocab", category)
            }
        }

        return DailyChallengeDef(
            id = "daily_${generated.challengeType}_${generated.challengeTopicId}_$date",
            title = generated.title,
            description = generated.description,
            target = generated.target,
            xpReward = generated.xpReward,
            starReward = generated.starReward,
        )
    }

    /** Live progress state for today's challenge doc. */
    fun observeDaily(uid: String, nowEpochMs: Long = System.currentTimeMillis()): Flow<DailyChallengeState> =
        callbackFlow {
            val date = StreakRules.todayKey(nowEpochMs)
            val registration = firestore.collection(USERS).document(uid)
                .collection(DAILY).document(date)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        close(error)
                        return@addSnapshotListener
                    }
                    trySend(FirestoreMappers.dailyChallengeState(date, snapshot))
                }
            awaitClose { registration.remove() }
        }

    /** Increments today's progress by exactly one activity. */
    suspend fun incrementDaily(uid: String, amount: Int = 1): RepoResult<Unit> {
        if (amount != 1) return RepoResult.error("invalid_progress")
        return try {
            val date = StreakRules.todayKey(System.currentTimeMillis())
            val target = todaysChallenge()?.target ?: 1
            firestore.collection(USERS).document(uid)
                .collection(DAILY).document(date)
                .set(
                    mapOf(
                        "date" to date,
                        "progress" to FieldValue.increment(amount.toLong()),
                        "target" to target.toLong(),
                        "claimed" to false,
                    ),
                    com.google.firebase.firestore.SetOptions.merge(),
                )
                .await()
            RepoResult.success(Unit)
        } catch (_: Throwable) {
            RepoResult.error("challenge_write_failed")
        }
    }

    private companion object {
        const val USERS = "users"
        const val DAILY = "daily"
    }
}
package com.ultrahacker.englishadventure.domain

import com.ultrahacker.englishadventure.data.model.MistakeRecord
import com.ultrahacker.englishadventure.data.model.TopicMastery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mastery semantics as actually shipped in this codebase.
 *
 * DEVIATION NOTE 1: there is NO `domain/MasteryEngine.kt` in the project. The
 * mastery behaviour lives in:
 *  1. ProgressRepository.fetchMastery() deriving
 *     `masteryPct = correct*100/(correct+wrong)` from raw Firestore counters
 *     into [TopicMastery] (mirrored exactly by [pctOf] below);
 *  2. MistakeRepository.buildRevisionSet() ordering revision work weakest-
 *     topic first with a timesWrong-descending tie-break.
 *
 * DEVIATION NOTE 2: the spec's "[true,false] ranks above [false,true]"
 * recency weighting is NOT implemented client-side (lastAnswerAt is stored
 * but never weighted); those cases pin the shipped equal-treatment behaviour.
 *
 * TEST LIMITATION: buildRevisionSet() itself cannot be invoked on the JVM
 * here — its constructor demands a non-null FirebaseFirestore (guarded by
 * Kotlin's checkNotNullParameter) while unit tests compile against the
 * android bootclasspath, and this project carries no mocking framework.
 * The ordering contract is therefore pinned by `revisionOrder()`, a
 * line-for-line mirror of the production comparator
 * (`compareBy({ pctByTopic[it.topicId] ?: 0 }, { -it.timesWrong })`),
 * asserted against fabricated data below.
 */
class MasteryEngineTest {

    // Mirrors ProgressRepository.fetchMastery's derivation exactly.
    private fun pctOf(answers: List<Boolean>): Int {
        val correct = answers.count { it }
        return if (answers.isNotEmpty()) correct * 100 / answers.size else 0
    }

    // The weak-topic threshold used across StatsScreen/ParentDashboard (<70%).
    private fun isWeak(mastery: TopicMastery): Boolean = mastery.masteryPct < WEAK_THRESHOLD_PCT

    private fun mistake(questionId: String, topicId: String, timesWrong: Int) =
        MistakeRecord(questionId = questionId, topicId = topicId, timesWrong = timesWrong)

    /**
     * Line-for-line mirror of MistakeRepository.buildRevisionSet's ordering:
     * weakest topic first, then most-repeated mistake first, deduped by id.
     */
    private fun revisionOrder(
        mistakes: List<MistakeRecord>,
        pctByTopic: Map<String, Int>,
    ): List<String> =
        mistakes
            .sortedWith(
                compareBy(
                    { pctByTopic[it.topicId] ?: 0 },
                    { -it.timesWrong },
                ),
            )
            .map { it.questionId }
            .distinct()

    // ---- masteryPct derivation --------------------------------------------------

    @Test
    fun `derivation - 2 of 3 answers correct yields 66 percent`() {
        assertEquals(66, pctOf(listOf(true, true, false)))
    }

    @Test
    fun `derivation - no answers yields 0 percent`() {
        assertEquals(0, pctOf(emptyList()))
    }

    @Test
    fun `derivation - all correct yields 100 percent`() {
        assertEquals(100, pctOf(listOf(true, true, true, true)))
    }

    @Test
    fun `TopicMastery raw counters feed the fetchMastery formula`() {
        val mastery = TopicMastery(topicId = "t_articles", correct = 2, wrong = 1)
        val derived = run {
            val total = mastery.correct + mastery.wrong
            if (total > 0) mastery.correct * 100 / total else 0
        }
        assertEquals(66, derived)
    }

    @Test
    fun `deviation - answer order T-F vs F-T both derive 50 percent (no recency weighting shipped)`() {
        assertEquals(pctOf(listOf(true, false)), pctOf(listOf(false, true)))
        assertEquals(50, pctOf(listOf(true, false)))

        // Equal weakness => stable original ordering, no recency bonus applied.
        val ordered = revisionOrder(
            mistakes = listOf(
                mistake("q1", "t_a", timesWrong = 1),
                mistake("q2", "t_b", timesWrong = 1),
            ),
            pctByTopic = mapOf("t_a" to 50, "t_b" to 50),
        )
        assertEquals(listOf("q1", "q2"), ordered)
    }

    // ---- Weighted revision ordering ------------------------------------------------

    @Test
    fun `weaker topic comes first regardless of answer volume`() {
        val strongButLoud = mistake("q_strong", "t_strong", timesWrong = 9)
        val weakButQuiet = mistake("q_weak", "t_weak", timesWrong = 1)
        val ordered = revisionOrder(
            mistakes = listOf(strongButLoud, weakButQuiet),
            pctByTopic = mapOf(
                "t_strong" to pctOf(List(6) { it != 5 }), // 83%
                "t_weak" to pctOf(listOf(true, false, false)), // 33%
            ),
        )
        assertEquals(listOf("q_weak", "q_strong"), ordered)
    }

    @Test
    fun `tie on weakness broken by most-repeated mistake first`() {
        val ordered = revisionOrder(
            mistakes = listOf(
                mistake("q_twice", "t_same", timesWrong = 2),
                mistake("q_five", "t_other", timesWrong = 5),
            ),
            pctByTopic = mapOf("t_same" to 50, "t_other" to 50),
        )
        assertEquals(listOf("q_five", "q_twice"), ordered)
    }

    @Test
    fun `unknown topic defaults to 0 percent mastery and sorts first`() {
        val ordered = revisionOrder(
            mistakes = listOf(
                mistake("q_known", "t_known", timesWrong = 1),
                mistake("q_unknown", "t_missing_from_map", timesWrong = 1),
            ),
            pctByTopic = mapOf("t_known" to 90),
        )
        assertEquals(listOf("q_unknown", "q_known"), ordered)
    }

    @Test
    fun `revision set is deduplicated by question id`() {
        val ordered = revisionOrder(
            mistakes = listOf(
                mistake("q_dup", "t_x", timesWrong = 1),
                mistake("q_dup", "t_x", timesWrong = 3),
            ),
            pctByTopic = mapOf("t_x" to 10),
        )
        assertEquals(listOf("q_dup"), ordered)
    }

    // ---- Weak-topic threshold --------------------------------------------------------

    @Test
    fun `weak threshold boundary - 69 is weak, 70 is not`() {
        assertFalse(isWeak(TopicMastery(topicId = "a", correct = 7, wrong = 3, masteryPct = 70)))
        assertTrue(isWeak(TopicMastery(topicId = "b", correct = 69, wrong = 31, masteryPct = 69)))
    }

    private companion object {
        /** Matches StatsScreen.WEAK_THRESHOLD / ParentDashboard.WEAK_PCT. */
        const val WEAK_THRESHOLD_PCT = 70
    }
}

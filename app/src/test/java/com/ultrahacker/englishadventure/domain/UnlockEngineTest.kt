package com.ultrahacker.englishadventure.domain

import com.ultrahacker.englishadventure.core.util.TriText
import com.ultrahacker.englishadventure.data.model.LessonSpec
import com.ultrahacker.englishadventure.data.model.LevelProgress
import com.ultrahacker.englishadventure.data.model.WorldMeta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Level-chain gating and world-percentage gating for domain/UnlockEngine.kt.
 */
class UnlockEngineTest {

    private fun lesson(id: String, order: Int, worldId: String = "world_1") =
        LessonSpec(
            id = id,
            worldId = worldId,
            unitId = "unit_$worldId",
            order = order,
            topicId = "topic_tenses",
        )

    private val world1Lessons = listOf(
        lesson("w1_l1", 1),
        lesson("w1_l2", 2),
        lesson("w1_l3", 3),
    )

    private val worlds = listOf(
        WorldMeta(id = "world_1", order = 1, title = TriText(en = "Grammar Grove")),
        WorldMeta(id = "world_2", order = 2, title = TriText(en = "Vocab Valley")),
    )

    private fun progressRow(levelId: String, starred: Boolean) =
        LevelProgress(
            levelId = levelId,
            stars = if (starred) 1 else 0,
            bestScorePct = 60,
            attempts = 1,
            completedAt = 0L,
        )

    // ---- Level chain gating -----------------------------------------------------

    @Test
    fun `first level of a world is always playable`() {
        assertTrue(UnlockEngine.isLevelUnlocked(1, emptySet(), world1Lessons))
    }

    @Test
    fun `second level locked until the previous level is completed`() {
        assertFalse(UnlockEngine.isLevelUnlocked(2, emptySet(), world1Lessons))
        assertTrue(
            UnlockEngine.isLevelUnlocked(2, completedLevels = setOf("w1_l1"), lessonsInWorld = world1Lessons),
        )
    }

    @Test
    fun `chain requires each immediate predecessor`() {
        // Completing l1 does NOT open l3.
        assertFalse(
            UnlockEngine.isLevelUnlocked(3, completedLevels = setOf("w1_l1"), lessonsInWorld = world1Lessons),
        )
        assertTrue(
            UnlockEngine.isLevelUnlocked(3, completedLevels = setOf("w1_l1", "w1_l2"), lessonsInWorld = world1Lessons),
        )
    }

    @Test
    fun `unsorted lesson lists are ordered internally`() {
        val shuffled = world1Lessons.shuffled()
        assertFalse(UnlockEngine.isLevelUnlocked(2, emptySet(), shuffled))
        assertTrue(UnlockEngine.isLevelUnlocked(2, setOf("w1_l1"), shuffled))
    }

    @Test
    fun `unknown order value is gated behind everything that precedes it`() {
        assertFalse(UnlockEngine.isLevelUnlocked(99, emptySet(), world1Lessons))
        assertTrue(
            UnlockEngine.isLevelUnlocked(
                99,
                completedLevels = setOf("w1_l1", "w1_l2", "w1_l3"),
                lessonsInWorld = world1Lessons,
            ),
        )
    }

    @Test
    fun `empty world unlocks nothing`() {
        assertFalse(UnlockEngine.isLevelUnlocked(1, emptySet(), emptyList()))
    }

    // ---- World percentage gating --------------------------------------------------

    @Test
    fun `lowest-ordered world is always unlocked`() {
        assertTrue(UnlockEngine.isWorldUnlocked(1, worlds, emptyMap()))
    }

    @Test
    fun `next world locked while previous world has no starred levels`() {
        assertFalse(UnlockEngine.isWorldUnlocked(2, worlds, emptyMap()))
        val rows = (1..3).map { progressRow("w1_l$it", starred = false) }
        assertFalse(
            UnlockEngine.isWorldUnlocked(2, worlds, mapOf("world_1" to rows)),
        )
    }

    @Test
    fun `boundary - 59 percent of the previous world is NOT enough`() {
        // 59 of 100 recorded levels starred: 59 * 100 = 5900 < 60 * 100.
        val rows = (1..100).map { i -> progressRow("w1_l$i", starred = i <= 59) }
        assertFalse(
            UnlockEngine.isWorldUnlocked(2, worlds, mapOf("world_1" to rows)),
        )
    }

    @Test
    fun `boundary - exactly 60 percent unlocks the next world`() {
        val rows = (1..100).map { i -> progressRow("w1_l$i", starred = i <= 60) }
        assertTrue(
            UnlockEngine.isWorldUnlocked(2, worlds, mapOf("world_1" to rows)),
        )
    }

    @Test
    fun `threshold constant is 60 percent`() {
        assertEquals(60, UnlockEngine.WORLD_UNLOCK_PCT)
    }

    @Test
    fun `canonical world ids follow world_N scheme`() {
        assertEquals("world_1", UnlockEngine.worldIdFor(1))
        assertEquals("world_12", UnlockEngine.worldIdFor(12))
    }
}

package com.ultrahacker.englishadventure.domain

import com.ultrahacker.englishadventure.data.model.LessonSpec
import com.ultrahacker.englishadventure.data.model.LevelProgress
import com.ultrahacker.englishadventure.data.model.WorldMeta

/**
 * Pure progression-gating rules for the world map.
 *
 * Contract: [completedLevels] contains only level ids completed with at least
 * one star; [progress] maps worldId -> recorded [LevelProgress] rows.
 */
object UnlockEngine {

    /**
     * A level is playable when it is the first (lowest-order) level of its
     * world, or when the previous-by-order level id is present in
     * [completedLevels].
     */
    fun isLevelUnlocked(
        order: Int,
        completedLevels: Set<String>,
        lessonsInWorld: List<LessonSpec>,
    ): Boolean {
        val sorted = lessonsInWorld.sortedBy { it.order }
        if (sorted.isEmpty()) return false
        val index = sorted.indexOfFirst { it.order == order }
        val effectiveIndex = if (index >= 0) index else {
            // Unknown order: gate it behind whatever precedes it.
            sorted.indexOfFirst { it.order > order }.let { if (it < 0) sorted.size else it }
        }
        if (effectiveIndex <= 0) return true
        return completedLevels.contains(sorted[effectiveIndex - 1].id)
    }

    /**
     * The lowest-ordered world is always unlocked; any later world requires
     * at least 60% of the previous world's recorded levels to hold >= 1 star.
     */
    fun isWorldUnlocked(
        worldOrder: Int,
        worlds: List<WorldMeta>,
        progress: Map<String, List<LevelProgress>>,
    ): Boolean {
        val minOrder = worlds.minOfOrNull { it.order } ?: return true
        if (worldOrder <= minOrder) return true
        val previous = progress[worldIdFor(worldOrder - 1)]
        if (previous.isNullOrEmpty()) return false
        val withStar = previous.count { it.stars >= 1 }
        return withStar * 100 >= WORLD_UNLOCK_PCT * previous.size
    }

    /** Canonical world document ids used by assets and Firestore keys. */
    fun worldIdFor(order: Int): String = "world_$order"

    const val WORLD_UNLOCK_PCT = 60
}

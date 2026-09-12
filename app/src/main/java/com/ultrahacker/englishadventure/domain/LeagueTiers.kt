package com.ultrahacker.englishadventure.domain

import com.ultrahacker.englishadventure.core.util.TriText
import com.ultrahacker.englishadventure.data.model.LeagueInfo

/**
 * Static league ladder plus pure rank->league math.
 *
 * Zones inside a league of [totalPlayers] players:
 *  - top [PROMOTE_ZONE] ranks promote one tier;
 *  - bottom ~20% demote one tier (bronze never demotes);
 *  - everyone else stays.
 */
object LeagueTiers {

    const val PROMOTE_ZONE = 3

    val ALL: List<LeagueInfo> = listOf(
        LeagueInfo(
            id = BRONZE,
            name = TriText(en = "Bronze", hi = "कांस्य", hinglish = "Bronze"),
            promotionRank = PROMOTE_ZONE,
            demotionRank = 0,
        ),
        LeagueInfo(
            id = SILVER,
            name = TriText(en = "Silver", hi = "रजत", hinglish = "Silver"),
            promotionRank = PROMOTE_ZONE,
            demotionRank = DEMOTION_FRACTION_NUM,
        ),
        LeagueInfo(
            id = GOLD,
            name = TriText(en = "Gold", hi = "स्वर्ण", hinglish = "Gold"),
            promotionRank = PROMOTE_ZONE,
            demotionRank = DEMOTION_FRACTION_NUM,
        ),
        LeagueInfo(
            id = PLATINUM,
            name = TriText(en = "Platinum", hi = "प्लैटिनम", hinglish = "Platinum"),
            promotionRank = PROMOTE_ZONE,
            demotionRank = DEMOTION_FRACTION_NUM,
        ),
        LeagueInfo(
            id = DIAMOND,
            name = TriText(en = "Diamond", hi = "हीरा", hinglish = "Diamond"),
            promotionRank = PROMOTE_ZONE,
            demotionRank = DEMOTION_FRACTION_NUM,
        ),
        LeagueInfo(
            id = MASTER,
            name = TriText(en = "Master", hi = "मास्टर", hinglish = "Master"),
            promotionRank = PROMOTE_ZONE,
            demotionRank = 0,
        ),
    )

    fun indexOf(leagueId: String): Int = ALL.indexOfFirst { it.id == leagueId }.let { if (it < 0) 0 else it }

    fun infoFor(leagueId: String): LeagueInfo = ALL[indexOf(leagueId)]

    /**
     * Resolves the league a player ends up in given their final weekly
     * [rank] (1-based), the board size and their current league.
     */
    fun leagueFor(rank: Int, totalPlayers: Int, currentLeague: String = BRONZE): String {
        val currentIndex = indexOf(currentLeague)
        val demoteCount = demoteZoneSize(totalPlayers)
        return when {
            rank <= PROMOTE_ZONE -> ALL[(currentIndex + 1).coerceAtMost(ALL.lastIndex)].id
            rank > totalPlayers - demoteCount -> ALL[(currentIndex - 1).coerceAtLeast(0)].id
            else -> ALL[currentIndex].id
        }
    }

    /** Number of bottom-ranked players that demote (~20%, at least 1 when board is non-empty). */
    fun demoteZoneSize(totalPlayers: Int): Int {
        if (totalPlayers <= 0) return 0
        return maxOf(1, totalPlayers * DEMOTION_FRACTION_NUM / DEMOTION_FRACTION_DEN)
    }

    const val BRONZE = "bronze"
    const val SILVER = "silver"
    const val GOLD = "gold"
    const val PLATINUM = "platinum"
    const val DIAMOND = "diamond"
    const val MASTER = "master"

    private const val DEMOTION_FRACTION_NUM = 1
    private const val DEMOTION_FRACTION_DEN = 5 // bottom 20%
}

package com.ultrahacker.englishadventure.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Rank-to-league math for domain/LeagueTiers.kt:
 * top-3 promote one tier, bottom ~20% demote one tier, middle stays;
 * Master cannot promote, Bronze cannot demote.
 */
class LeagueTiersTest {

    // ---- Demotion zone sizing ----------------------------------------------------

    @Test
    fun `demote zone is bottom fifth of the board`() {
        assertEquals(2, LeagueTiers.demoteZoneSize(10))
        assertEquals(4, LeagueTiers.demoteZoneSize(20))
    }

    @Test
    fun `demote zone is at least one player on a non-empty board`() {
        assertEquals(1, LeagueTiers.demoteZoneSize(5))
        assertEquals(1, LeagueTiers.demoteZoneSize(3))
        assertEquals(1, LeagueTiers.demoteZoneSize(1))
    }

    @Test
    fun `empty board has an empty demote zone`() {
        assertEquals(0, LeagueTiers.demoteZoneSize(0))
    }

    // ---- Promotion zone -------------------------------------------------------------

    @Test
    fun `top three ranks promote one tier`() {
        assertEquals(LeagueTiers.GOLD, LeagueTiers.leagueFor(1, totalPlayers = 10, currentLeague = LeagueTiers.SILVER))
        assertEquals(LeagueTiers.GOLD, LeagueTiers.leagueFor(2, totalPlayers = 10, currentLeague = LeagueTiers.SILVER))
        assertEquals(LeagueTiers.GOLD, LeagueTiers.leagueFor(3, totalPlayers = 10, currentLeague = LeagueTiers.SILVER))
    }

    @Test
    fun `rank four stays put`() {
        assertEquals(
            LeagueTiers.SILVER,
            LeagueTiers.leagueFor(4, totalPlayers = 10, currentLeague = LeagueTiers.SILVER),
        )
    }

    // ---- Demotion ---------------------------------------------------------------------

    @Test
    fun `bottom twenty percent demotes one tier`() {
        // Board of 10 -> demote zone size 2 -> ranks 9 and 10 demote.
        assertEquals(
            LeagueTiers.BRONZE,
            LeagueTiers.leagueFor(9, totalPlayers = 10, currentLeague = LeagueTiers.SILVER),
        )
        assertEquals(
            LeagueTiers.BRONZE,
            LeagueTiers.leagueFor(10, totalPlayers = 10, currentLeague = LeagueTiers.SILVER),
        )
    }

    @Test
    fun `just above the demote line stays`() {
        // rank 8 of 10: demote starts strictly after totalPlayers - demoteCount = 8.
        assertEquals(
            LeagueTiers.SILVER,
            LeagueTiers.leagueFor(8, totalPlayers = 10, currentLeague = LeagueTiers.SILVER),
        )
    }

    // ---- Ladder edges -------------------------------------------------------------------

    @Test
    fun `master cannot promote past the top of the ladder`() {
        assertEquals(
            LeagueTiers.MASTER,
            LeagueTiers.leagueFor(1, totalPlayers = 10, currentLeague = LeagueTiers.MASTER),
        )
    }

    @Test
    fun `bronze cannot demote below the bottom of the ladder`() {
        assertEquals(
            LeagueTiers.BRONZE,
            LeagueTiers.leagueFor(10, totalPlayers = 10, currentLeague = LeagueTiers.BRONZE),
        )
    }

    @Test
    fun `tiny board - promotion wins over demotion for shared ranks`() {
        // Board of 3: rank 3 is inside the promote zone AND the demote zone;
        // the promote branch wins by clause order.
        assertEquals(
            LeagueTiers.SILVER,
            LeagueTiers.leagueFor(3, totalPlayers = 3, currentLeague = LeagueTiers.BRONZE),
        )
    }

    // ---- Defaults & metadata --------------------------------------------------------------

    @Test
    fun `default current league is bronze`() {
        assertEquals(
            LeagueTiers.SILVER,
            LeagueTiers.leagueFor(rank = 1, totalPlayers = 10),
        )
    }

    @Test
    fun `unknown league id falls back to bronze behaviour`() {
        assertEquals(
            LeagueTiers.SILVER,
            LeagueTiers.leagueFor(1, totalPlayers = 10, currentLeague = "not_a_league"),
        )
        assertEquals(LeagueTiers.BRONZE, LeagueTiers.infoFor("not_a_league").id)
    }

    @Test
    fun `promote zone constant mirrors the callable implementation`() {
        assertEquals(3, LeagueTiers.PROMOTE_ZONE)
    }

    @Test
    fun `ladder order is bronze to master ascending`() {
        val ids = LeagueTiers.ALL.map { it.id }
        assertEquals(
            listOf(
                LeagueTiers.BRONZE,
                LeagueTiers.SILVER,
                LeagueTiers.GOLD,
                LeagueTiers.PLATINUM,
                LeagueTiers.DIAMOND,
                LeagueTiers.MASTER,
            ),
            ids,
        )
    }
}

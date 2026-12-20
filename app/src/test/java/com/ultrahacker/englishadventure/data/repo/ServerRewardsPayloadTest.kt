package com.ultrahacker.englishadventure.data.repo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerRewardsPayloadTest {

    @Test
    fun `parses direct callable success payload`() {
        val result = parseRewardResultPayload(payload(accepted = true, rejectReason = ""))

        requireNotNull(result)
        assertTrue(result.accepted)
        assertEquals(50, result.xpAwarded)
        assertEquals(2, result.starsAwarded)
        assertEquals(150, result.totalXp)
        assertEquals(8, result.totalStars)
        assertEquals(4, result.streakUpdated?.current)
        assertEquals(7, result.streakUpdated?.longest)
        assertEquals(0, result.streakUpdated?.milestoneHit)
        assertTrue(result.rejectReason.isEmpty())
    }

    @Test
    fun `parses direct callable rejection payload`() {
        val result = parseRewardResultPayload(payload(accepted = false, rejectReason = "duplicate"))

        requireNotNull(result)
        assertFalse(result.accepted)
        assertEquals("duplicate", result.rejectReason)
    }

    @Test
    fun `rejects legacy wrapper and incomplete payloads`() {
        assertNull(parseRewardResultPayload(mapOf("result" to "{}")))
        assertNull(parseRewardResultPayload(mapOf("accepted" to true)))
    }

    private fun payload(accepted: Boolean, rejectReason: String): Map<String, Any> = mapOf(
        "xpAwarded" to 50,
        "starsAwarded" to 2,
        "totalXp" to 150,
        "totalStars" to 8,
        "streak" to mapOf(
            "current" to 4,
            "longest" to 7,
            "milestoneHit" to 0,
            "milestoneXp" to 0,
            "milestoneStars" to 0,
        ),
        "accepted" to accepted,
        "rejectReason" to rejectReason,
    )
}

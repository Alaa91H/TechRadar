package com.techradar.core

import com.techradar.core.model.Offer
import com.techradar.core.model.OfferKind
import com.techradar.core.model.OfferState
import com.techradar.core.offer.OfferEvaluator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration

class OfferTest {

    private val now = 1_800_000_000_000L
    private val hour = 3_600_000L

    private fun offer(
        endsAt: Long? = null,
        startsAt: Long? = null,
        verifiedAt: Long? = now - hour,
    ) = Offer(
        id = "offer-1",
        provider = "Mistral AI",
        title = "Free tier: 1M tokens per month",
        summary = "Developer free tier",
        kind = OfferKind.FREE_TIER,
        url = "https://example.com/offer",
        sourceId = "mistral",
        startsAt = startsAt,
        endsAt = endsAt,
        verifiedAt = verifiedAt,
        firstSeenAt = now - hour,
        lastSeenAt = now,
    )

    @Test
    fun `open ended verified offer is available`() {
        assertEquals(OfferState.AVAILABLE, OfferEvaluator.state(offer(), now))
    }

    @Test
    fun `expired offer is never shown as available`() {
        val expired = offer(endsAt = now - hour)
        assertEquals(OfferState.ENDED, OfferEvaluator.state(expired, now))
        assertFalse(OfferEvaluator.isListed(expired, now))
    }

    @Test
    fun `offer ending within three days is flagged early`() {
        val ending = offer(endsAt = now + 48 * hour)
        assertEquals(OfferState.ENDING_SOON, OfferEvaluator.state(ending, now))
        assertEquals(48 * hour, OfferEvaluator.remainingMs(ending, now))
        assertTrue(OfferEvaluator.isListed(ending, now))
    }

    @Test
    fun `offer with a distant deadline is simply available`() {
        assertEquals(OfferState.AVAILABLE, OfferEvaluator.state(offer(endsAt = now + 30 * 24 * hour), now))
    }

    @Test
    fun `future offer is upcoming`() {
        assertEquals(OfferState.UPCOMING, OfferEvaluator.state(offer(startsAt = now + 5 * hour), now))
    }

    @Test
    fun `unverified offer is marked unverified rather than claimed as live`() {
        val unverified = offer(endsAt = now + 24 * hour, verifiedAt = null)
        assertEquals(OfferState.UNVERIFIED, OfferEvaluator.state(unverified, now))
    }

    @Test
    fun `stale verification is downgraded`() {
        val stale = offer(verifiedAt = now - Duration.ofDays(30).toMillis())
        assertEquals(OfferState.UNVERIFIED, OfferEvaluator.state(stale, now))
    }

    @Test
    fun `ending soon sorts before available and ended last`() {
        assertTrue(OfferEvaluator.sortRank(OfferState.ENDING_SOON) < OfferEvaluator.sortRank(OfferState.AVAILABLE))
        assertTrue(OfferEvaluator.sortRank(OfferState.UNVERIFIED) < OfferEvaluator.sortRank(OfferState.ENDED))
    }
}

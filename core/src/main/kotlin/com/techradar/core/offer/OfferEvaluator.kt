package com.techradar.core.offer

import com.techradar.core.model.Offer
import com.techradar.core.model.OfferState

/**
 * Offer lifecycle rules. The catalogue never shows an expired offer as available and
 * never invents a deadline: a deadline only exists when it was read from the source,
 * and an offer only counts as verified when the page it came from was actually checked.
 */
object OfferEvaluator {

    const val DEFAULT_ENDING_SOON_MS: Long = 72L * 60 * 60 * 1000
    private const val VERIFIED_MAX_AGE_MS: Long = 14L * 24 * 60 * 60 * 1000

    fun state(
        offer: Offer,
        now: Long,
        endingSoonMs: Long = DEFAULT_ENDING_SOON_MS,
        verifiedMaxAgeMs: Long = VERIFIED_MAX_AGE_MS,
    ): OfferState {
        val verified = offer.verifiedAt != null && now - offer.verifiedAt <= verifiedMaxAgeMs
        if (!verified) return OfferState.UNVERIFIED
        val endsAt = offer.endsAt
        if (endsAt != null && now > endsAt) return OfferState.ENDED
        val startsAt = offer.startsAt
        if (startsAt != null && now < startsAt) return OfferState.UPCOMING
        if (endsAt != null && endsAt - now <= endingSoonMs) return OfferState.ENDING_SOON
        return OfferState.AVAILABLE
    }

    /** Offers that should be listed at all: everything except expired ones. */
    fun isListed(offer: Offer, now: Long, endingSoonMs: Long = DEFAULT_ENDING_SOON_MS): Boolean =
        state(offer, now, endingSoonMs) != OfferState.ENDED

    fun remainingMs(offer: Offer, now: Long): Long? = offer.endsAt?.let { (it - now).coerceAtLeast(0L) }

    fun sortRank(state: OfferState): Int = when (state) {
        OfferState.ENDING_SOON -> 0
        OfferState.AVAILABLE -> 1
        OfferState.UPCOMING -> 2
        OfferState.UNVERIFIED -> 3
        OfferState.ENDED -> 4
    }
}

package com.thor.romvault.ui

import org.junit.Assert.assertTrue
import org.junit.Test

class RatingSortTest {
    @Test fun manyVotesBeatFewPerfectVotes() {
        // 4,7/5 avec 1 800 votes doit passer devant 5/5 avec 2 votes.
        assertTrue(weightedRating(4.7f, 1800) > weightedRating(5f, 2))
    }

    @Test fun unratedGamesComeLast() {
        assertTrue(weightedRating(null, 0) < weightedRating(1f, 1))
        assertTrue(weightedRating(4f, 0) < 0)
    }

    @Test fun higherRatingWinsAtEqualVotes() {
        assertTrue(weightedRating(4.5f, 300) > weightedRating(4.0f, 300))
    }
}

package com.bartschram.franxit.data

import com.bartschram.franxit.data.UpdatePolicy.Frequency
import com.bartschram.franxit.data.UpdatePolicy.Trigger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class UpdatePolicyTest {

    /** A fixed clock: the night of the check. */
    private val now = Instant.parse("2026-11-28T03:00:00Z")
    private fun daysAgo(days: Long) = now.minus(Duration.ofDays(days))
    private fun hoursAgo(hours: Long) = now.minus(Duration.ofHours(hours))

    @Test
    fun aUserActiveTenDaysAgoGetsDailyUpdates() = assertEquals(Frequency.DAILY, UpdatePolicy.frequency(daysAgo(10), now))

    @Test
    fun aUserAwayExactlyThirtyDaysStillGetsDailyUpdates() = assertEquals(Frequency.DAILY, UpdatePolicy.frequency(daysAgo(30), now))

    @Test
    fun aUserAway31DaysGetsUpdatesEveryThreeDays() = assertEquals(Frequency.EVERY_3_DAYS, UpdatePolicy.frequency(daysAgo(31), now))

    @Test
    fun aUserAway45DaysStillGetsUpdatesEveryThreeDays() = assertEquals(Frequency.EVERY_3_DAYS, UpdatePolicy.frequency(daysAgo(45), now))

    @Test
    fun aUserAway46DaysIsPaused() = assertEquals(Frequency.PAUSED, UpdatePolicy.frequency(daysAgo(46), now))

    @Test
    fun anInstallFromBeforeActivityWasKeptCountsAsActive() = assertEquals(Frequency.DAILY, UpdatePolicy.frequency(null, now))

    @Test
    fun aProductWithOneActiveFollowerIsUpdatedDaily() {
        assertEquals(Frequency.DAILY, UpdatePolicy.forProduct(listOf(daysAgo(50), daysAgo(1)), now))
        // Due every night, whatever the inactive follower.
        assertTrue(UpdatePolicy.shouldCheck(Trigger.SCHEDULED, Frequency.DAILY, hoursAgo(24), false, now))
    }

    @Test
    fun aProductWhoseFollowersAreAllAwayAMonthIsUpdatedEveryThreeDays() {
        val frequency = UpdatePolicy.forProduct(listOf(daysAgo(31), daysAgo(40), daysAgo(45)), now)
        assertEquals(Frequency.EVERY_3_DAYS, frequency)
        // Checked the night before and two nights before: not yet; three nights before (72 hours, give or take the
        // check's own timing): due.
        assertFalse(UpdatePolicy.shouldCheck(Trigger.SCHEDULED, frequency, hoursAgo(24), false, now))
        assertFalse(UpdatePolicy.shouldCheck(Trigger.SCHEDULED, frequency, hoursAgo(48), false, now))
        assertTrue(UpdatePolicy.shouldCheck(Trigger.SCHEDULED, frequency, hoursAgo(72), false, now))
        assertTrue(UpdatePolicy.shouldCheck(Trigger.SCHEDULED, frequency, hoursAgo(70), false, now))
        // A failed check or none yet: due now.
        assertTrue(UpdatePolicy.shouldCheck(Trigger.SCHEDULED, frequency, hoursAgo(24), true, now))
        assertTrue(UpdatePolicy.shouldCheck(Trigger.SCHEDULED, frequency, null, false, now))
        assertEquals(hoursAgo(24).plus(Duration.ofHours(66)), UpdatePolicy.nextUpdateAt(Frequency.EVERY_3_DAYS, hoursAgo(24), false))
    }

    @Test
    fun aProductWhoseFollowersAreAllLongGoneIsPaused() {
        val frequency = UpdatePolicy.forProduct(listOf(daysAgo(46), daysAgo(200)), now)
        assertEquals(Frequency.PAUSED, frequency)
        assertNull(UpdatePolicy.nextUpdateAt(Frequency.PAUSED, daysAgo(10), false))
        assertFalse(UpdatePolicy.shouldCheck(Trigger.SCHEDULED, frequency, daysAgo(10), false, now))
    }

    @Test
    fun aPausedUserWhoReturnsIsTrackedAgain() {
        val before = daysAgo(60)
        assertEquals(Frequency.PAUSED, UpdatePolicy.frequency(before, now))
        // Back in the app: active now, daily again, and the stale prices are refreshed at once.
        val frequency = UpdatePolicy.frequency(now, now)
        assertEquals(Frequency.DAILY, frequency)
        assertTrue(UpdatePolicy.shouldCheck(Trigger.RETURN, frequency, daysAgo(15), false, now))
        assertTrue(UpdatePolicy.shouldCheck(Trigger.SCHEDULED, frequency, daysAgo(15), false, now))
    }

    @Test
    fun aRecentPriceIsNotFetchedAgainOnReturn() {
        assertFalse(UpdatePolicy.shouldCheck(Trigger.RETURN, Frequency.DAILY, hoursAgo(5), false, now))
        // Unless that check failed.
        assertTrue(UpdatePolicy.shouldCheck(Trigger.RETURN, Frequency.DAILY, hoursAgo(5), true, now))
        assertTrue(UpdatePolicy.shouldCheck(Trigger.RETURN, Frequency.DAILY, hoursAgo(21), false, now))
    }

    @Test
    fun aManualRefreshIsAlwaysDone() {
        for (frequency in listOf(Frequency.DAILY, Frequency.EVERY_3_DAYS, Frequency.PAUSED, null)) {
            assertTrue(UpdatePolicy.shouldCheck(Trigger.MANUAL, frequency, hoursAgo(1), false, now))
        }
    }

    @Test
    fun aProductNobodyFollowsIsNotScheduled() {
        assertNull(UpdatePolicy.forProduct(emptyList(), now))
        assertFalse(UpdatePolicy.shouldCheck(Trigger.SCHEDULED, null, null, false, now))
        assertFalse(UpdatePolicy.shouldCheck(Trigger.RETURN, null, null, false, now))
    }

    @Test
    fun theThresholdsCanBeChanged() {
        val config = UpdatePolicy.Config(dailyDays = 7, reducedDays = 14)
        assertEquals(Frequency.EVERY_3_DAYS, UpdatePolicy.frequency(daysAgo(10), now, config))
        assertEquals(Frequency.PAUSED, UpdatePolicy.frequency(daysAgo(15), now, config))
    }

    @Test
    fun aDaysChecksAreSummed() {
        val summary = UpdatePolicy.summarize(
            listOf(Frequency.DAILY to true, Frequency.DAILY to true, Frequency.EVERY_3_DAYS to false, Frequency.EVERY_3_DAYS to true, Frequency.PAUSED to false),
        )
        assertEquals(UpdatePolicy.Summary(products = 5, daily = 2, everyThreeDays = 2, paused = 1, checked = 3), summary)
        assertEquals(2, summary.saved)
    }
}

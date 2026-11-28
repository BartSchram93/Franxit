package com.bartschram.franxit.data

import java.time.Duration
import java.time.Instant

/**
 * How often a tracked product's price is fetched by the scheduled (nightly) check, from how recently its followers
 * used Franxit: daily while someone uses the app, every three days after a month away, not at all after a month and a
 * half. Each check costs requests at the shops and the search services; a price nobody looks at needn't be fresh.
 *
 * A product is followed by everyone who tracks it; on a phone that is the phone's own user. A product is updated as
 * often as its most active follower needs: never paused while one of them still uses the app.
 *
 * Only the scheduled check is held back: a refresh you ask for is always done ([Trigger.MANUAL]), and coming back to
 * the app refreshes what has gone stale ([Trigger.RETURN]).
 */
object UpdatePolicy {

    /** The thresholds, in one place. */
    data class Config(
        /** Daily updates while the last use was at most this many days ago. */
        val dailyDays: Long = 30,
        /** Updates every [reducedInterval] while the last use was at most this many days ago; paused after. */
        val reducedDays: Long = 45,
        /** The time between two updates of a less used product: about 72 hours, not "every third day of the month". */
        val reducedInterval: Duration = Duration.ofHours(72),
        /**
         * Leeway for the scheduled check's own timing: it runs once a day at a product's moment (plus Android's
         * delays), so an update 70 hours after the last is the third night, not one to skip.
         */
        val slack: Duration = Duration.ofHours(6),
        /** A price younger than this is recent enough: not fetched again on coming back. */
        val freshFor: Duration = Duration.ofHours(20),
    )

    val DEFAULT = Config()

    enum class Frequency { DAILY, EVERY_3_DAYS, PAUSED }

    enum class Trigger {
        /** The nightly check. */
        SCHEDULED,
        /** A refresh the user asked for: always done (the app's own limits on refreshing still apply). */
        MANUAL,
        /** The app opened again: what's stale is refreshed. */
        RETURN,
    }

    /**
     * The frequency for one user, by their last use of the app. Never seen ([lastActive] null: an install from before
     * this was kept) counts as active.
     */
    fun frequency(lastActive: Instant?, now: Instant, config: Config = DEFAULT): Frequency {
        lastActive ?: return Frequency.DAILY
        val days = Duration.between(lastActive, now).toDays()
        return when {
            days <= config.dailyDays -> Frequency.DAILY
            days <= config.reducedDays -> Frequency.EVERY_3_DAYS
            else -> Frequency.PAUSED
        }
    }

    /**
     * The frequency of a product, by the last use of each of its followers: its most active follower's. Null when it
     * has no followers left: not scheduled at all.
     */
    fun forProduct(followersLastActive: Collection<Instant?>, now: Instant, config: Config = DEFAULT): Frequency? =
        followersLastActive.map { frequency(it, now, config) }.minByOrNull { it.ordinal }

    /**
     * When the product is next due for its scheduled update: derived from its last check (nothing stored twice).
     * Null when paused. A check that failed, or none yet, is due now.
     */
    fun nextUpdateAt(frequency: Frequency, lastChecked: Instant?, lastFailed: Boolean, config: Config = DEFAULT): Instant? = when {
        frequency == Frequency.PAUSED -> null
        lastChecked == null || lastFailed -> Instant.EPOCH
        frequency == Frequency.DAILY -> Instant.EPOCH
        else -> lastChecked.plus(config.reducedInterval).minus(config.slack)
    }

    /** Whether the price is recent enough: checked successfully less than [Config.freshFor] ago. */
    fun isFresh(lastChecked: Instant?, lastFailed: Boolean, now: Instant, config: Config = DEFAULT): Boolean =
        lastChecked != null && !lastFailed && Duration.between(lastChecked, now) < config.freshFor

    /** Whether the product is checked now, for [trigger]. */
    fun shouldCheck(
        trigger: Trigger, frequency: Frequency?, lastChecked: Instant?, lastFailed: Boolean, now: Instant, config: Config = DEFAULT,
    ): Boolean = when (trigger) {
        Trigger.MANUAL -> true
        Trigger.RETURN -> frequency != null && !isFresh(lastChecked, lastFailed, now, config)
        Trigger.SCHEDULED -> frequency?.let { nextUpdateAt(it, lastChecked, lastFailed, config) }?.let { !now.isBefore(it) } == true
    }

    /**
     * What the policy does to a day's scheduled checks: the products by frequency, the requests made, and how many a
     * daily check of every product would have made more.
     */
    data class Summary(val products: Int, val daily: Int, val everyThreeDays: Int, val paused: Int, val checked: Int) {
        val saved: Int get() = products - checked

        override fun toString() =
            "products=$products daily=$daily every3days=$everyThreeDays paused=$paused checked=$checked saved=$saved"
    }

    /** The [Summary] of a day: each product with its frequency and whether it was checked. */
    fun summarize(products: List<Pair<Frequency, Boolean>>): Summary = Summary(
        products = products.size,
        daily = products.count { it.first == Frequency.DAILY },
        everyThreeDays = products.count { it.first == Frequency.EVERY_3_DAYS },
        paused = products.count { it.first == Frequency.PAUSED },
        checked = products.count { it.second },
    )
}

// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.limit

private const val MILLIS_PER_SECOND = 1_000.0

// Floating point sums are never exact; a token that is short only by rounding is a token.
private const val TOLERANCE = 1e-9

/**
 * The limits of taking from one drop, a token bucket per player (R-PROT-05).
 *
 * A player starts with [TakeLimit.perSecond] tokens and gains one every `1000 / per_second` ms after their last take,
 * never more than the bucket; a take costs one token. The checks come in a fixed order: `per_player`, then the bucket,
 * then `min_interval` after the last take, then `min_reaction` after the item appeared. A refused take changes
 * nothing: no token is spent, no time is moved, no count grows.
 *
 * Not thread safe: one drop applies its takes on one thread. No clock: every take comes with its moment.
 */
public class TakeLimiter(
    public val limit: TakeLimit = TakeLimit(),
) {
    private val buckets: MutableMap<String, Bucket> = HashMap()
    private val totals: MutableMap<String, Int> = HashMap()
    private val lastTake: MutableMap<String, Long> = HashMap()

    /** Whether [player] may take an item that appeared at [itemShownAt], at [at] (R-PROT-05). */
    public fun check(
        player: String,
        at: Long,
        itemShownAt: Long,
    ): TakeDecision =
        when {
            limit.perPlayer?.let { total(player) >= it } == true -> TakeDecision.Deny(DenyReason.PER_PLAYER)
            refilled(player, at).tokens + TOLERANCE < 1.0 -> TakeDecision.Deny(DenyReason.RATE)
            tooSoon(player, at) -> TakeDecision.Deny(DenyReason.INTERVAL)
            at - itemShownAt < limit.minReaction -> TakeDecision.Deny(DenyReason.REACTION)
            else -> TakeDecision.Allow
        }

    private fun tooSoon(
        player: String,
        at: Long,
    ): Boolean {
        val previous = lastTake[player] ?: return false
        return at - minOf(previous, at) < limit.minInterval
    }

    /** Checks a take and, when it goes on, counts it (R-PROT-05). */
    public fun take(
        player: String,
        at: Long,
        itemShownAt: Long,
    ): TakeDecision {
        val decision = check(player, at, itemShownAt)
        if (decision is TakeDecision.Allow) record(player, at)
        return decision
    }

    /** How many items [player] took from the drop. */
    public fun total(player: String): Int = totals[player] ?: 0

    /** How many tokens [player] has at [at], between zero and `per_second`. */
    public fun tokens(
        player: String,
        at: Long,
    ): Double = refilled(player, at).tokens

    /** Counts a take of a caller that ran the checks itself. */
    public fun record(
        player: String,
        at: Long,
    ) {
        buckets[player] = refilled(player, at).afterTake
        lastTake[player] = maxOf(at, lastTake[player] ?: at)
        totals[player] = total(player) + 1
    }

    // The bucket of a player at [at]: the bucket refills one token per 1000 / per_second ms of the past take.
    private fun refilled(
        player: String,
        at: Long,
    ): Bucket {
        val capacity = limit.perSecond.toDouble()
        val bucket = buckets[player] ?: return Bucket(capacity, at)
        val elapsed = (at - bucket.at).coerceAtLeast(0L)
        val tokens = (bucket.tokens + elapsed / MILLIS_PER_SECOND * limit.perSecond).coerceAtMost(capacity)
        return Bucket(tokens, at)
    }

    /** The tokens at [at] and the moment they were counted. */
    private data class Bucket(
        val tokens: Double,
        val at: Long,
    ) {
        val afterTake: Bucket get() = Bucket((tokens - 1.0).coerceIn(0.0, Double.MAX_VALUE), at)
    }
}

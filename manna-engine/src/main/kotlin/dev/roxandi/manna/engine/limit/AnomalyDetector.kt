// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.limit

import kotlin.math.sqrt

private const val MIN_RHYTHM_INTERVALS = 6
private const val MILLIS_PER_MILLI = 1.0

/** A flag of R-AUD-02; one event per player and drop (R-AUD-03). */
public enum class AnomalyFlag(
    public val key: String,
) {
    /** `anomaly.fast_count` takes quicker than `anomaly.fast_ms` after the item appeared. */
    FAST_REACTION("fast_reaction"),

    /** `anomaly.denied_count` refusals by the limits of taking. */
    RATE_LIMITED("rate_limited"),

    /** A run of takes with almost equal gaps, shorter than `anomaly.rhythm_ms`. */
    STEADY_RHYTHM("steady_rhythm"),
}

/** The thresholds of R-AUD-02, as `config.yml → anomaly` gives them. */
public data class AnomalySettings(
    public val fastCount: Int = 3,
    public val fastMs: Long = 180L,
    public val deniedCount: Int = 5,
    public val rhythmMs: Long = 15L,
) {
    init {
        require(fastCount > 0) { "anomaly.fast_count needs at least one: $fastCount" }
        require(deniedCount > 0) { "anomaly.denied_count needs at least one: $deniedCount" }
        require(fastMs >= 0) { "anomaly.fast_ms cannot be negative: $fastMs" }
        require(rhythmMs >= 0) { "anomaly.rhythm_ms cannot be negative: $rhythmMs" }
    }
}

/** One take as the detector reads it: how long after the item appeared it came (R-AUD-01). */
public data class TakeEvent(
    public val at: Long,
    public val reactionMs: Long,
)

/** What a player has done in this drop so far; the detector only adds to it. */
public data class PlayerHistory(
    public val fastTakes: Int = 0,
    public val denials: Int = 0,
    /** The `at` of every take, as they came. */
    public val takes: List<Long> = emptyList(),
    /** The flags already raised; a second one of the same kind is not raised (R-AUD-03). */
    public val flags: Set<AnomalyFlag> = emptySet(),
)

/**
 * Detects the anomalies of R-AUD-02 on the takes and the refusals of one drop, per player. It keeps no global state:
 * every call returns the new history, so the caller stores it and a restart continues it.
 *
 * - `fast_reaction`: at least `fast_count` takes quicker than `fast_ms`;
 * - `rate_limited`: at least `denied_count` refusals by the limits;
 * - `steady_rhythm`: a run of at least six takes whose gaps have a standard deviation under `rhythm_ms`.
 */
public class AnomalyDetector(
    private val settings: AnomalySettings = AnomalySettings(),
) {
    /** Records a take and returns the history with the flags it adds, in the order of R-AUD-02. */
    public fun take(
        history: PlayerHistory,
        event: TakeEvent,
    ): PlayerHistory {
        val fast = if (event.reactionMs < settings.fastMs) 1 else 0
        val next = history.copy(fastTakes = history.fastTakes + fast, takes = history.takes + event.at)
        return raise(next)
    }

    /** Records a refusal by the limits and returns the history with the flags it adds. */
    public fun denied(history: PlayerHistory): PlayerHistory = raise(history.copy(denials = history.denials + 1))

    /** The flags of [history]: what it already has, plus what the counts and the rhythm make true now. */
    public fun flags(history: PlayerHistory): Set<AnomalyFlag> =
        history.flags +
            buildSet {
                if (history.fastTakes >= settings.fastCount) add(AnomalyFlag.FAST_REACTION)
                if (history.denials >= settings.deniedCount) add(AnomalyFlag.RATE_LIMITED)
                if (isSteady(history.takes)) add(AnomalyFlag.STEADY_RHYTHM)
            }

    private fun raise(history: PlayerHistory): PlayerHistory {
        val flags = flags(history)
        return if (flags == history.flags) history else history.copy(flags = flags)
    }

    /**
     * R-AUD-02: the last six takes, with gaps whose standard deviation is under `rhythm_ms`. A human reaction varies
     * by far more; a bot that clicks on a fixed period does not. Six takes in a row of equal gaps form one such run.
     */
    private fun isSteady(takes: List<Long>): Boolean {
        if (takes.size < MIN_RHYTHM_INTERVALS) return false
        val last = takes.takeLast(MIN_RHYTHM_INTERVALS)
        val gaps = last.zipWithNext { first, second -> (second - first).toDouble() }
        val mean = gaps.average()
        val variance = gaps.sumOf { (it - mean) * (it - mean) } / gaps.size
        return sqrt(variance) < settings.rhythmMs * MILLIS_PER_MILLI
    }
}

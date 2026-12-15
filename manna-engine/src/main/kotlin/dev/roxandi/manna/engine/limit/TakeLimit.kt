// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.limit

/** Why a take was refused (R-PROT-05); the name is what the `deny` event and the audit write. */
public enum class DenyReason(
    public val key: String,
) {
    /** The player took more than `per_second` in the last second. */
    RATE("rate"),

    /** The take came sooner than `min_interval` after the previous one. */
    INTERVAL("interval"),

    /** The item appeared less than `min_reaction` before the click. */
    REACTION("reaction"),

    /** The player already took `per_player` items of this drop. */
    PER_PLAYER("per_player"),
}

/** The limits of taking from one drop (DSL section 3.2, R-PROT-05), in real milliseconds. */
public data class TakeLimit(
    /** The size of the token bucket of a player, refilled at one token per 1000 / per_second ms. */
    public val perSecond: Int = 3,
    public val minInterval: Long = 150L,
    /** The total of this drop for one player; null means no limit. */
    public val perPlayer: Int? = null,
    public val minReaction: Long = 120L,
) {
    init {
        require(perSecond > 0) { "per_second needs at least one token: $perSecond" }
        require(minInterval >= 0) { "min_interval cannot be negative: $minInterval" }
        require(perPlayer == null || perPlayer > 0) { "per_player needs at least one: $perPlayer" }
        require(minReaction >= 0) { "min_reaction cannot be negative: $minReaction" }
    }
}

/** Whether a take may go on, and why not (R-PROT-05). */
public sealed interface TakeDecision {
    public data object Allow : TakeDecision

    public data class Deny(
        public val reason: DenyReason,
    ) : TakeDecision
}

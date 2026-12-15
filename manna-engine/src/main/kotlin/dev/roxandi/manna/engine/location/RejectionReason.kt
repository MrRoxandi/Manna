// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.location

/**
 * Why a candidate of a point was rejected, one entry per check of R-LOC-02, in the order the sampler applies them:
 * cheap checks first. A failure report counts candidates per reason (R-LOC-03, `MN-LOC-001`).
 */
public enum class RejectionReason(
    public val key: String,
) {
    /** The world is not loaded or not in `worlds`. */
    WORLD("world"),

    /** The candidate is outside the world border. */
    BORDER("border"),

    /** Closer to the world spawn than `min_from_spawn`. */
    SPAWN("spawn"),

    /** Closer than `separation` to another active drop. */
    SEPARATION("separation"),

    /** The chunk did not load, or the terrain answered with a failure. */
    CHUNK("chunk"),

    /** The biome is not in `biomes` or is in `biomes_exclude`. */
    BIOME("biome"),

    /** The block under the crate is in `avoid`: water, lava, powder snow or leaves. */
    BLOCK("block"),

    /** A player stands closer than `players_min`. */
    PLAYERS("players"),

    /** The relief of the 3×3 square exceeds `flat`. */
    FLAT("flat"),

    /** The sky is not open up to `skyHeight` and `require_sky` asks for it. */
    SKY("sky"),

    /** A claim or a protection does not allow a drop here and `avoid_claims` asks for it. */
    CLAIM("claim"),

    /** The provider has nothing to draw from: the caller gave no position (R-LOC-06). */
    NO_CALLER("no_caller"),

    /** No player passes the filters of `near_player` (R-LOC-05). */
    NO_PLAYER("no_player"),

    /** The `pool` has no point that is switched on and off cooldown (R-LOC-04). */
    POOL_EXHAUSTED("pool_exhausted"),
    ;

    override fun toString(): String = key
}

/**
 * How many candidates each [RejectionReason] rejected. Every rejected candidate is counted once, under the reason that
 * failed it (R-LOC-03).
 */
public data class RejectionCounters(
    private val counts: Map<RejectionReason, Int> = emptyMap(),
) {
    /** The number of candidates [reason] rejected. */
    public operator fun get(reason: RejectionReason): Int = counts[reason] ?: 0

    /** The number of rejected candidates of all reasons. */
    public val total: Int get() = counts.values.sum()

    /** The counters with one more rejection of [reason]. */
    public fun plus(reason: RejectionReason): RejectionCounters =
        RejectionCounters(counts + (reason to this[reason] + 1))
}

/** The `MN-LOC-001` warning of a failed search: its counters by reason, in the order of [RejectionReason]. */
public data class FailureReport(
    public val code: String,
    public val provider: String,
    public val attempts: Int,
    public val counters: RejectionCounters,
) {
    /** The counters of the reasons that rejected at least one candidate, separated by commas. */
    public val reasons: String
        get() =
            RejectionReason.entries
                .mapNotNull { reason -> counters[reason].takeIf { it > 0 }?.let { "${reason.key} $it" } }
                .joinToString(", ")

    /** The text of the warning of the log. */
    public val message: String
        get() {
            val detail = if (reasons.isEmpty()) "" else ": $reasons"
            return "provider $provider found no point in $attempts attempts$detail"
        }

    public companion object {
        /** The code of "no point found" (DSL section 18). */
        public const val CODE: String = "MN-LOC-001"

        public fun of(
            provider: String,
            attempts: Int,
            counters: RejectionCounters,
        ): FailureReport = FailureReport(CODE, provider, attempts, counters)
    }
}

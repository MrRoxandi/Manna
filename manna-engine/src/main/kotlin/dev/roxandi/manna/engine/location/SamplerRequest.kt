// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

// The defaults are the numbers of DSL section 7.
@file:Suppress("MagicNumber")

package dev.roxandi.manna.engine.location

/**
 * One point provider of DSL section 7 as the sampler reads it (R-LOC-01…07); [samplerRequestOf] builds it from a
 * compiled `LocationDef`. Defaults are the defaults of the document.
 */
public data class SamplerRequest(
    /** The id of the provider, for the report; a provider written in place has none. */
    public val name: String,
    public val provider: LocationProvider,
    public val worlds: List<String>,
    public val attempts: Int = 30,
    public val minFromSpawn: Int = 0,
    public val separation: Int = DEFAULT_SEPARATION,
    public val playersMin: Int = 0,
    /** Null means every biome. */
    public val biomes: Set<String>? = null,
    public val biomesExclude: Set<String> = emptySet(),
    /** The allowed relief of the 3×3 square; `pool` does not check it (R-LOC-04). */
    public val flat: Int = 2,
    public val avoid: List<String> = DEFAULT_AVOID,
    public val requireSky: Boolean = true,
    public val avoidClaims: Boolean = true,
    /** `random_area`: the circle or the rectangle candidates are drawn from. */
    public val area: AreaShape = DEFAULT_AREA,
    /** `pool`: `weighted`, `random` or `round_robin`. */
    public val pick: PoolPick = PoolPick.WEIGHTED,
    /** `near_player`: how the player is chosen and the ring around them. */
    public val select: PlayerSelect = PlayerSelect.RANDOM,
    public val ring: Range = DEFAULT_NEAR_PLAYER_RING,
    /** `near_player`: the permission a player must hold, null for every player. */
    public val permission: String? = null,
    /** `caller`: the offset from the caller, `0..0` by default. */
    public val offset: Range = Range(0, 0),
) {
    init {
        require(worlds.isNotEmpty()) { "a provider needs a world" }
        require(attempts > 0) { "attempts must be positive: $attempts" }
    }

    public companion object {
        /** DSL section 7: water, lava, powder snow and leaves never lie under the crate. */
        public val DEFAULT_AVOID: List<String> = listOf("water", "lava", "powder_snow", "#minecraft:leaves")

        /** DSL section 7: the distance to the nearest active drop of a point, 200 blocks by default. */
        public const val DEFAULT_SEPARATION: Int = 200

        /** DSL section 7: a circle of 2000 blocks around the center of the world by default, or its `min` and `max`. */
        public val DEFAULT_AREA: AreaShape = AreaShape.Circle(0, 0, 2000)

        /** DSL section 7: the ring of `near_player` is 200 to 600 blocks by default. */
        public val DEFAULT_NEAR_PLAYER_RING: Range = Range(200, 600)
    }
}

/** Where a search starts: the world, and the caller when a command or a flare gave one (R-LOC-05, R-LOC-06). */
public data class SamplerContext(
    public val world: String,
    public val caller: Position? = null,
)

/** The state that outlives one search: active drops for `separation`, stored cooldowns of pool points (R-LOC-04). */
public data class SamplerState(
    public val activeDrops: List<ActiveDrop> = emptyList(),
    public val poolCooldowns: List<PoolCooldown> = emptyList(),
)

/** A point of a `pool`: an admin placed it with `/manna points` (R-LOC-04). */
public data class PoolPoint(
    public val world: String,
    public val x: Int,
    public val y: Int,
    public val z: Int,
    public val weight: Int,
    /** How long the point rests after a drop used it, in milliseconds. */
    public val cooldownMillis: Long = 0,
    /** An admin may switch a point off without deleting it. */
    public val enabled: Boolean = true,
)

/** A pool point at rest: it can be used again from [untilMillis] on (R-LOC-04). */
public data class PoolCooldown(
    public val world: String,
    public val x: Int,
    public val z: Int,
    public val untilMillis: Long,
)

/** What one search ended with (R-LOC-01): a point, or the reasons why there is none. */
public sealed interface SamplingOutcome {
    /** A point that passed every check; a reused pool point keeps its own `y`. */
    public data class Found(
        public val location: SampledLocation,
    ) : SamplingOutcome

    /** No point within [attempts] candidates (R-LOC-03); [report] is the `MN-LOC-001` warning of the log. */
    public data class Failed(
        public val attempts: Int,
        public val report: FailureReport,
    ) : SamplingOutcome
}

public enum class LocationProvider(
    public val key: String,
) {
    /**
     * The providers of DSL section 7 this version samples. The others — `region` of a bridge, `pregenerated` of v0.3
     * and its nested `source` — compile and are left to their own cards.
     */
    RANDOM_AREA("random_area"),
    POOL("pool"),
    NEAR_PLAYER("near_player"),
    CALLER("caller"),

    ;

    public companion object {
        /** The provider of a compiled key, or null for one this version does not sample. */
        public fun of(key: String): LocationProvider? = entries.firstOrNull { it.key == key }
    }
}

/** How `pool` picks a point (R-LOC-04). */
public enum class PoolPick(
    public val key: String,
) {
    WEIGHTED("weighted"),
    RANDOM("random"),
    ROUND_ROBIN("round_robin"),

    ;

    public companion object {
        /** The mode of a compiled key; `weighted` when the key names no mode. */
        public fun of(key: String): PoolPick = entries.firstOrNull { it.key == key } ?: WEIGHTED
    }
}

/** How `near_player` picks its player (R-LOC-05). */
public enum class PlayerSelect(
    public val key: String,
) {
    RANDOM("random"),
    MOST_PLAYERS_AROUND("most_players_around"),
    FEWEST_RECENT_DROPS("fewest_recent_drops"),

    ;

    public companion object {
        /** The mode of a compiled key; `random` when the key names no mode. */
        public fun of(key: String): PlayerSelect = entries.firstOrNull { it.key == key } ?: RANDOM
    }
}

/** A circle `center, radius` or a rectangle `min..max` that `random_area` draws candidates from (R-LOC-03). */
public sealed interface AreaShape {
    public data class Circle(
        public val centerX: Int,
        public val centerZ: Int,
        public val radius: Int,
    ) : AreaShape

    public data class Rectangle(
        public val minX: Int,
        public val minZ: Int,
        public val maxX: Int,
        public val maxZ: Int,
    ) : AreaShape
}

/** An inclusive integer range of a `min..max` key: the ring of `near_player` or the offset of `caller`. */
public data class Range(
    public val min: Int,
    public val max: Int,
) {
    init {
        require(min <= max) { "an empty range: $min..$max" }
    }
}

// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.location

import java.util.concurrent.CompletableFuture

/** A position of a world; `y` is null when only the column matters. */
public data class Position(
    public val world: String,
    public val x: Int,
    public val y: Int?,
    public val z: Int,
)

/** A player a `near_player` provider may center on (R-LOC-05). */
public data class PlayerPosition(
    public val name: String,
    public val position: Position,
    /** The permissions of the player, as a `permission` key of the provider names them. */
    public val permissions: Set<String> = emptySet(),
    /** The key of `select: most_players_around`. */
    public val playersAround: Int = 0,
    /** The key of `select: fewest_recent_drops`. */
    public val recentDrops: Int = 0,
)

/** A column in play: one candidate of a search, before the checks of R-LOC-02. */
public data class Candidate(
    public val world: String,
    public val x: Int,
    public val z: Int,
)

/** A point that passed every check: the crate stands at `y` (R-LOC-07). */
public data class SampledLocation(
    public val world: String,
    public val x: Int,
    public val y: Int,
    public val z: Int,
    /** The biome of the column, for `announce` and the audit. */
    public val biome: String,
)

/** Where the crate of an active drop stands, the `separation` key of R-LOC-02. */
public data class ActiveDrop(
    public val world: String,
    public val x: Int,
    public val z: Int,
)

/**
 * An asynchronous view of the world the sampler reads (R-LOC-02). A query may answer on a server thread at any later
 * moment, so the sampler only chains futures; a query that fails rejects one candidate.
 */
public interface TerrainView {
    /** Whether the world is loaded and the provider may use it. */
    public fun isWorldAllowed(world: String): CompletableFuture<Boolean>

    /** Whether `x, z` is inside the world border. */
    public fun isInsideBorder(
        world: String,
        x: Int,
        z: Int,
    ): CompletableFuture<Boolean>

    /** The horizontal distance in blocks from the world spawn to `x, z`. */
    public fun distanceFromSpawn(
        world: String,
        x: Int,
        z: Int,
    ): CompletableFuture<Double>

    /** The top `MOTION_BLOCKING_NO_LEAVES` column of `x, z`; this query loads the chunk. */
    public fun surface(
        world: String,
        x: Int,
        z: Int,
    ): CompletableFuture<Surface>

    /** The height up to which a column must be open for `require_sky`. */
    public fun skyHeight(world: String): Int

    /** The id of the block at `x, y, z`. */
    public fun blockAt(
        world: String,
        x: Int,
        y: Int,
        z: Int,
    ): CompletableFuture<String>

    /** Check region flags at landing height, and land claims only when [avoidClaims] is set. */
    public fun canSpawnAt(
        world: String,
        x: Int,
        y: Int,
        z: Int,
        avoidClaims: Boolean = true,
    ): CompletableFuture<Boolean>

    /** How many players stand within `radius` blocks of `x, z`, the `players_min` check of R-LOC-02. */
    public fun playersAround(
        world: String,
        x: Int,
        z: Int,
        radius: Int,
    ): CompletableFuture<Int>

    /**
     * The players that `near_player` may center on (R-LOC-05): [permission] must hold when it is not null, and a
     * player of a world outside [worlds] is never offered.
     */
    public fun playersNear(
        world: String,
        permission: String?,
        worlds: List<String>,
    ): CompletableFuture<List<PlayerPosition>>
}

/**
 * The top `MOTION_BLOCKING_NO_LEAVES` block of a column: the crate stands at [topY] + 1 (R-LOC-07).
 *
 * @param block an id or a `#tag` that matches the top block, such as `water` or `#minecraft:leaves`
 * @param biome an id or a `#tag` that matches the biome, such as `minecraft:plains` or `#minecraft:is_forest`
 */
public data class Surface(
    public val topY: Int,
    public val block: String,
    public val biome: String,
)

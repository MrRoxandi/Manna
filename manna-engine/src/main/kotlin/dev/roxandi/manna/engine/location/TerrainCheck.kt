// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.location

import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletableFuture.completedFuture

/**
 * The checks of R-LOC-02 for one candidate column, in the order of the document:
 *
 * 1. the world is loaded and allowed;
 * 2. the candidate is inside the world border;
 * 3. the distance from the world spawn is at least `min_from_spawn`;
 * 4. the distance from another active drop is at least `separation` — no query;
 * 5. no player stands closer than `players_min`;
 * 6. the chunk loads and answers the top `MOTION_BLOCKING_NO_LEAVES` column;
 * 7. the checks of [ColumnCheck]: the biome, the relief, the block under the crate, the sky and the claim.
 *
 * Every check is a future composed onto the one before it, so a query the server has not answered yet keeps the search
 * waiting without blocking the thread that started it. A check runs only when every earlier one passed. A query that
 * failed rejects the candidate as [RejectionReason.CHUNK], a reason of its own, so a lost chunk is never mistaken for a
 * column the rules refused.
 *
 * @param avoid patterns that match no block under the crate, such as `water` or `#minecraft:leaves`
 * @param active the crates of active drops, for `separation`
 */
internal class TerrainCheck(
    terrain: TerrainView,
    private val rules: SamplerRequest,
    avoid: Set<String>,
    private val active: List<ActiveDrop>,
) {
    private val terrain: TerrainView = terrain
    private val column = ColumnCheck(terrain, rules, avoid)

    /** Checks [candidate]; [flat] tells whether the relief of the 3×3 square applies (`pool` skips it, R-LOC-04). */
    fun check(
        candidate: Candidate,
        flat: Boolean,
    ): CompletableFuture<CheckResult> {
        val world =
            terrain
                .isWorldAllowed(candidate.world)
                .guard()
                .thenApply<RejectionReason?> { allowed ->
                    when (allowed) {
                        null -> RejectionReason.CHUNK
                        true -> null
                        false -> RejectionReason.WORLD
                    }
                }
        val border =
            world.thenCompose { rejected -> after(rejected) { inside(candidate) } }
        val spawn =
            border.thenCompose { rejected -> after(rejected) { spawn(candidate) } }
        val separation = spawn.thenApply { rejected -> rejected ?: separation(candidate) }
        return separation.thenCompose { rejected ->
            rejected?.let(::rejected) ?: players(candidate, flat)
        }
    }

    private fun inside(candidate: Candidate): CompletableFuture<RejectionReason?> =
        terrain
            .isInsideBorder(candidate.world, candidate.x, candidate.z)
            .guard()
            .thenApply<RejectionReason?> { inside ->
                when (inside) {
                    null -> RejectionReason.CHUNK
                    true -> null
                    false -> RejectionReason.BORDER
                }
            }

    private fun spawn(candidate: Candidate): CompletableFuture<RejectionReason?> =
        terrain
            .distanceFromSpawn(candidate.world, candidate.x, candidate.z)
            .guard()
            .thenApply<RejectionReason?> { distance ->
                when {
                    distance == null -> RejectionReason.CHUNK
                    distance >= rules.minFromSpawn -> null
                    else -> RejectionReason.SPAWN
                }
            }

    /** R-LOC-02: closer than `separation` to the crate of an active drop is rejected before any query. */
    private fun separation(candidate: Candidate): RejectionReason? {
        val distance = rules.separation.toLong() * rules.separation
        val near =
            active.any { drop ->
                drop.world == candidate.world &&
                    squared(drop.x.toLong() - candidate.x, drop.z.toLong() - candidate.z) < distance
            }
        return if (near) RejectionReason.SEPARATION else null
    }

    /** R-LOC-02: a player closer than [SamplerRequest.playersMin] is refused before the chunk loads. */
    private fun players(
        candidate: Candidate,
        flat: Boolean,
    ): CompletableFuture<CheckResult> {
        if (rules.playersMin <= 0) return surface(candidate, flat)
        return terrain
            .playersAround(candidate.world, candidate.x, candidate.z, rules.playersMin)
            .guard()
            .thenCompose { around ->
                val rejected =
                    when {
                        around == null -> RejectionReason.CHUNK
                        around <= 0 -> null
                        else -> RejectionReason.PLAYERS
                    }
                onlyAfter(rejected) { surface(candidate, flat) }
            }
    }

    /** The surface query loads the chunk, then the checks of [ColumnCheck] chain from it. */
    private fun surface(
        candidate: Candidate,
        flat: Boolean,
    ): CompletableFuture<CheckResult> =
        terrain.surface(candidate.world, candidate.x, candidate.z).guard().thenCompose { surface ->
            if (surface == null) rejected(RejectionReason.CHUNK) else column.reject(candidate, surface, flat)
        }

    private fun after(
        rejected: RejectionReason?,
        rest: () -> CompletableFuture<RejectionReason?>,
    ): CompletableFuture<RejectionReason?> = rejected?.let { completedFuture(it) } ?: rest()

    private fun rejected(reason: RejectionReason): CompletableFuture<CheckResult> =
        completedFuture(CheckResult.Rejected(reason))

    private fun squared(
        dx: Long,
        dz: Long,
    ): Long = dx * dx + dz * dz
}

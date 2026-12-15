// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.location

import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletableFuture.completedFuture

/**
 * The checks of R-LOC-02 of one loaded column, in the order of the document: the biome, the relief of the 3×3 square,
 * the block under the crate, the sky and the claim. Each check is composed onto the one before it and runs only when
 * every earlier one passed; the first failure is the [CheckResult.Rejected] the search counts.
 *
 * @param avoid patterns that match no block under the crate, such as `water` or `#minecraft:leaves`
 */
internal class ColumnCheck(
    private val terrain: TerrainView,
    private val rules: SamplerRequest,
    private val avoid: Set<String>,
) {
    /** The point of [candidate] with the loaded [column], or the first check that rejects it. */
    fun reject(
        candidate: Candidate,
        column: Surface,
        flat: Boolean,
    ): CompletableFuture<CheckResult> {
        val biome =
            completedFuture<CheckResult?>(null)
                .thenCompose { onlyAfter(biome(column)) { relief(candidate, column, flat) } }
        val block = biome.thenCompose { result -> next(result) { block(column) } }
        val sky = block.thenCompose { result -> next(result) { sky(candidate, column) } }
        return sky.thenCompose { result -> next(result) { claim(candidate, column) } }
    }

    private fun biome(surface: Surface): RejectionReason? {
        val allowed = rules.biomes?.contains(surface.biome)
        return if (allowed == false || surface.biome in rules.biomesExclude) RejectionReason.BIOME else null
    }

    /** The relief of the 3×3 square: the highest column minus the lowest may not exceed `flat`. */
    private fun relief(
        candidate: Candidate,
        column: Surface,
        flat: Boolean,
    ): CompletableFuture<CheckResult> {
        if (!flat) return passed(candidate, column)
        val neighbours =
            NEIGHBOURS.map { (dx, dz) ->
                terrain.surface(candidate.world, candidate.x + dx, candidate.z + dz).guard()
            }
        return neighbours
            .fold(completedFuture(emptyList<Int?>())) { tops, next ->
                tops.thenCompose { all -> next.thenApply { all + it?.topY } }
            }.thenApply { tops ->
                val heights = tops.map { it ?: column.topY }
                if (heights.max() > heights.min() + rules.flat) {
                    CheckResult.Rejected(RejectionReason.FLAT)
                } else {
                    CheckResult.Passed(location(candidate, column))
                }
            }
    }

    private fun block(surface: Surface): CompletableFuture<CheckResult> =
        completedFuture(if (surface.block in avoid) CheckResult.Rejected(RejectionReason.BLOCK) else null)

    private fun sky(
        candidate: Candidate,
        column: Surface,
    ): CompletableFuture<CheckResult> {
        val height = terrain.skyHeight(candidate.world)
        return when {
            !rules.requireSky -> {
                passed(candidate, column)
            }

            column.topY + 1 >= height -> {
                passed(candidate, column)
            }

            else -> {
                terrain
                    .blockAt(candidate.world, candidate.x, height - 1, candidate.z)
                    .guard()
                    .thenApply { below ->
                        when (below) {
                            null -> RejectionReason.CHUNK
                            AIR -> null
                            else -> RejectionReason.SKY
                        }
                    }.thenCompose { onlyAfter(it) { passed(candidate, column) } }
            }
        }
    }

    private fun claim(
        candidate: Candidate,
        column: Surface,
    ): CompletableFuture<CheckResult> =
        terrain
            .canSpawnAt(candidate.world, candidate.x, column.topY + 1, candidate.z, rules.avoidClaims)
            .guard()
            .thenApply { allowed ->
                when (allowed) {
                    null -> RejectionReason.CHUNK
                    true -> null
                    false -> RejectionReason.CLAIM
                }
            }.thenCompose { onlyAfter(it) { passed(candidate, column) } }

    private fun passed(
        candidate: Candidate,
        surface: Surface,
    ): CompletableFuture<CheckResult> = completedFuture(CheckResult.Passed(location(candidate, surface)))

    /** The next check after [result]: a rejection stands, a pass goes on. A null result is a pass too. */
    private fun next(
        result: CheckResult?,
        rest: () -> CompletableFuture<CheckResult>,
    ): CompletableFuture<CheckResult> = if (result is CheckResult.Rejected) completedFuture(result) else rest()

    private fun location(
        candidate: Candidate,
        surface: Surface,
    ): SampledLocation = SampledLocation(candidate.world, candidate.x, surface.topY + 1, candidate.z, surface.biome)

    private companion object {
        const val AIR = "minecraft:air"
        val NEIGHBOURS = listOf(-1 to -1, 0 to -1, 1 to -1, -1 to 0, 1 to 0, -1 to 1, 0 to 1, 1 to 1)
    }
}

/**
 * The next check of a chain: a rejection is named at once, and a check that has not answered yet keeps the chain
 * waiting instead of blocking the calling thread.
 */
internal fun onlyAfter(
    rejected: RejectionReason?,
    rest: () -> CompletableFuture<CheckResult>,
): CompletableFuture<CheckResult> = rejected?.let { completedFuture(CheckResult.Rejected(it)) } ?: rest()

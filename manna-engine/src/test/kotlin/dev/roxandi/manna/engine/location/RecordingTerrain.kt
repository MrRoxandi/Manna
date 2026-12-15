// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.location

import dev.roxandi.manna.testkit.FakeTerrain
import java.util.concurrent.CompletableFuture

/**
 * A [TerrainView] over the [FakeTerrain] of the testkit: heights and biomes come from the fake, and everything the fake
 * cannot answer — the world, the border, the spawn, the claims, the sky, the players — is what a test configured.
 *
 * A column without a height is a chunk that did not load: [FakeTerrain.height] stays null there, and the view answers
 * with a failed future so the sampler counts that candidate as [RejectionReason.CHUNK].
 *
 * A surface is answered at once unless [deferred] says otherwise: then it answers only when the test completes the
 * future, the way `getChunkAtAsync` answers on a later tick. That is the pending answer the sampler has to wait for
 * without blocking the caller.
 */
class RecordingTerrain(
    private val fake: FakeTerrain = FakeTerrain(),
    /** The worlds that are loaded and allowed. */
    private val allowed: Set<String> = setOf(WORLD),
) : TerrainView {
    /** The default height of a column the test did not configure; null leaves the column unloaded. */
    var height: Int? = 64

    /** The biome of a column the test did not configure. */
    var biome: String = "minecraft:plains"

    /** Blocks under the surface, such as `water` or `#minecraft:leaves`. */
    val fluids: MutableMap<Pair<Int, Int>, String> = HashMap()

    /** The heights [surface] answers with; a test may set one, such as a corner of the relief. */
    val heights: MutableMap<Pair<Int, Int>, Int> = HashMap()

    /** The columns [surface] was asked for, in order. */
    val surfaces: MutableList<Pair<Int, Int>> = ArrayList()

    /** The blocks above the surface, such as a roof at the sky height. */
    val blocks: MutableMap<Triple<Int, Int, Int>, String> = HashMap()

    /** The claims that do not allow a drop. */
    val claims: MutableSet<Pair<Int, Int>> = HashSet()

    /** The players the world offers to `near_player`. */
    val players: MutableList<PlayerPosition> = ArrayList()

    /** How many players stand within the `players_min` radius of a column. */
    var playersAround: (Int, Int) -> Int = { _, _ -> 0 }

    /** The height at which the sky begins. */
    var sky: Int = 320

    /** The radius of the border. */
    var border: Double = 30_000_000.0

    /** The distance from the spawn, or null to measure from the center of the world. */
    var spawnDistance: ((Int, Int) -> Double)? = null

    /** The queries asked, in order, for a test that checks which checks ran. */
    val asked: MutableList<String> = ArrayList()

    /** The queries that answer with a failed future, by the name they are recorded as in [asked]. */
    val failures: MutableSet<String> = HashSet()

    /** Answers every surface with a future the test completes itself, instead of at once. */
    var deferred: Boolean = false

    /** The surfaces still pending when [deferred] is set, in the order they were asked. */
    val pending: MutableList<CompletableFuture<Surface>> = ArrayList()

    /** The permission and the worlds each `near_player` query asked with. */
    val nearQueries: MutableList<Pair<String?, List<String>>> = ArrayList()

    /** Puts [block] under the column `x, z`. */
    fun fluidAt(
        x: Int,
        z: Int,
        block: String,
    ): RecordingTerrain = apply { fluids[x to z] = block }

    override fun isWorldAllowed(world: String): CompletableFuture<Boolean> = answered("world") { world in allowed }

    override fun isInsideBorder(
        world: String,
        x: Int,
        z: Int,
    ): CompletableFuture<Boolean> = answered("border") { Math.hypot(x.toDouble(), z.toDouble()) <= border }

    override fun distanceFromSpawn(
        world: String,
        x: Int,
        z: Int,
    ): CompletableFuture<Double> =
        answered("spawn") {
            spawnDistance?.invoke(x, z)
                ?: Math.hypot(x.toDouble(), z.toDouble())
        }

    override fun surface(
        world: String,
        x: Int,
        z: Int,
    ): CompletableFuture<Surface> {
        asked += "surface"
        surfaces += x to z
        val top = heights[x to z] ?: fake.height(x, z) ?: height
        return when {
            "surface" in failures -> {
                CompletableFuture.failedFuture(IllegalStateException("the surface query failed"))
            }

            deferred -> {
                val future = CompletableFuture<Surface>()
                pending += future
                future
            }

            top == null -> {
                CompletableFuture.failedFuture(IllegalStateException("the chunk of $x, $z is not loaded"))
            }

            else -> {
                CompletableFuture.completedFuture(answer(top, x, z))
            }
        }
    }

    /** The height [surface] answers for `x, z` when a deferred future is completed. */
    fun heightAt(
        x: Int,
        z: Int,
    ): Int? = heights[x to z] ?: fake.height(x, z) ?: height

    /** The surface [surface] answers for `x, z`. */
    fun surfaceAt(
        x: Int,
        z: Int,
    ): Surface {
        val top = heightAt(x, z) ?: error("the chunk of $x, $z is not loaded")
        return answer(top, x, z)
    }

    private fun answer(
        top: Int,
        x: Int,
        z: Int,
    ): Surface = Surface(top, fluids[x to z] ?: "minecraft:grass_block", fake.biome(x, z) ?: biome)

    override fun skyHeight(world: String): Int = sky

    override fun blockAt(
        world: String,
        x: Int,
        y: Int,
        z: Int,
    ): CompletableFuture<String> = answered("block") { fake.fluid(x, y, z) ?: blocks[Triple(x, y, z)] ?: AIR }

    override fun canSpawnAt(
        world: String,
        x: Int,
        y: Int,
        z: Int,
        avoidClaims: Boolean,
    ): CompletableFuture<Boolean> = answered("claim") { !avoidClaims || (x to z) !in claims }

    override fun playersAround(
        world: String,
        x: Int,
        z: Int,
        radius: Int,
    ): CompletableFuture<Int> = answered("players") { playersAround(x, z) }

    override fun playersNear(
        world: String,
        permission: String?,
        worlds: List<String>,
    ): CompletableFuture<List<PlayerPosition>> =
        answered("near") {
            nearQueries += permission to worlds
            players.filter { player ->
                player.position.world in worlds &&
                    (permission == null || permission in player.permissions)
            }
        }

    private fun <T> answered(
        query: String,
        value: () -> T,
    ): CompletableFuture<T> {
        asked += query
        if (query in failures) return CompletableFuture.failedFuture(IllegalStateException("the $query query failed"))
        return CompletableFuture.completedFuture(value())
    }

    companion object {
        const val WORLD: String = "world"
        const val AIR: String = "minecraft:air"
    }
}

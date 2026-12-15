// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.location

import dev.roxandi.manna.core.protection.Protections
import dev.roxandi.manna.core.runtime.RuntimeScheduler
import dev.roxandi.manna.engine.location.PlayerPosition
import dev.roxandi.manna.engine.location.Position
import dev.roxandi.manna.engine.location.Surface
import dev.roxandi.manna.engine.location.TerrainView
import org.bukkit.HeightMap
import org.bukkit.Location
import org.bukkit.Server
import org.bukkit.entity.Player
import java.util.concurrent.CompletableFuture
import kotlin.math.hypot

/**
 * The world of Paper as the sampler reads it (R-LOC-02). Chunks load with `getChunkAtAsync`, so a column of an
 * unloaded chunk answers later on the main thread; every other question reads what is already loaded. A point
 * that a protection bridge refuses is a claim (R-BRG-04).
 */
internal class PaperTerrainView(
    private val server: Server,
    private val scheduler: RuntimeScheduler,
    private val allowed: Set<String>? = null,
    private val protections: Protections = Protections(),
) : TerrainView {
    override fun isWorldAllowed(world: String): CompletableFuture<Boolean> =
        done(server.getWorld(world) != null && (allowed == null || world in allowed))

    override fun isInsideBorder(
        world: String,
        x: Int,
        z: Int,
    ): CompletableFuture<Boolean> =
        done(server.getWorld(world)?.let { it.worldBorder.isInside(Location(it, x + HALF, 0.0, z + HALF)) } == true)

    override fun distanceFromSpawn(
        world: String,
        x: Int,
        z: Int,
    ): CompletableFuture<Double> {
        val spawn = server.getWorld(world)?.spawnLocation ?: return done(0.0)
        return done(hypot(x - spawn.x, z - spawn.z))
    }

    override fun surface(
        world: String,
        x: Int,
        z: Int,
    ): CompletableFuture<Surface> {
        val bukkit =
            server.getWorld(world) ?: return CompletableFuture.failedFuture(IllegalStateException("no world $world"))
        return bukkit.getChunkAtAsync(x shr CHUNK_SHIFT, z shr CHUNK_SHIFT).thenCompose {
            scheduler.readAt(Location(bukkit, x + HALF, 0.0, z + HALF)) {
                val top = bukkit.getHighestBlockAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES)
                Surface(top.y, top.type.key.toString(), bukkit.getBiome(x, top.y, z).key.toString())
            }
        }
    }

    override fun skyHeight(world: String): Int = server.getWorld(world)?.maxHeight ?: 0

    override fun blockAt(
        world: String,
        x: Int,
        y: Int,
        z: Int,
    ): CompletableFuture<String> =
        server.getWorld(world)?.let { level ->
            scheduler.readAt(Location(level, x + HALF, y.toDouble(), z + HALF)) {
                level
                    .getBlockAt(x, y, z)
                    .type.key
                    .toString()
            }
        } ?: CompletableFuture.failedFuture(IllegalStateException("no world $world"))

    override fun canSpawnAt(
        world: String,
        x: Int,
        y: Int,
        z: Int,
        avoidClaims: Boolean,
    ): CompletableFuture<Boolean> {
        val level = server.getWorld(world) ?: return done(true)
        val at = Location(level, x + HALF, y.toDouble(), z + HALF)
        return scheduler.readAt(at) { protections.canSpawn(at, avoidClaims) }
    }

    override fun playersAround(
        world: String,
        x: Int,
        z: Int,
        radius: Int,
    ): CompletableFuture<Int> =
        players(null).thenApply { all ->
            all.count { it.world == world && hypot(it.at.x - x, it.at.z - z) <= radius }
        }

    override fun playersNear(
        world: String,
        permission: String?,
        worlds: List<String>,
    ): CompletableFuture<List<PlayerPosition>> =
        players(permission).thenApply { snapshots ->
            val online = snapshots.filter { worlds.isEmpty() || it.world in worlds }
            online
                .filter { it.allowed }
                .map { player ->
                    val at = player.at
                    PlayerPosition(
                        name = player.name,
                        position = Position(player.world, at.blockX, at.blockY, at.blockZ),
                        permissions = setOfNotNull(permission),
                        playersAround =
                            online.count {
                                it !== player && it.world == player.world && it.at.distance(at) <= AROUND
                            },
                    )
                }
        }

    private fun players(permission: String?): CompletableFuture<List<Sample>> {
        val read = { player: Player ->
            val at = player.location
            Sample(player.name, at.world.name, at.toVector(), permission == null || player.hasPermission(permission))
        }
        return scheduler.readPlayers(read)
    }

    private companion object {
        const val CHUNK_SHIFT = 4
        const val HALF = 0.5

        /** The radius of `select: most_players_around`. */
        const val AROUND = 64.0
    }
}

private fun <T> done(value: T): CompletableFuture<T> = CompletableFuture.completedFuture(value)

private class Sample(
    val name: String,
    val world: String,
    val at: org.bukkit.util.Vector,
    val allowed: Boolean,
)

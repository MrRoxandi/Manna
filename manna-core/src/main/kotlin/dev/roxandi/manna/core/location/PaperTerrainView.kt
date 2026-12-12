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
import org.bukkit.World
import java.util.concurrent.CompletableFuture
import kotlin.math.hypot

/**
 * The world of Paper as the sampler reads it (R-LOC-02). Chunks load with `getChunkAtAsync`, so a column of an
 * unloaded chunk answers later on the main thread; every other question reads what is already loaded. A point
 * that a protection bridge refuses is a claim (R-BRG-04).
 */
internal class PaperTerrainView(
    private val server: Server,
    private val allowed: Set<String>? = null,
    private val protections: Protections = Protections(),
    private val scheduler: RuntimeScheduler? = null,
) : TerrainView {
    override fun isWorldAllowed(world: String): CompletableFuture<Boolean> =
        done(server.getWorld(world) != null && (allowed == null || world in allowed))

    override fun isInsideBorder(
        world: String,
        x: Int,
        z: Int,
    ): CompletableFuture<Boolean> =
        done(world(world)?.let { it.worldBorder.isInside(Location(it, x + HALF, 0.0, z + HALF)) } == true)

    override fun distanceFromSpawn(
        world: String,
        x: Int,
        z: Int,
    ): CompletableFuture<Double> {
        val spawn = world(world)?.spawnLocation ?: return done(0.0)
        return done(hypot(x - spawn.x, z - spawn.z))
    }

    override fun surface(
        world: String,
        x: Int,
        z: Int,
    ): CompletableFuture<Surface> {
        val bukkit = world(world) ?: return CompletableFuture.failedFuture(IllegalStateException("no world $world"))
        return bukkit.getChunkAtAsync(x shr CHUNK_SHIFT, z shr CHUNK_SHIFT).thenCompose {
            readAt(Location(bukkit, x + HALF, 0.0, z + HALF)) {
                val top = bukkit.getHighestBlockAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES)
                Surface(top.y, top.type.key.toString(), bukkit.getBiome(x, top.y, z).key.toString())
            }
        }
    }

    override fun skyHeight(world: String): Int = world(world)?.maxHeight ?: 0

    override fun blockAt(
        world: String,
        x: Int,
        y: Int,
        z: Int,
    ): CompletableFuture<String> =
        world(world)?.let { level ->
            readAt(Location(level, x + HALF, y.toDouble(), z + HALF)) {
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
        return readAt(at) { protections.canSpawn(at, avoidClaims) }
    }

    override fun playersAround(
        world: String,
        x: Int,
        z: Int,
        radius: Int,
    ): CompletableFuture<Int> =
        done(
            world(world)?.players.orEmpty().count { hypot(it.location.x - x, it.location.z - z) <= radius },
        )

    override fun playersNear(
        world: String,
        permission: String?,
        worlds: List<String>,
    ): CompletableFuture<List<PlayerPosition>> {
        val online = server.onlinePlayers.filter { worlds.isEmpty() || it.world.name in worlds }
        return done(
            online
                .filter { permission == null || it.hasPermission(permission) }
                .map { player ->
                    val at = player.location
                    PlayerPosition(
                        name = player.name,
                        position = Position(at.world.name, at.blockX, at.blockY, at.blockZ),
                        permissions = setOfNotNull(permission),
                        playersAround =
                            online.count {
                                it != player && it.world == player.world && it.location.distance(at) <= AROUND
                            },
                    )
                },
        )
    }

    private fun world(name: String): World? = server.getWorld(name)

    private fun <T> readAt(
        at: Location,
        read: () -> T,
    ): CompletableFuture<T> = scheduler?.readAt(at, read) ?: done(read())

    private companion object {
        const val CHUNK_SHIFT = 4
        const val HALF = 0.5

        /** The radius of `select: most_players_around`. */
        const val AROUND = 64.0
    }
}

private fun <T> done(value: T): CompletableFuture<T> = CompletableFuture.completedFuture(value)

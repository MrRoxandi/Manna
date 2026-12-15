// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.carrier

import dev.roxandi.manna.core.runtime.RuntimeScheduler
import org.bukkit.Location
import org.bukkit.Particle
import org.bukkit.World
import org.bukkit.entity.Entity
import org.bukkit.plugin.Plugin

/** What the carriers ask of the world: spawning, chunk tickets and particles. Paper does it; a test may record it. */
internal interface CarrierWorld {
    fun <T : Entity> spawn(
        location: Location,
        type: Class<T>,
        init: (T) -> Unit,
    ): T

    /** Takes ([held]) or returns the plugin ticket that keeps the chunk loaded (R-DROP-04). */
    fun hold(
        world: World,
        chunkX: Int,
        chunkZ: Int,
        held: Boolean,
    )

    /** Shows [count] [particle]s at [location] to the players within [viewDistance] blocks (R-CAR-07). */
    fun particles(
        location: Location,
        particle: Particle,
        count: Int,
        viewDistance: Int,
    )
}

/** The world of a Paper server. */
internal class PaperCarrierWorld(
    private val plugin: Plugin,
    private val scheduler: RuntimeScheduler,
) : CarrierWorld {
    override fun <T : Entity> spawn(
        location: Location,
        type: Class<T>,
        init: (T) -> Unit,
    ): T = location.world.spawn(location, type) { init(it) }

    override fun hold(
        world: World,
        chunkX: Int,
        chunkZ: Int,
        held: Boolean,
    ) {
        if (held) {
            world.addPluginChunkTicket(
                chunkX,
                chunkZ,
                plugin,
            )
        } else {
            world.removePluginChunkTicket(chunkX, chunkZ, plugin)
        }
    }

    override fun particles(
        location: Location,
        particle: Particle,
        count: Int,
        viewDistance: Int,
    ) {
        val range = viewDistance.toDouble() * viewDistance
        location.world.players.forEach { player ->
            scheduler.forPlayer(player) {
                if (player.world == location.world && player.location.distanceSquared(location) <= range) {
                    player.spawnParticle(particle, location, count)
                }
            }
        }
    }
}

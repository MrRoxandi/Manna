// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.core.runtime

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.event.MannaDropNearbyDeathEvent
import dev.roxandi.manna.engine.despawn.DespawnCheck
import dev.roxandi.manna.engine.despawn.DespawnEvaluator
import dev.roxandi.manna.engine.despawn.DespawnWatch
import dev.roxandi.manna.engine.machine.DropInput
import dev.roxandi.quill.core.Clock
import org.bukkit.Server
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.entity.PlayerDeathEvent
import org.bukkit.event.world.ChunkUnloadEvent
import kotlin.math.floor

/**
 * The periodic check of one drop, every `checks.period` (ARCHITECTURE section 6): the players near it go to the
 * machine, then the `despawn` rules are evaluated (R-DESP-01, R-DESP-02). The `when` of a rule is false until the
 * conditions run on the server (P1-07, Q-30).
 */
internal class DropChecks(
    private val server: Server,
    private val manager: DropManager,
    private val clock: Clock,
    private val sample: () -> List<PlayerFact>?,
    private val global: (() -> Unit) -> Unit,
    private val events: PaperDropEvents? = null,
    private val condition: (String, ActiveDrop) -> Boolean = { _, _ -> false },
) : Listener {
    private val watches = HashMap<DropId, DespawnWatch>()

    fun check(id: DropId) {
        val drop = manager.find(id)
        if (drop == null) {
            watches -= id
            return
        }
        val now = clock.nowMillis
        val distances = distances(drop)
        val radius = radius(drop)
        manager.input(id, DropInput.PlayersNear(distances.filterValues { it <= radius }, now))
        val state = drop.state
        val steps = drop.context.revealSteps.size
        val check =
            DespawnCheck(
                now = now,
                phase = state.phase,
                createdAt = state.createdAt,
                nearest = distances.values.minOrNull(),
                empty = drop.loot != null && state.nextStep >= steps && state.revealedSlots.isEmpty(),
            )
        val result = DespawnEvaluator.evaluate(drop.type.despawn, check, watches[id]) { condition(it, drop) }
        watches[id] = result.watch
        if (result.reason == null && manager.find(id) === drop) events?.proximity(drop, distances)
        result.reason?.let {
            watches -= id
            manager.stop(id, it)
        }
    }

    // R-DESP-02: with `on_chunk_unload: despawn` the chunk is not held, and its unload ends the drop.
    @EventHandler
    fun onChunkUnload(event: ChunkUnloadEvent) {
        val chunk = event.chunk
        val world = chunk.world.name
        val x = chunk.x
        val z = chunk.z
        global {
            manager.drops
                .filter { it.context.rules.chunkUnloadDespawns && it.point.world == world }
                .filter {
                    (floor(it.point.x).toInt() shr CHUNK_SHIFT) == x &&
                        (floor(it.point.z).toInt() shr CHUNK_SHIFT) == z
                }.forEach { manager.input(it.id, DropInput.ChunkUnloaded(clock.nowMillis)) }
        }
    }

    @EventHandler
    fun onNearbyDeath(event: PlayerDeathEvent) {
        val dispatcher = events ?: return
        if (MannaDropNearbyDeathEvent.getHandlerList().registeredListeners.isEmpty()) return
        val location = event.entity.location
        val world = location.world.name
        val player = event.entity.name
        val killer = event.entity.killer?.name
        val x = location.x
        val y = location.y
        val z = location.z
        global {
            manager.drops
                .filter { drop ->
                    val point = drop.point
                    point.world == world &&
                        distance(point.x - x, point.y - y, point.z - z) <= PaperDropEvents.NEAR_RADIUS
                }.forEach { dispatcher.nearbyDeath(it, player, killer) }
        }
    }

    private fun distances(drop: ActiveDrop): Map<String, Double> {
        val point = drop.point
        sample()?.let { players ->
            return players.filter { it.world == point.world }.associate {
                it.name to distance(it.x - point.x, it.y - point.y, it.z - point.z)
            }
        }
        val world = server.getWorld(point.world)
        return world?.players.orEmpty().associate { player ->
            val at = player.location
            player.name to distance(at.x - point.x, at.y - point.y, at.z - point.z)
        }
    }

    private fun distance(
        dx: Double,
        dy: Double,
        dz: Double,
    ) = Math.sqrt(dx * dx + dy * dy + dz * dz)

    // The players the machine follows: its `player_enter{r}` radii and the radius of the opening.
    private fun radius(drop: ActiveDrop): Double =
        (drop.context.playerRadii + drop.context.rules.opening.radius).maxOrNull()?.toDouble() ?: 0.0

    private companion object {
        const val CHUNK_SHIFT = 4
    }
}

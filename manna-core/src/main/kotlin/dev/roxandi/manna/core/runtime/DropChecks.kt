package dev.roxandi.manna.core.runtime

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.engine.despawn.DespawnCheck
import dev.roxandi.manna.engine.despawn.DespawnEvaluator
import dev.roxandi.manna.engine.despawn.DespawnWatch
import dev.roxandi.manna.engine.machine.DropInput
import dev.roxandi.quill.core.Clock
import org.bukkit.Server
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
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
        result.reason?.let {
            watches -= id
            manager.stop(id, it)
        }
    }

    // R-DESP-02: with `on_chunk_unload: despawn` the chunk is not held, and its unload ends the drop.
    @EventHandler
    fun onChunkUnload(event: ChunkUnloadEvent) {
        val chunk = event.chunk
        manager.drops
            .filter { it.context.rules.chunkUnloadDespawns && it.point.world == chunk.world.name }
            .filter {
                (floor(it.point.x).toInt() shr CHUNK_SHIFT) == chunk.x &&
                    (floor(it.point.z).toInt() shr CHUNK_SHIFT) == chunk.z
            }.forEach { manager.input(it.id, DropInput.ChunkUnloaded(clock.nowMillis)) }
    }

    private fun distances(drop: ActiveDrop): Map<String, Double> {
        val world = server.getWorld(drop.point.world) ?: return emptyMap()
        val point = drop.point
        return world.players.associate { player ->
            val at = player.location
            val dx = at.x - point.x
            val dy = at.y - point.y
            val dz = at.z - point.z
            player.name to Math.sqrt(dx * dx + dy * dy + dz * dz)
        }
    }

    // The players the machine follows: its `player_enter{r}` radii and the radius of the opening.
    private fun radius(drop: ActiveDrop): Double =
        (drop.context.playerRadii + drop.context.rules.opening.radius).maxOrNull()?.toDouble() ?: 0.0

    private companion object {
        const val CHUNK_SHIFT = 4
    }
}

// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.guard

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.registry.MobProviders
import dev.roxandi.manna.core.runtime.ActiveDrop
import dev.roxandi.manna.core.runtime.IntentApplier
import dev.roxandi.manna.engine.machine.DropInput
import dev.roxandi.manna.engine.machine.DropPhase
import dev.roxandi.manna.engine.machine.Intent
import org.bukkit.Location
import org.bukkit.NamespacedKey
import org.bukkit.Server
import org.bukkit.entity.Entity
import org.bukkit.entity.EntityType
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.entity.EntityRemoveEvent
import org.bukkit.event.world.EntitiesLoadEvent
import org.bukkit.persistence.PersistentDataType
import java.util.UUID
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The guards of the drops (R-BRG-05): the mobs of `spawn_mob`, tagged with `manna:guard` and counted until they die or
 * are removed. A mob of an unloaded chunk still counts.
 */
@Suppress("TooManyFunctions") // one handler per event, one maker per kind of mob
internal class Guards(
    private val server: Server,
    private val mobs: MobProviders,
    private val find: (DropId) -> ActiveDrop?,
    private val warn: (String) -> Unit,
    private val region: (Location, () -> Unit) -> Unit = { _, work -> work() },
    private val onCoordinator: (() -> Unit) -> Unit = { it() },
) : IntentApplier,
    Listener {
    private val living = HashMap<DropId, HashSet<UUID>>()
    private val warned = HashSet<String>()

    fun alive(id: DropId): Int = living[id]?.size ?: 0

    /** Spawns [count] mobs on a circle of [radius] around [center]: a bridge `mythic` or a vanilla `type`. */
    fun spawn(
        id: DropId,
        center: Location,
        mythic: String?,
        type: String?,
        count: Int,
        radius: Int,
    ) {
        val make = maker(mythic, type) ?: return
        region(center) {
            val ids = ArrayList<UUID>()
            repeat(count) { index ->
                val angle = 2 * PI * index / count
                val at = center.clone().add(radius * cos(angle), 0.0, radius * sin(angle))
                // Out of a slope or a wall, but never far from the crate.
                repeat(CLIMB) { if (at.block.type.isSolid) at.add(0.0, 1.0, 0.0) }
                val mob = make(at)
                if (mob == null) {
                    warnOnce("the mob ${mythic ?: type} does not exist")
                    return@repeat
                }
                mob.persistentDataContainer.set(KEY, PersistentDataType.STRING, id.value)
                ids += mob.uniqueId
            }
            onCoordinator { living.getOrPut(id) { HashSet() } += ids }
        }
    }

    private fun maker(
        mythic: String?,
        type: String?,
    ): ((Location) -> Entity?)? = if (mythic != null) mythicMob(mythic) else vanillaMob(type)

    private fun mythicMob(id: String): ((Location) -> Entity?)? {
        val provider = mobs["mythicmobs"]
        if (provider == null) warnOnce("MN-BRG-001: spawn_mob{mythic} needs the MythicMobs bridge")
        return provider?.let { { at -> it.spawn(id, at) } }
    }

    private fun vanillaMob(type: String?): ((Location) -> Entity?)? {
        val vanilla = EntityType.entries.firstOrNull { it.name.equals(type?.removePrefix("minecraft:"), true) }
        if (vanilla?.isSpawnable != true) {
            warnOnce("the mob $type does not exist")
            return null
        }
        return { at -> at.world.spawnEntity(at, vanilla) }
    }

    /** Ends the lock of the guarded drops whose guards are gone; the machine waits out the lock time itself. */
    fun sweep(
        drops: Collection<ActiveDrop>,
        now: Long,
        input: (DropId, DropInput) -> Unit,
    ) {
        drops
            .filter { it.state.phase == DropPhase.LANDED && !it.state.unlocked }
            .filter { it.type.phases.landed.lockUntilGuardsDead && alive(it.id) == 0 && loaded(it) }
            .forEach { input(it.id, DropInput.GuardsDead(now)) }
    }

    // Guards that are not loaded after a restart are not known yet, so nothing is decided about them.
    private fun loaded(drop: ActiveDrop): Boolean {
        val point = drop.point
        return server.getWorld(point.world)?.isChunkLoaded(point.x.toInt() shr CHUNK, point.z.toInt() shr CHUNK) == true
    }

    override fun apply(
        drop: ActiveDrop,
        intents: List<Intent>,
    ) {
        if (Intent.Cleanup !in intents) return
        val ids = living.remove(drop.id).orEmpty()
        val point = drop.point
        val world = server.getWorld(point.world) ?: return
        region(Location(world, point.x, point.y, point.z)) {
            ids.mapNotNull(server::getEntity).forEach {
                if (drop.type.phases.landed.despawnGuards) it.remove() else it.persistentDataContainer.remove(KEY)
            }
        }
    }

    /** Counts the guards among [entities]; one of a drop that is gone is removed. */
    fun adopt(entities: Collection<Entity>) {
        entities.forEach { entity ->
            val id = entity.persistentDataContainer.get(KEY, PersistentDataType.STRING)?.let(::DropId)
            if (id != null) {
                if (find(id) == null) entity.remove() else living.getOrPut(id) { HashSet() } += entity.uniqueId
            }
        }
    }

    @EventHandler
    fun onLoad(event: EntitiesLoadEvent) {
        onCoordinator { adopt(event.entities) }
    }

    @EventHandler
    fun onRemove(event: EntityRemoveEvent) {
        if (event.cause == EntityRemoveEvent.Cause.UNLOAD) return
        val id = event.entity.uniqueId
        onCoordinator { living.values.forEach { it -= id } }
    }

    private fun warnOnce(message: String) {
        if (warned.add(message)) warn(message)
    }

    companion object {
        val KEY = NamespacedKey("manna", "guard")
        private const val CLIMB = 3
        private const val CHUNK = 4
    }
}

// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.container

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.core.runtime.ActiveDrop
import dev.roxandi.quill.core.SeededRandom
import org.bukkit.Location
import org.bukkit.Server
import org.bukkit.entity.Item
import org.bukkit.util.Vector
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** R-REV-20: the entity represents an untaken slot; only the normal take path releases its stack. */
internal class ScatteredItems(
    private val server: Server,
    private val items: ItemResolver,
) {
    data class Target(
        val drop: DropId,
        val slot: Int,
        val index: Int,
    )

    private val targets = ConcurrentHashMap<UUID, Target>()
    private val entities = ConcurrentHashMap<DropId, ConcurrentHashMap<Int, Item>>()

    operator fun get(item: Item): Target? = targets[item.uniqueId]

    fun put(
        drop: ActiveDrop,
        slot: Int,
        index: Int,
    ) {
        val loot = drop.loot?.items?.getOrNull(index)
        val point = drop.point
        val world = server.getWorld(point.world) ?: return
        val slots = entities.getOrPut(drop.id) { ConcurrentHashMap() }
        if (loot == null || slots.containsKey(slot) || index in drop.takenBy) return
        val at = Location(world, point.x, point.y, point.z)
        val angle = SeededRandom(drop.seed).fork(index.toLong()).nextDouble() * 2 * PI
        val speed = (drop.type.reveal.scatterSpread ?: DEFAULT_SPREAD) / TICKS_PER_SECOND
        val item = world.dropItem(at, LootItems.stack(drop.id.value, loot, items))
        item.isPersistent = false
        item.isInvulnerable = true
        item.velocity = Vector(cos(angle) * speed, speed, sin(angle) * speed)
        slots[slot] = item
        targets[item.uniqueId] = Target(drop.id, slot, index)
    }

    fun remove(
        id: DropId,
        slot: Int,
    ): Item? {
        val item = entities[id]?.remove(slot) ?: return null
        targets.remove(item.uniqueId)
        return item
    }

    fun close(id: DropId) {
        entities.remove(id)?.values?.forEach {
            targets.remove(it.uniqueId)
            it.remove()
        }
    }

    fun clear() = entities.keys.toList().forEach(::close)

    private companion object {
        const val DEFAULT_SPREAD = 8
        const val TICKS_PER_SECOND = 20.0
    }
}

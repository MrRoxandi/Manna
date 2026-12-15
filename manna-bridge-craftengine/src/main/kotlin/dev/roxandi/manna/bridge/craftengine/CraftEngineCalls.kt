// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.craftengine

import net.momirealms.craftengine.bukkit.api.CraftEngineFurniture
import net.momirealms.craftengine.bukkit.api.CraftEngineItems
import net.momirealms.craftengine.bukkit.api.event.FurnitureInteractEvent
import net.momirealms.craftengine.core.util.Key
import org.bukkit.Location
import org.bukkit.NamespacedKey
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType

/** The calls into CraftEngine; a test gives its own, as the classes of CraftEngine need its plugin to start. */
internal interface CraftEngineApi {
    fun build(id: String): ItemStack?

    fun identify(stack: ItemStack): String?

    fun place(
        location: Location,
        id: String,
        mark: NamespacedKey,
    ): Boolean

    /** Removes the furniture with [mark] that stands at [location]. */
    fun remove(
        location: Location,
        mark: NamespacedKey,
    ): Boolean

    fun marked(
        event: FurnitureInteractEvent,
        mark: NamespacedKey,
    ): Boolean
}

internal class CraftEngineCalls : CraftEngineApi {
    override fun build(id: String): ItemStack? = CraftEngineItems.byId(id)?.buildBukkitItem()

    override fun identify(stack: ItemStack): String? = CraftEngineItems.getCustomItemId(stack)?.toString()

    override fun place(
        location: Location,
        id: String,
        mark: NamespacedKey,
    ): Boolean {
        val furniture = CraftEngineFurniture.place(location, Key.of(id)) ?: return false
        furniture.bukkitEntity().persistentDataContainer.set(mark, PersistentDataType.BOOLEAN, true)
        return true
    }

    override fun remove(
        location: Location,
        mark: NamespacedKey,
    ): Boolean =
        location.world
            ?.getNearbyEntities(location, REACH, REACH, REACH)
            ?.filter { it.persistentDataContainer.has(mark) }
            ?.map { CraftEngineFurniture.remove(it) }
            ?.any { it } ?: false

    override fun marked(
        event: FurnitureInteractEvent,
        mark: NamespacedKey,
    ): Boolean =
        event
            .furniture()
            .bukkitEntity()
            .persistentDataContainer
            .has(mark)

    private companion object {
        const val REACH = 1.0
    }
}

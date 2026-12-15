// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.craftengine

import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.api.provider.ContainerProvider
import dev.roxandi.manna.api.provider.ContainerType
import dev.roxandi.manna.api.provider.ItemProvider
import net.momirealms.craftengine.bukkit.api.event.FurnitureInteractEvent
import org.bukkit.Location
import org.bukkit.NamespacedKey
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.Plugin

/**
 * The bridge to CraftEngine: items `craftengine:ns:id` for loot, flares and visuals, and the `furniture` container
 * type, whose crate is a piece of CraftEngine furniture that forwards its clicks to Manna.
 */
public class CraftEngineBridge(
    private val plugin: Plugin,
    private val service: MannaService,
) {
    /** Registers the item provider and the furniture container. */
    public fun enable() {
        val api = CraftEngineCalls()
        val crate = FurnitureContainer(api)
        service.itemProviders.register(NAMESPACE, CraftEngineItemProvider(api))
        service.containers.register("furniture", crate)
        plugin.server.pluginManager.registerEvents(crate, plugin)
    }

    internal companion object {
        const val NAMESPACE = "craftengine"
    }
}

internal class CraftEngineItemProvider(
    private val api: CraftEngineApi,
) : ItemProvider {
    override fun create(
        item: String,
        amount: Int,
    ): ItemStack? = api.build(item.removePrefix(PREFIX))?.also { it.amount = amount.coerceIn(1, it.maxStackSize) }

    override fun identify(stack: ItemStack): String? = api.identify(stack)?.let { PREFIX + it }

    private companion object {
        const val PREFIX = "${CraftEngineBridge.NAMESPACE}:"
    }
}

/** The crate of `container.type: furniture`; only the furniture it placed itself is ever removed or answered. */
internal class FurnitureContainer(
    private val api: CraftEngineApi,
) : ContainerType,
    ContainerProvider,
    Listener {
    private var listener: (Location, Player) -> Unit = { _, _ -> }

    // The plain form has no furniture id to place.
    override fun place(
        location: Location,
        rows: Int,
        title: String,
    ): Boolean = false

    override fun place(
        location: Location,
        furniture: String,
        rows: Int,
        title: String,
    ): Boolean = api.place(location, furniture.removePrefix("${CraftEngineBridge.NAMESPACE}:"), MARK)

    override fun remove(location: Location): Boolean = api.remove(location, MARK)

    override fun onClick(listener: (Location, Player) -> Unit) {
        this.listener = listener
    }

    @EventHandler
    fun onInteract(event: FurnitureInteractEvent) {
        if (!api.marked(event, MARK)) return
        event.isCancelled = true
        listener(event.location(), event.player())
    }

    companion object {
        val MARK: NamespacedKey = NamespacedKey("manna", "crate")
    }
}

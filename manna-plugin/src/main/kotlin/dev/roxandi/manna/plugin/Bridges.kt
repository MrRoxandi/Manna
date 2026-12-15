// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.plugin

import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.bridge.bettermodel.BetterModelBridge
import dev.roxandi.manna.bridge.bluemap.BlueMapBridge
import dev.roxandi.manna.bridge.craftengine.CraftEngineBridge
import dev.roxandi.manna.bridge.dynmap.DynmapBridge
import dev.roxandi.manna.bridge.griefprevention.GriefPreventionBridge
import dev.roxandi.manna.bridge.huskclaims.HuskClaimsBridge
import dev.roxandi.manna.bridge.itemsadder.ItemsAdderBridge
import dev.roxandi.manna.bridge.lands.LandsBridge
import dev.roxandi.manna.bridge.miniplaceholders.MiniPlaceholdersBridge
import dev.roxandi.manna.bridge.mythicmobs.MythicMobsBridge
import dev.roxandi.manna.bridge.nexo.NexoBridge
import dev.roxandi.manna.bridge.pl3xmap.Pl3xMapBridge
import dev.roxandi.manna.bridge.placeholderapi.PlaceholderApiBridge
import dev.roxandi.manna.bridge.realisticseasons.RealisticSeasonsBridge
import dev.roxandi.manna.bridge.roseloot.RoseLootBridge
import dev.roxandi.manna.bridge.squaremap.SquaremapBridge
import dev.roxandi.manna.bridge.towny.TownyBridge
import dev.roxandi.manna.bridge.vault.VaultBridge
import dev.roxandi.manna.bridge.worldedit.WorldEditBridge
import dev.roxandi.manna.bridge.worldguard.WorldGuardBridge
import org.bukkit.plugin.java.JavaPlugin

/**
 * Starts the bridge of each plugin that is enabled by now (R-BRG-01). The bridge classes are only touched when their
 * plugin is there, so a server without it never loads a class of its API.
 */
internal class Bridges(
    private val plugin: JavaPlugin,
    private val enabled: (String) -> Boolean = plugin.server.pluginManager::isPluginEnabled,
) {
    private val running = mutableListOf<() -> Unit>()

    /** Enables the bridges whose plugin is there; [service] is what Manna publishes. */
    fun enable(service: MannaService?) {
        if (service == null) return
        if (enabled(PAPI)) {
            val bridge = PlaceholderApiBridge(plugin, service)
            start(PAPI, bridge::enable, bridge::disable)
        }
        // The bridges with nothing to undo on disable; each class is touched only inside its own lambda.
        listOf<Pair<String, () -> Unit>>(
            WG to { WorldGuardBridge(service).enable() },
            WORLD_EDIT to { WorldEditBridge(plugin, service).enable() },
            LANDS to { LandsBridge(plugin, service).enable() },
            TOWNY to { TownyBridge(service).enable() },
            GRIEFPREVENTION to { GriefPreventionBridge(service).enable() },
            HUSKCLAIMS to { HuskClaimsBridge(service).enable() },
            CRAFTENGINE to { CraftEngineBridge(plugin, service).enable() },
            ITEMSADDER to { ItemsAdderBridge(service).enable() },
            NEXO to { NexoBridge(service).enable() },
            VAULT to { VaultBridge(service).enable() },
            BETTERMODEL to { BetterModelBridge(service, plugin.logger).enable() },
            ROSELOOT to { RoseLootBridge(service).enable() },
            MYTHICMOBS to { MythicMobsBridge(service).enable() },
            SEASONS to { RealisticSeasonsBridge(service).enable() },
            BLUEMAP to { BlueMapBridge(service).enable() },
            SQUAREMAP to { SquaremapBridge(service).enable() },
            DYNMAP to { DynmapBridge(service).enable() },
            PL3XMAP to { Pl3xMapBridge(service).enable() },
        ).filter { enabled(it.first) }
            .forEach { (name, enable) -> start(name, enable) {} }
        if (enabled(MINI)) {
            val bridge = MiniPlaceholdersBridge(service)
            start(MINI, bridge::enable, bridge::disable)
        }
    }

    fun disable() {
        running.forEach { it() }
        running.clear()
    }

    private fun start(
        name: String,
        enable: () -> Unit,
        disable: () -> Unit,
    ) {
        // A bridge that does not fit the installed version of its plugin is reported and left out (R-BRG-01).
        runCatching(enable)
            .onSuccess {
                running += disable
                plugin.logger.info("bridge to $name enabled")
            }.onFailure { plugin.logger.warning("MN-BRG-001: the bridge to $name failed to start: $it") }
    }

    private companion object {
        const val PAPI = "PlaceholderAPI"
        const val MINI = "MiniPlaceholders"
        const val WG = "WorldGuard"
        const val WORLD_EDIT = "WorldEdit"
        const val LANDS = "Lands"
        const val TOWNY = "Towny"
        const val GRIEFPREVENTION = "GriefPrevention"
        const val HUSKCLAIMS = "HuskClaims"
        const val CRAFTENGINE = "CraftEngine"
        const val ITEMSADDER = "ItemsAdder"
        const val NEXO = "Nexo"
        const val VAULT = "Vault"
        const val BETTERMODEL = "BetterModel"
        const val ROSELOOT = "RoseLoot"
        const val MYTHICMOBS = "MythicMobs"
        const val SEASONS = "RealisticSeasons"
        const val BLUEMAP = "BlueMap"
        const val SQUAREMAP = "squaremap"
        const val DYNMAP = "dynmap"
        const val PL3XMAP = "Pl3xMap"
    }
}

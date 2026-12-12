package dev.roxandi.manna.plugin

import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.bridge.bettermodel.BetterModelBridge
import dev.roxandi.manna.bridge.craftengine.CraftEngineBridge
import dev.roxandi.manna.bridge.miniplaceholders.MiniPlaceholdersBridge
import dev.roxandi.manna.bridge.mythicmobs.MythicMobsBridge
import dev.roxandi.manna.bridge.placeholderapi.PlaceholderApiBridge
import dev.roxandi.manna.bridge.realisticseasons.RealisticSeasonsBridge
import dev.roxandi.manna.bridge.roseloot.RoseLootBridge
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
        if (enabled(WG)) {
            val bridge = WorldGuardBridge(service)
            start(WG, bridge::enable) {}
        }
        if (enabled(CRAFTENGINE)) {
            start(CRAFTENGINE, CraftEngineBridge(plugin, service)::enable) {}
        }
        if (enabled(BETTERMODEL)) {
            start(BETTERMODEL, BetterModelBridge(service, plugin.logger)::enable) {}
        }
        if (enabled(ROSELOOT)) {
            start(ROSELOOT, RoseLootBridge(service)::enable) {}
        }
        if (enabled(MYTHICMOBS)) {
            start(MYTHICMOBS, MythicMobsBridge(service)::enable) {}
        }
        if (enabled(SEASONS)) {
            start(SEASONS, RealisticSeasonsBridge(service)::enable) {}
        }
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
        const val CRAFTENGINE = "CraftEngine"
        const val BETTERMODEL = "BetterModel"
        const val ROSELOOT = "RoseLoot"
        const val MYTHICMOBS = "MythicMobs"
        const val SEASONS = "RealisticSeasons"
    }
}

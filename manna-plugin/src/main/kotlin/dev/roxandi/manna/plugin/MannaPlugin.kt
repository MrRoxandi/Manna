// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.plugin

import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.api.addon.MannaVocabulary
import dev.roxandi.manna.bridge.worldguard.MannaFlags
import dev.roxandi.manna.core.bootstrap.MannaBootstrap
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents
import org.bukkit.plugin.ServicePriority
import org.bukkit.plugin.java.JavaPlugin

/** The Paper entry point; the runtime itself lives in manna-core. Open so the test harness can proxy it. */
open class MannaPlugin : JavaPlugin() {
    private val bootstrap = MannaBootstrap(this)
    private val bridges = Bridges(this)

    /** The `/manna` tree, built afresh. */
    fun commands() = bootstrap.commands()

    // R-BRG-02: WorldGuard takes new flags only before it enables, so they are registered while loading.
    override fun onLoad() {
        // Addons that depend on Manna add their vocabulary in their own load step, before the content is compiled.
        server.servicesManager.register(MannaVocabulary::class.java, bootstrap.vocabulary, this, ServicePriority.Normal)
        if (server.pluginManager.getPlugin("WorldGuard") != null) {
            MannaFlags.register()?.let { logger.warning("the WorldGuard flags of Manna were not registered: $it") }
        }
    }

    override fun onEnable() {
        logger.info(startupMessage(versionFromManifest(javaClass)))
        bootstrap.enable()
        bridges.enable(server.servicesManager.load(MannaService::class.java))
        bootstrap.bridgesReady()
        registerCommands()
    }

    /** Registers `/manna` with Paper (R-CMD-01); the mock server of the tests has no command lifecycle. */
    protected open fun registerCommands() {
        lifecycleManager.registerEventHandler(LifecycleEvents.COMMANDS) { event ->
            event.registrar().register(commands(), "Manna air drops")
        }
    }

    override fun onDisable() {
        bridges.disable()
        bootstrap.disable()
    }
}

internal fun versionFromManifest(type: Class<*>): String? = type.getPackage()?.implementationVersion

internal fun startupMessage(version: String?): String {
    val shown = version?.takeIf { it.isNotBlank() } ?: "unknown"
    return "Manna $shown enabled"
}

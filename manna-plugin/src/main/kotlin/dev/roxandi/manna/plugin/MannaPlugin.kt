package dev.roxandi.manna.plugin

import dev.roxandi.manna.core.bootstrap.MannaBootstrap
import org.bukkit.plugin.java.JavaPlugin

/** The Paper entry point; the runtime itself lives in manna-core. Open so the test harness can proxy it. */
open class MannaPlugin : JavaPlugin() {
    private val bootstrap = MannaBootstrap(this)

    override fun onEnable() {
        logger.info(startupMessage(versionFromManifest(javaClass)))
        bootstrap.enable()
    }

    override fun onDisable() {
        bootstrap.disable()
    }
}

internal fun versionFromManifest(type: Class<*>): String? = type.getPackage()?.implementationVersion

internal fun startupMessage(version: String?): String {
    val shown = version?.takeIf { it.isNotBlank() } ?: "unknown"
    return "Manna $shown enabled"
}

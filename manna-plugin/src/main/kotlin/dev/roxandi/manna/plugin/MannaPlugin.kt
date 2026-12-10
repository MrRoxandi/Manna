package dev.roxandi.manna.plugin

import org.bukkit.plugin.java.JavaPlugin

/** The Paper entry point. Real runtime wiring is added by the core tasks. */
class MannaPlugin : JavaPlugin() {
    override fun onEnable() {
        logger.info(startupMessage(versionFromManifest(javaClass)))
    }
}

internal fun versionFromManifest(type: Class<*>): String? = type.getPackage()?.implementationVersion

internal fun startupMessage(version: String?): String {
    val shown = version?.takeIf { it.isNotBlank() } ?: "unknown"
    return "Manna $shown enabled"
}

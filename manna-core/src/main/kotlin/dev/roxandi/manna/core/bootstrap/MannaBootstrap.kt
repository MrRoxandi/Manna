package dev.roxandi.manna.core.bootstrap

import dev.roxandi.manna.api.MannaService
import org.bukkit.plugin.ServicePriority
import org.bukkit.plugin.java.JavaPlugin

/**
 * Runs the plugin lifecycle of ARCHITECTURE section 3.
 *
 * Every step is empty until the task that owns it lands (P0-05 for content and storage, P1-01 for the
 * runtime); the bootstrap keeps the order in one place, so the steps are never wired by accident in
 * the wrong order.
 */
public class MannaBootstrap(
    private val plugin: JavaPlugin,
) {
    private val services = MannaServices()

    /** Runs the enable steps in the order of ARCHITECTURE 3.2.1-3.2.5. */
    public fun enable() {
        // 3.2.1: bundled content into plugins/Manna and config migrations.
        copyBundledContent()
        migrateConfigs()
        // 3.2.2: compile the content into a snapshot; errors keep the plugin running with no types.
        compileContent()
        // 3.2.3: open the database and run the schema migrations.
        openStorage()
        // 3.2.4: restore active drops and schedule state.
        restoreState()
        // 3.2.5: schedules, drop manager, Discord queues, listeners.
        startRuntime()
        registerService()
    }

    /** Runs the disable steps of ARCHITECTURE 3.3 and withdraws the service. */
    public fun disable() {
        stopRuntime()
        unregisterService()
    }

    private fun copyBundledContent() = Unit

    private fun migrateConfigs() = Unit

    private fun compileContent() = Unit

    private fun openStorage() = Unit

    private fun restoreState() = Unit

    private fun startRuntime() = Unit

    private fun stopRuntime() = Unit

    private fun registerService() {
        plugin.server.servicesManager.register(MannaService::class.java, services, plugin, ServicePriority.Normal)
    }

    private fun unregisterService() {
        plugin.server.servicesManager.unregisterAll(plugin)
    }
}

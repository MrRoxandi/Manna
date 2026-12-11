package dev.roxandi.manna.core.bootstrap

import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.core.runtime.LoadMeter
import dev.roxandi.manna.core.runtime.MannaRuntime
import dev.roxandi.manna.core.runtime.PaperDropScheduler
import dev.roxandi.manna.core.runtime.TickBudget
import dev.roxandi.manna.core.runtime.serverClock
import dev.roxandi.manna.engine.domain.MannaConfig
import org.bukkit.plugin.ServicePriority
import org.bukkit.plugin.java.JavaPlugin

/**
 * Runs the plugin lifecycle of ARCHITECTURE section 3.
 *
 * A step stays empty until the task that owns it lands (P1-02 for content, storage and drops); the bootstrap keeps
 * the order in one place, so the steps are never wired by accident in the wrong order.
 */
public class MannaBootstrap(
    private val plugin: JavaPlugin,
) {
    private val services = MannaServices()
    private var runtime: MannaRuntime? = null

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

    private fun startRuntime() {
        if (runtime != null) return
        // The compiled config.yml reaches the runtime with the drop manager (P1-02); until then, its defaults.
        val config = MannaConfig.defaults()
        val clock = serverClock(config, plugin.logger::warning)
        runtime =
            MannaRuntime(
                scheduler = PaperDropScheduler(plugin),
                clock = clock,
                budget = TickBudget(config.softLimit, clock, plugin.logger::warning),
                logger = plugin.logger,
                load = LoadMeter.of(plugin.server),
                checkPeriodTicks =
                    config.checks.period.ticks
                        .toInt()
                        .coerceAtLeast(1),
                wake = {},
                check = {},
            ).also(MannaRuntime::start)
    }

    private fun stopRuntime() {
        runtime?.stop()
        runtime = null
    }

    private fun registerService() {
        plugin.server.servicesManager.register(MannaService::class.java, services, plugin, ServicePriority.Normal)
    }

    private fun unregisterService() {
        plugin.server.servicesManager.unregisterAll(plugin)
    }
}

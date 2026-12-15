// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.bootstrap

import com.mojang.brigadier.tree.LiteralCommandNode
import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.api.addon.MannaVocabulary
import dev.roxandi.manna.core.command.CommandHost
import dev.roxandi.manna.core.command.MannaCommands
import dev.roxandi.manna.core.loadtest.LoadDriver
import dev.roxandi.manna.core.runtime.ActiveDrop
import dev.roxandi.manna.core.runtime.MannaCore
import dev.roxandi.manna.core.runtime.serverClock
import dev.roxandi.manna.core.storage.MannaDatabase
import dev.roxandi.manna.core.storage.MigrationException
import dev.roxandi.manna.core.storage.Migrations
import dev.roxandi.manna.core.storage.StoredDrop
import dev.roxandi.manna.engine.content.MannaCompileResult
import dev.roxandi.manna.engine.content.MannaContentCompiler
import dev.roxandi.manna.engine.content.MannaDiagnosticCode
import dev.roxandi.manna.engine.content.MannaEnvironment
import dev.roxandi.manna.engine.domain.MannaConfig
import dev.roxandi.manna.engine.domain.MannaSnapshot
import dev.roxandi.manna.engine.schedule.ScheduleState
import dev.roxandi.quill.core.ConfigMigration
import dev.roxandi.quill.core.ConfigMigrator
import dev.roxandi.quill.core.Diagnostic
import dev.roxandi.quill.core.Severity
import dev.roxandi.quill.core.SystemClock
import io.papermc.paper.command.brigadier.CommandSourceStack
import org.bukkit.plugin.ServicePriority
import org.bukkit.plugin.java.JavaPlugin
import java.nio.file.Path
import java.time.Instant
import java.util.logging.Level

internal fun migrateFlares(root: java.nio.file.Path) {
    val folder = root.resolve("flares")
    if (!java.nio.file.Files
            .isDirectory(folder)
    ) {
        return
    }
    // Version 2 adds an optional price. Its schema default keeps existing flares free.
    val migrator = ConfigMigrator(listOf(ConfigMigration(1, 2) { it }), SystemClock())
    java.nio.file.Files.newDirectoryStream(folder, "*.yml").use { files ->
        for (file in files) {
            val errors = migrator.migrate(file)
            check(errors.isEmpty()) { errors.joinToString { it.message } }
        }
    }
}

private fun JavaPlugin.compileContentFiles(vocabulary: MannaVocabulary): MannaCompileResult {
    val plugins = server.pluginManager.plugins.filter { it.isEnabled }
    val environment = MannaEnvironment(dependencies = plugins.associate { it.name to it.pluginMeta.version })
    return MannaContentCompiler(
        environment,
        carriers = vocabulary.extensions.flatMapTo(HashSet()) { it.carriers.keys },
        vocabulary = { registry, scope ->
            vocabulary.extensions.forEach {
                it.actions(registry)
                it.expressions(scope)
            }
        },
    ).compile(dataFolder.toPath())
}

/**
 * Runs the plugin lifecycle of ARCHITECTURE section 3. The order of the steps lives in one place, so they are never
 * wired by accident in the wrong order; copying the bundled content arrives with it (P1-11).
 */
public class MannaBootstrap(
    private val plugin: JavaPlugin,
) {
    /** The service an addon adds its [MannaExtension] to while the plugins load. */
    public val vocabulary: MannaVocabulary = Vocabulary()

    private val services = MannaServices()
    private var compiled: MannaCompileResult? = null
    private var database: MannaDatabase? = null
    private var core: MannaCore? = null

    /** Runs the enable steps in the order of ARCHITECTURE 3.2.1-3.2.5; a failed migration disables the plugin. */
    public fun enable() {
        // 3.2.1: the bundled content fills the files the data folder does not have yet.
        val code =
            plugin.javaClass.protectionDomain.codeSource
                ?.location
                ?.let { Path.of(it.toURI()) }
        BundledContent.copy(code, plugin.dataFolder.toPath()).forEach { plugin.logger.info("created $it") }
        migrateFlares(plugin.dataFolder.toPath())
        start(plugin.compileContentFiles(vocabulary))
        // TESTING section 8: the load test drives the core of a real server; a normal server never sets the property.
        val report = System.getProperty(LoadDriver.PROPERTY)
        val running = core
        if (report != null && running != null) {
            LoadDriver(running, Path.of(report), plugin.server::shutdown, plugin.logger::info).start()
        }
    }

    /** Called by the plugin once its bridges registered, after the first start of the core. */
    public fun bridgesReady() {
        core?.bridgesReady()
    }

    /** The `/manna` tree (DSL section 16); the plugin registers it with the commands of Paper. */
    public fun commands(): LiteralCommandNode<CommandSourceStack> = MannaCommands(commands).tree()

    private fun start(
        result: MannaCompileResult,
        pinned: Map<String, ActiveDrop> = emptyMap(),
    ) {
        // 3.2.2: compile the content into a snapshot; errors keep the plugin running with no types.
        val snapshot = compileContent(result)
        // 3.2.3: open the database and run the schema migrations.
        val opened = openStorage(snapshot.config) ?: return
        // 3.2.4 and 3.2.5: restore the drops and the schedules, then start the runtime.
        val core =
            MannaCore(
                plugin = plugin,
                snapshot = snapshot,
                handlers = compiled?.handlers.orEmpty(),
                database = opened,
                clock = serverClock(snapshot.config, plugin.logger::warning),
                restartAt = { services.restartAt },
                bridge = { word, text -> services.query(word, text, null) },
                protections = services.protections,
                economy = { services.economy },
                schematicProvider = { services.schematics },
                itemProviders = services.itemProviders,
                containerTypes = services.containers,
                lootProviders = services.lootProviders,
                mobProviders = services.mobProviders,
                seasons = services::seasons,
                maps = services.maps,
                visuals = services::visuals,
                extensions = vocabulary::extensions,
            )
        val (drops, schedules) = restoreState(core)
        val (carried, pools) = core.store.read { it.loadCarried() to it.loadPoints() }.get()
        core.start(drops, schedules, carried, pools, pinned)
        this.core = core
        services.source = core.placeholders
        registerService()
    }

    /** Runs the disable steps of ARCHITECTURE 3.3 and withdraws the service. */
    public fun disable() {
        core?.stop() ?: database?.close()
        core = null
        database = null
        services.source = null
        unregisterService()
    }

    private val commands =
        object : CommandHost {
            override val core: MannaCore? get() = this@MannaBootstrap.core

            override fun validate(): List<Diagnostic> =
                this@MannaBootstrap.plugin.compileContentFiles(vocabulary).diagnostics

            // R-CMD-04: content with errors keeps the running snapshot; else the core restarts on the new one.
            override fun reload(): List<Diagnostic> {
                val result = plugin.compileContentFiles(vocabulary)
                if (result.hasErrors()) return result.diagnostics
                // R-DROP-09: the drops alive keep the types and the handlers they were born with.
                val old = core
                val live =
                    old
                        ?.manager
                        ?.drops
                        .orEmpty()
                        .associateBy { it.id.value }
                live.values.forEach { it.handlers = it.handlers ?: old?.handlers?.get(it.type.id) }
                disable()
                start(result, live)
                return result.diagnostics
            }

            override fun announceRestart(at: Instant?) {
                services.announceRestart(at)
            }
        }

    private fun compileContent(result: MannaCompileResult): MannaSnapshot {
        compiled = result
        result.diagnostics.forEach { diagnostic ->
            val level = if (diagnostic.severity == Severity.ERROR) Level.SEVERE else Level.WARNING
            plugin.logger.log(level, diagnostic.toString())
        }
        return result.snapshot ?: empty().also {
            if (result.hasErrors()) plugin.logger.severe("the content has errors; Manna runs with no drop types")
        }
    }

    // MN-STO-001: a database Manna cannot bring to its schema must not be written to; the plugin stops instead.
    @Suppress("TooGenericExceptionCaught")
    private fun openStorage(config: MannaConfig): MannaDatabase? =
        try {
            plugin.dataFolder.mkdirs()
            MannaDatabase.open(config.storage, plugin.dataFolder.toPath()).also { opened ->
                database = opened
                Migrations(opened.tables).run(opened.database)
            }
        } catch (failure: RuntimeException) {
            val reason =
                if (failure is MigrationException) failure.message else "cannot open the database: ${failure.message}"
            plugin.logger.log(Level.SEVERE, "${MannaDiagnosticCode.STORAGE_MIGRATION.id}: $reason", failure)
            database?.close()
            database = null
            plugin.server.pluginManager.disablePlugin(plugin)
            null
        }

    // The server does not tick yet while the plugin enables, so this one wait on the storage thread costs no tick.
    private fun restoreState(core: MannaCore): Pair<List<StoredDrop>, Map<String, ScheduleState>> =
        core.store.read { it.loadActive() to it.loadSchedules() }.get()

    private fun empty(): MannaSnapshot =
        MannaSnapshot(
            config = MannaConfig.defaults(),
            drops = emptyMap(),
            loot = emptyMap(),
            reveals = emptyMap(),
            schedules = emptyMap(),
            locations = emptyMap(),
            notify = emptyMap(),
            flares = emptyMap(),
            trees = emptyMap(),
        )

    private fun registerService() {
        plugin.server.servicesManager.register(MannaService::class.java, services, plugin, ServicePriority.Normal)
    }

    private fun unregisterService() {
        plugin.server.servicesManager.unregisterAll(plugin)
    }
}

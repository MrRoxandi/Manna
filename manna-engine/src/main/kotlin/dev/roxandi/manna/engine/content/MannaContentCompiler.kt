// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.content

import dev.roxandi.manna.engine.actions.MannaActions
import dev.roxandi.manna.engine.domain.DropType
import dev.roxandi.manna.engine.domain.FlareDef
import dev.roxandi.manna.engine.domain.LocationDef
import dev.roxandi.manna.engine.domain.LootTable
import dev.roxandi.manna.engine.domain.MannaConfig
import dev.roxandi.manna.engine.domain.MannaSnapshot
import dev.roxandi.manna.engine.domain.NotifyTemplate
import dev.roxandi.manna.engine.domain.RevealPlan
import dev.roxandi.manna.engine.domain.ScheduleDef
import dev.roxandi.quill.actions.ActionRegistry
import dev.roxandi.quill.actions.HandlerSet
import dev.roxandi.quill.core.Clock
import dev.roxandi.quill.core.ContentCompiler
import dev.roxandi.quill.core.ContentSnapshot
import dev.roxandi.quill.core.ContentSource
import dev.roxandi.quill.core.Diagnostic
import dev.roxandi.quill.core.DiagnosticCode
import dev.roxandi.quill.core.DiagnosticSink
import dev.roxandi.quill.core.MapNode
import dev.roxandi.quill.core.SchemaRegistry
import dev.roxandi.quill.core.SchemaValidator
import dev.roxandi.quill.core.Severity
import dev.roxandi.quill.core.SourcePos
import dev.roxandi.quill.core.SystemClock
import dev.roxandi.quill.core.YamlLoader
import dev.roxandi.quill.expr.ExprScope
import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.isRegularFile
import kotlin.io.path.readText

/** What a compilation gave: the [snapshot], or only the [diagnostics] that stopped it (R-CFG-10). */
public data class MannaCompileResult(
    public val snapshot: MannaSnapshot?,
    public val diagnostics: List<Diagnostic>,
    /** The compiled `on:` block of every drop, by type id. A drop without handlers has no entry. */
    public val handlers: Map<String, HandlerSet> = emptyMap(),
) {
    /** Whether the content cannot replace the current one. */
    public fun hasErrors(): Boolean = diagnostics.any { it.severity == Severity.ERROR }
}

/**
 * Compiles the content of one root (the plugin folder or `docs/examples`) into a [MannaSnapshot]:
 * `config.yml`, then the categories of [MannaCategories] in the order of `ARCHITECTURE.md` section 9, the checks
 * of [MannaLint], and the domain objects of a drop, its loot, its reveal plan and the rest.
 *
 * Compilation is atomic: on an error the snapshot is null and every diagnostic is returned (R-CFG-10, R-CFG-11).
 */
public class MannaContentCompiler(
    private val environment: MannaEnvironment = MannaEnvironment(),
    /** The ids of addon carriers, which `carrier.type` may name besides the built-in ones. */
    carriers: Set<String> = emptySet(),
    /** The schemas of the categories; a bridge extends them before the first compilation. */
    public val schemas: SchemaRegistry = MannaSchemas.create(carriers),
    /** The clock of the expression compiler, for its rate-limited evaluation warnings (R-EXP-06). */
    private val clock: Clock = SystemClock(),
    private val warn: (Diagnostic) -> Unit = {},
    /** The words of addons, added to the registry and the scope of every compiled `on:` block. */
    private val vocabulary: (ActionRegistry, ExprScope) -> Unit = { _, _ -> },
) {
    /** The JSON Schema of every category (R-SCM-04, P0-05). */
    public fun jsonSchemas(): Map<String, String> =
        dev.roxandi.quill.core
            .JsonSchemaExporter(schemas)
            .exportAll()

    public fun compile(root: Path): MannaCompileResult {
        val reader = NodeReader(schemas.values)
        val configSink = DiagnosticSink()
        val configTree = readConfig(root, configSink)
        val config =
            if (configTree != null && !configSink.hasErrors()) {
                // Only the domain config sees the values of env:NAME; the trees keep the names, so no dump leaks them.
                ConfigCompiler(reader).compile(substituteEnv(configTree, environment.variables) as MapNode)
            } else {
                MannaConfig.defaults()
            }

        val source = ContentSource(root, MannaCategories.all, dependencies = environment.dependencies)
        val compiled = ContentCompiler(schemas, config.constants).compile(source)
        val content = compiled.snapshot?.let { resolvePackReferences(it, source) }
        if (content != null) {
            MannaLint(content, reader, config, environment, configTree, configSink) { scope ->
                vocabulary(ActionRegistry(), scope)
            }.run()
        }
        val diagnostics = configSink.diagnostics + compiled.diagnostics
        if (content == null || diagnostics.any { it.severity == Severity.ERROR }) {
            return MannaCompileResult(null, diagnostics)
        }
        val packs = source.packs.associate { it.id to it.version }
        val domain = domain(content, config, configTree, reader).copy(packs = packs)
        val compiledHandlers = compileHandlers(domain)
        val all = diagnostics + compiledHandlers.diagnostics
        return if (all.any { it.severity == Severity.ERROR }) {
            MannaCompileResult(null, all)
        } else {
            MannaCompileResult(domain, all, compiledHandlers.handlers)
        }
    }

    private data class HandlerCompilation(
        val handlers: Map<String, HandlerSet>,
        val diagnostics: List<Diagnostic>,
    )

    private fun compileHandlers(snapshot: MannaSnapshot): HandlerCompilation {
        val sink = DiagnosticSink()
        val compiled = LinkedHashMap<String, HandlerSet>()
        snapshot.drops.forEach { (id, drop) ->
            if (drop.on != null) {
                compiled[id] =
                    MannaActions.compile(drop.on, clock, schemas.values, sink, warn = warn, configure = vocabulary)
            }
        }
        // R-FLR-01: the handlers of a flare are kept under `flare:<id>`, which no type id can be.
        snapshot.flares.forEach { (id, flare) ->
            (flare.tree["on"] as? MapNode)?.let {
                compiled["flare:$id"] =
                    MannaActions.compile(it, clock, schemas.values, sink, warn = warn, configure = vocabulary)
            }
        }
        return HandlerCompilation(compiled, sink.diagnostics)
    }

    @Suppress("ReturnCount")
    private fun readConfig(
        root: Path,
        sink: DiagnosticSink,
    ): MapNode? {
        val file = root.resolve("config.yml")
        if (!file.isRegularFile()) return null
        val text =
            try {
                file.readText()
            } catch (e: IOException) {
                val pos = SourcePos("config.yml", 1, 1)
                sink.report(Diagnostic(DiagnosticCode.YAML_SYNTAX, "cannot read the file: ${e.message}", pos))
                return null
            }
        val loaded = YamlLoader.load("config.yml", text)
        sink.report(loaded.diagnostics)
        val tree = loaded.root as? MapNode
        if (tree == null) {
            if (loaded.root != null) {
                val message = "a config file must be a map of keys"
                sink.report(
                    Diagnostic(
                        DiagnosticCode.VALUE_TYPE,
                        message,
                        checkNotNull(loaded.root).pos,
                    ),
                )
            }
            return null
        }
        return SchemaValidator(schemas, sink).validate(MannaCategories.CONFIG, tree)
    }

    @Suppress("LongMethod")
    private fun domain(
        content: ContentSnapshot,
        config: MannaConfig,
        configTree: MapNode?,
        reader: NodeReader,
    ): MannaSnapshot {
        val lootCompiler = LootCompiler(reader)
        val revealCompiler = RevealCompiler(reader)
        val locationCompiler = LocationCompiler(reader)

        val loot = linkedMapOf<String, LootTable>()
        content.of(MannaCategories.LOOT).forEach { loot[it.id] = lootCompiler.compile(it.id, it.tree) }
        val reveals = linkedMapOf<String, RevealPlan>()
        content.of(MannaCategories.REVEALS).forEach { reveals[it.id] = revealCompiler.compile(it.id, it.tree) }
        val locations = locations(content, locationCompiler)
        val notify = linkedMapOf<String, NotifyTemplate>()
        val notifyCompiler = NotifyCompiler(reader)
        content.of(MannaCategories.NOTIFY).forEach { notify[it.id] = notifyCompiler.compile(it.id, it.tree) }

        val dropCompiler =
            DropCompiler(reader, loot, lootCompiler, reveals, revealCompiler, locations, locationCompiler)
        val drops = linkedMapOf<String, DropType>()
        content.of(MannaCategories.DROPS).forEach { drops[it.id] = dropCompiler.compile(it.id, it.tree) }

        val scheduleCompiler = ScheduleCompiler(reader)
        val schedules = linkedMapOf<String, ScheduleDef>()
        content.of(MannaCategories.SCHEDULES).forEach {
            schedules[it.id] = scheduleCompiler.compile(it.id, it.tree)
        }

        val flareCompiler = FlareCompiler(reader, drops, locations, locationCompiler)
        val flares = linkedMapOf<String, FlareDef>()
        content.of(MannaCategories.FLARES).forEach { flares[it.id] = flareCompiler.compile(it.id, it.tree) }

        return MannaSnapshot(
            config = config,
            drops = drops.toMap(),
            loot = loot.toMap(),
            reveals = reveals.toMap(),
            schedules = schedules.toMap(),
            locations = locations.toMap(),
            notify = notify.toMap(),
            flares = flares.toMap(),
            trees = treesOf(content, configTree),
        )
    }

    private fun locations(
        content: ContentSnapshot,
        compiler: LocationCompiler,
    ): Map<String, LocationDef> {
        val trees = content.of(MannaCategories.LOCATIONS).associateTo(LinkedHashMap()) { it.id to it.tree }
        val cache = HashMap<String, LocationDef>()
        val resolving = HashSet<String>()

        // A recursive reference is the only reason for several exits here.
        @Suppress("ReturnCount")
        fun resolve(id: String): LocationDef? {
            cache[id]?.let { return it }
            val tree = trees[id] ?: return null
            // A provider cannot contain itself; the closing reference of a cycle is left without a source.
            if (!resolving.add(id)) return null
            val compiled = compiler.compile(id, tree) { target -> resolve(target) }
            resolving.remove(id)
            cache[id] = compiled
            return compiled
        }

        val locations = LinkedHashMap<String, LocationDef>()
        trees.keys.forEach { locations[it] = checkNotNull(resolve(it)) }
        return locations.toMap()
    }

    private fun treesOf(
        content: ContentSnapshot,
        configTree: MapNode?,
    ): Map<String, Map<String, MapNode>> {
        val trees = LinkedHashMap<String, Map<String, MapNode>>()
        configTree?.let { trees[MannaCategories.CONFIG] = linkedMapOf("config.yml" to it) }
        content.objects.groupBy { it.category }.forEach { (category, objects) ->
            trees[category] = objects.associateTo(LinkedHashMap()) { it.id to it.tree }
        }
        return trees
    }
}

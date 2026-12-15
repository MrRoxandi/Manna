// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

// The checks of the categories are one function each, like the sections of the DSL.
@file:Suppress("TooManyFunctions")

package dev.roxandi.manna.engine.content

import dev.roxandi.manna.engine.domain.MannaConfig
import dev.roxandi.manna.engine.domain.NotifyType
import dev.roxandi.manna.engine.schedule.ScheduleScope
import dev.roxandi.quill.core.CompiledObject
import dev.roxandi.quill.core.ContentSnapshot
import dev.roxandi.quill.core.DiagnosticCode
import dev.roxandi.quill.core.DiagnosticSink
import dev.roxandi.quill.core.MapNode
import dev.roxandi.quill.core.RawNode
import dev.roxandi.quill.core.ScalarNode
import dev.roxandi.quill.core.SourcePos
import dev.roxandi.quill.core.SystemClock
import dev.roxandi.quill.expr.DurationUnit
import dev.roxandi.quill.expr.ExprScope
import dev.roxandi.quill.expr.ExpressionCompiler

/**
 * The checks of Manna that the schema cannot express: references between categories, nested loot cycles, schedule
 * triggers, carrier height, webhooks and worlds. Every problem is reported with its `MN-…` code and the position of
 * the key that caused it (DSL section 18), into the same sink as the problems of Quill.
 */
internal class MannaLint(
    private val content: ContentSnapshot,
    private val reader: NodeReader,
    private val config: MannaConfig,
    private val environment: MannaEnvironment,
    private val configTree: MapNode?,
    private val sink: DiagnosticSink,
    /** Declares the functions of addons in the scope of every condition. */
    private val vocabulary: (ExprScope) -> Unit = {},
) {
    fun run() {
        content.of(MannaCategories.DROPS).forEach(::drop)
        content.of(MannaCategories.LOOT).forEach {
            checkTable(it.tree, it.id)
            conditions(ScheduleScope.drop(), whens(it.tree))
            flushExpressions()
        }
        content.of(MannaCategories.SCHEDULES).forEach(::schedule)
        content.of(MannaCategories.NOTIFY).forEach(::notify)
        content.of(MannaCategories.LOCATIONS).forEach {
            checkWorlds(it.tree)
            reference(MannaCategories.LOCATIONS, reader.child(it.tree, "source"))
        }
        content.of(MannaCategories.FLARES).forEach(::flare)
        checkLootCycles()
        checkAnomalyNotify()
    }

    private fun drop(compiled: CompiledObject) {
        val tree = compiled.tree
        reference(MannaCategories.LOOT, tree["loot"])
        reference(MannaCategories.REVEALS, tree["reveal"])
        reference(MannaCategories.LOCATIONS, tree["locations"])
        reader.map(tree["loot"])?.let { checkTable(it, "drops/${compiled.id}") }
        reader.map(tree["locations"])?.let(::checkWorlds)
        carrierHeight(tree)
        conditions(ScheduleScope.spawn(), reader.list(tree["conditions"]))
        conditions(ScheduleScope.drop(), reader.list(tree["despawn"]).mapNotNull { reader.child(it, "when") })
        reader.map(tree["loot"])?.let { conditions(ScheduleScope.drop(), whens(it)) }
        flushExpressions()
    }

    // R-COND-02: a name of another context is MN-COND-001.
    private fun conditions(
        scope: ExprScope,
        nodes: List<RawNode>,
    ) {
        if (nodes.isEmpty()) return
        val compiler = ExpressionCompiler(scope.also(vocabulary), SystemClock(), DurationUnit.MILLIS) {}
        nodes.forEach { node -> reader.text(node)?.let { compiler.condition(it, node.pos, expressionProblems) } }
    }

    private fun whens(tree: MapNode): List<RawNode> {
        val pools = reader.list(tree["pools"])
        return (pools + entries(tree)).mapNotNull { reader.child(it, "when") }
    }

    private fun checkTable(
        tree: MapNode,
        label: String,
    ) {
        val entries = entries(tree)
        if (entries.isEmpty()) {
            report(
                MannaDiagnosticCode.LOOT_EMPTY,
                "the loot table '$label' has no entries",
                tree.pos,
                "add an entry to guaranteed or to a pool",
            )
        }
        entries.forEach { entry ->
            val sources = SOURCE_KEYS.count { reader.child(entry, it) != null }
            if (sources != 1) {
                val found = if (sources == 0) "none" else "$sources"
                report(
                    MannaDiagnosticCode.LOOT_SOURCE,
                    "a loot entry names $found sources instead of exactly one",
                    entry.pos,
                    "write one of ${SOURCE_KEYS.joinToString()}",
                )
            }
            reference(MannaCategories.LOOT, reader.child(entry, "loot"))
        }
    }

    private fun schedule(compiled: CompiledObject) {
        val tree = compiled.tree
        val hasEvery = tree["every"] != null
        val hasCron = tree["cron"] != null
        if (hasEvery == hasCron) {
            val message =
                if (hasEvery) "a schedule has both every and cron" else "a schedule has neither every nor cron"
            report(MannaDiagnosticCode.SCHEDULE_TRIGGER, message, tree.pos, "keep exactly one of them")
        }
        val pick = reader.map(tree["pick"]) ?: return
        checkPickWeights(pick)
        checkExpressions(tree)
        flushExpressions()
    }

    private fun checkPickWeights(pick: MapNode) {
        val weights = pick.entries.values.mapNotNull { reader.numberOrNull(it.value) }
        if (weights.size == pick.entries.size && weights.all { it == 0.0 }) {
            report(
                MannaDiagnosticCode.SCHEDULE_ZERO_WEIGHTS,
                "every pick weight of the schedule is zero",
                pick.pos,
                "the schedule can never choose a type",
            )
        }
    }

    // R-COND-02: the conditions and the weights of a schedule read the schedule context only.
    private fun checkExpressions(tree: MapNode) {
        val compiler =
            ExpressionCompiler(ScheduleScope.always().also(vocabulary), SystemClock(), DurationUnit.MILLIS) {}
        reader.list(tree["conditions"]).forEach { node ->
            val text = reader.text(node) ?: return@forEach
            compiler.condition(text, node.pos, expressionProblems)
        }
        reader.map(tree["pick"])?.entries?.values?.forEach { node ->
            val text = reader.text(node.value) ?: return@forEach
            val formula = if (text.trim().startsWith("=")) text.trim().drop(1) else text
            compiler.formula(formula, node.value.pos, expressionProblems)
        }
    }

    private fun notify(compiled: CompiledObject) {
        val tree = compiled.tree
        val type = enumValue(reader.text(tree["type"]), NotifyType.entries, NotifyType.BOSSBAR)
        if (type != NotifyType.DISCORD_EMBED && type != NotifyType.DISCORD_SUMMARY) return
        val node = tree["webhook"]
        val name = reader.text(node)
        if (name == null) {
            report(MannaDiagnosticCode.DISCORD_WEBHOOK, "a Discord template has no webhook", node?.pos ?: tree.pos)
        } else if (name !in config.discord.webhooks) {
            report(
                MannaDiagnosticCode.DISCORD_WEBHOOK,
                "the webhook '$name' is not declared in config.yml",
                checkNotNull(node).pos,
                "declare it under discord.webhooks",
            )
        }
    }

    private fun flare(compiled: CompiledObject) {
        val tree = compiled.tree
        val price = reader.numberOrNull(tree["price"]) ?: 0.0
        if (!price.isFinite() || price < 0) {
            report(MannaDiagnosticCode.FLARE_PRICE, "invalid flare price", tree.pos, "use zero or a positive amount")
        }
        reference(MannaCategories.DROPS, tree["drop"])
        reference(MannaCategories.LOCATIONS, tree["locations"])
        reader.map(tree["locations"])?.let(::checkWorlds)
    }

    private fun checkWorlds(tree: MapNode) {
        val known = environment.knownWorlds ?: return
        reader.list(tree["worlds"]).forEach { node ->
            val world = reader.text(node) ?: return@forEach
            if (world !in known) {
                report(
                    MannaDiagnosticCode.LOCATION_WORLD,
                    "the world '$world' does not exist",
                    node.pos,
                    "list a world of the server, for example ${known.firstOrNull() ?: "world"}",
                )
            }
        }
    }

    private fun carrierHeight(tree: MapNode) {
        val node = reader.child(reader.child(tree, "carrier"), "from_height") ?: return
        val height = reader.int(node, 120)
        val aboveWorld = environment.worldMaxHeight?.let { height > it } == true
        if (height <= 0 || aboveWorld) {
            val why = if (height <= 0) "from_height must be positive" else "from_height is above the world"
            report(MannaDiagnosticCode.CARRIER_HEIGHT, why, node.pos, "for example: 120")
        }
    }

    private fun reference(
        category: String,
        node: RawNode?,
    ) {
        if (node !is ScalarNode) return
        val id = node.value
        if (content.find(category, id) == null) {
            report(
                MannaDiagnosticCode.REF_UNKNOWN,
                "the $category '$id' does not exist",
                node.pos,
                "check the id or write the object in place",
            )
        }
    }

    private fun checkLootCycles() {
        val edges =
            content.of(MannaCategories.LOOT).associate { compiled ->
                compiled.id to
                    entries(compiled.tree).mapNotNull { entry ->
                        val node = reader.child(entry, "loot")
                        reader.text(node)?.let { it to (node?.pos ?: entry.pos) }
                    }
            }
        val path = LinkedHashSet<String>()
        edges.keys.forEach { visit(it, edges, path) }
    }

    private fun visit(
        id: String,
        edges: Map<String, List<Pair<String, SourcePos>>>,
        path: LinkedHashSet<String>,
    ) {
        path += id
        edges[id].orEmpty().forEach { (target, pos) ->
            if (target in path) {
                report(
                    MannaDiagnosticCode.REF_LOOT_CYCLE,
                    "the loot table '$id' references '$target', which is already in the chain",
                    pos,
                    "remove the entry that closes the cycle",
                )
            } else {
                visit(target, edges, path)
            }
        }
        path.remove(id)
    }

    private fun checkAnomalyNotify() {
        val node = reader.child(reader.child(configTree, "defaults"), "anomaly_notify") ?: return
        reference(MannaCategories.NOTIFY, node)
    }

    private fun entries(tree: MapNode): List<RawNode> =
        reader.list(tree["guaranteed"]) +
            reader.list(tree["pools"]).flatMap { reader.list(reader.child(it, "entries")) }

    private fun report(
        code: MannaDiagnosticCode,
        message: String,
        pos: SourcePos,
        hint: String? = null,
    ) {
        sink.report(problem(code, message, pos, hint))
    }

    // A condition outside the schedule context is MN-COND-001 (R-COND-02); any other problem of Quill keeps its code.
    private var expressionProblems: DiagnosticSink = DiagnosticSink()

    // The problems of an expression sink go to the content sink, an unknown name as MN-COND-001.
    private fun flushExpressions() {
        expressionProblems.diagnostics.forEach { diagnostic ->
            if (diagnostic.code == DiagnosticCode.EXPR_UNKNOWN_NAME) {
                report(MannaDiagnosticCode.CONDITION_CONTEXT, diagnostic.message, diagnostic.pos, diagnostic.hint)
            } else {
                sink.report(diagnostic)
            }
        }
        expressionProblems = DiagnosticSink()
    }

    private companion object {
        val SOURCE_KEYS = listOf("item", "bytes", "table", "loot", "reward")
    }
}

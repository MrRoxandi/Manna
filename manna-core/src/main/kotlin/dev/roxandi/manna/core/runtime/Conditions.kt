// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.runtime

import dev.roxandi.manna.api.addon.MannaExtension
import dev.roxandi.manna.core.storage.DropPoint
import dev.roxandi.manna.engine.schedule.ScheduleScope
import dev.roxandi.manna.engine.schedule.WorldFacts
import dev.roxandi.quill.core.Clock
import dev.roxandi.quill.core.Diagnostic
import dev.roxandi.quill.core.DiagnosticSink
import dev.roxandi.quill.core.RandomSource
import dev.roxandi.quill.core.SourcePos
import dev.roxandi.quill.expr.CompiledExpr
import dev.roxandi.quill.expr.DurationUnit
import dev.roxandi.quill.expr.ExprContext
import dev.roxandi.quill.expr.ExprScope
import dev.roxandi.quill.expr.ExpressionCompiler
import dev.roxandi.quill.expr.test
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.sqrt

/** The three contexts of R-COND-02. */
internal enum class ConditionKind { SCHEDULE, SPAWN, DROP }

/**
 * The conditions of the content, compiled once per text and context and evaluated on a [WorldFacts] collected on the
 * main thread (R-COND-01, R-COND-03). A text that does not compile was reported at load (MN-COND-001) and is false;
 * a failure at evaluation is false too and warns at most once a minute (Quill R-EXP-06).
 */
internal class Conditions(
    clock: Clock,
    /** Declares the functions of addons in every condition scope. */
    private val vocabulary: (ExprScope) -> Unit = {},
    /** Answers the functions that [vocabulary] declared. */
    private val extensions: () -> List<MannaExtension> = { emptyList() },
    warn: (Diagnostic) -> Unit,
) {
    private val compilers =
        mapOf(
            ConditionKind.SCHEDULE to ScheduleScope.always(),
            ConditionKind.SPAWN to ScheduleScope.spawn(),
            ConditionKind.DROP to ScheduleScope.drop(),
        ).mapValues { (_, scope) ->
            vocabulary(scope)
            ExpressionCompiler(scope, clock, DurationUnit.MILLIS, warn)
        }

    /** Answers `papi()` and `placeholder()` (R-BRG-03): the word and the text; null when no bridge has the word. */
    @Volatile
    var bridge: (String, String) -> String? = { _, _ -> null }

    /** Told once per word when a condition uses a bridge that is not there (R-BRG-01, `MN-BRG-001`). */
    @Volatile
    var onMissingBridge: (String) -> Unit = {}
    private val missing = ConcurrentHashMap.newKeySet<String>()
    private val conditions = ConcurrentHashMap<Pair<ConditionKind, String>, Compiled<Boolean>>()
    private val formulas = ConcurrentHashMap<String, Compiled<Double>>()

    /** Whether every one of [texts] holds: a list is a conjunction (R-COND-01). */
    fun all(
        kind: ConditionKind,
        texts: Collection<String>,
        context: ExprContext,
    ): Boolean = texts.all { test(kind, it, context) }

    fun test(
        kind: ConditionKind,
        text: String,
        context: ExprContext,
    ): Boolean =
        conditions
            .getOrPut(kind to text) { Compiled(compilers.getValue(kind).condition(text, POS, DiagnosticSink())) }
            .expr
            ?.test(Bridged(context)) == true

    /** A formula weight of a schedule; null when it does not compile or fails. */
    fun formula(
        text: String,
        context: ExprContext,
    ): Double? =
        formulas
            .getOrPut(text) {
                Compiled(compilers.getValue(ConditionKind.SCHEDULE).formula(text, POS, DiagnosticSink()))
            }.expr
            ?.evaluate(Bridged(context), Double.NaN)
            ?.takeUnless(Double::isNaN)

    /** [context] that also answers the words of bridges and addons. */
    fun bridged(context: ExprContext): ExprContext = Bridged(context)

    // The words of the bridges are answered here; every other name goes to the context.
    private inner class Bridged(
        private val context: ExprContext,
    ) : ExprContext by context {
        override fun value(
            name: String,
            args: List<Any>,
        ): Any? {
            if (name != "papi" && name != "placeholder") {
                return context.value(name, args) ?: extensions().firstNotNullOfOrNull { it.value(name, args) }
            }
            return (args.firstOrNull() as? String)?.let { text ->
                bridge(name, text) ?: run {
                    if (missing.add(name)) onMissingBridge(name)
                    null
                }
            }
        }
    }

    // A text that does not compile stays null in the cache, so it is not compiled again.
    private class Compiled<T : Any>(
        val expr: CompiledExpr<T>?,
    )

    private companion object {
        val POS = SourcePos("conditions", 0, 0)
    }
}

/** Where a spawn condition looks: the candidate point, its biome and dimension, and who asked. */
internal data class SpawnFacts(
    val point: DropPoint,
    val biome: String,
    val dimension: String,
    val spawnDistance: Double,
    val caller: String,
    /** `region_flag(flag)` at the point; null when no bridge knows the flag (R-BRG-02). */
    val regionFlag: (String) -> Boolean? = { null },
    /** `in_region(id)` at the point. */
    val inRegion: (String) -> Boolean = { false },
    /** `season()` and `temperature()` at the point; null without a seasons bridge, so the condition fails. */
    val season: () -> String? = { null },
    val temperature: () -> Double? = { null },
    val claimed: () -> Boolean = { false },
)

/**
 * The values of DSL section 10 for one evaluation: "always" from [facts], the spawn context from [spawn], the drop
 * context from [drop]. A name of a context that is not given is missing, and the condition fails.
 */
internal class ConditionContext(
    private val facts: WorldFacts,
    private val spawn: SpawnFacts? = null,
    private val drop: ActiveDrop? = null,
    private val now: Long = 0,
    private val guards: Int = 0,
) : ExprContext {
    override val random: RandomSource get() = facts.random

    override fun value(
        name: String,
        args: List<Any>,
    ): Any? = always(name, args) ?: spawn?.let { spawnValue(it, name, args) } ?: drop?.let { dropValue(it, name) }

    @Suppress("CyclomaticComplexMethod") // one branch per name of the table
    private fun always(
        name: String,
        args: List<Any>,
    ): Any? {
        val text = args.firstOrNull() as? String
        return when (name) {
            "online" -> facts.online
            "max_players" -> facts.maxPlayers
            "tps" -> facts.tps
            "mspt" -> facts.mspt
            "uptime" -> facts.uptime
            "active_total" -> facts.activeTotal
            "active" -> text?.let(facts::active)
            "since_last" -> text?.let(facts::sinceLast)
            "looted_today" -> facts.lootedToday(text)
            "time_in" -> text?.let(facts::timeIn)
            "day_in" -> text?.let(facts::dayIn)
            "players_in_world" -> text?.let(facts::playersInWorld)
            "permission_count" -> text?.let(facts::permissionCount)
            "restart_soon" -> (args.firstOrNull() as? Number)?.let { facts.restartSoon(it.toLong()) }
            else -> world(name, text)
        }
    }

    // Outside the spawn context `weather`, `game_time` and `moon_phase` are functions of a world.
    private fun world(
        name: String,
        world: String?,
    ): Any? =
        when {
            world == null -> null
            name == "game_time" -> facts.gameTime(world)
            name == "weather" -> facts.weather(world)
            name == "moon_phase" -> facts.moonPhase(world)
            else -> null
        }

    @Suppress("CyclomaticComplexMethod") // one branch per name of the table
    private fun spawnValue(
        spawn: SpawnFacts,
        name: String,
        args: List<Any>,
    ): Any? {
        val point = spawn.point
        return when (name) {
            "loc.world" -> point.world
            "loc.x" -> point.x.toInt()
            "loc.y" -> point.y.toInt()
            "loc.z" -> point.z.toInt()
            "biome" -> spawn.biome
            "dimension" -> spawn.dimension
            "distance_to_spawn" -> spawn.spawnDistance
            "caller" -> spawn.caller
            "game_time" -> facts.gameTime(point.world)
            "weather" -> facts.weather(point.world)
            "moon_phase" -> facts.moonPhase(point.world)
            "players_near" -> (args.firstOrNull() as? Number)?.let { playersNear(point, it.toDouble()) }
            "region_flag" -> (args.firstOrNull() as? String)?.let(spawn.regionFlag) ?: false
            "in_region" -> (args.firstOrNull() as? String)?.let(spawn.inRegion) ?: false
            "claimed" -> spawn.claimed()
            "season" -> spawn.season()
            "temperature" -> spawn.temperature()
            else -> null
        }
    }

    private fun playersNear(
        point: DropPoint,
        radius: Double,
    ): Int =
        (facts as? ServerFacts)?.players.orEmpty().count { player ->
            val dx = player.x - point.x
            val dy = player.y - point.y
            val dz = player.z - point.z
            player.world == point.world && sqrt(dx * dx + dy * dy + dz * dz) <= radius
        }

    @Suppress("CyclomaticComplexMethod") // one branch per name of the table
    private fun dropValue(
        drop: ActiveDrop,
        name: String,
    ): Any? {
        val state = drop.state
        val total = drop.context.lootTotal
        val revealed = state.nextStep.coerceAtMost(total)
        return when (name) {
            "drop.id" -> drop.id.value
            "drop.type" -> drop.type.id
            "drop.tier" -> drop.type.tier
            "drop.age" -> now - state.createdAt
            "phase" -> state.phase.name.lowercase()
            "phase_age" -> now - state.since
            "viewers" -> state.viewers.size
            "nearby" -> state.nearby.values.count { it <= drop.type.reveal.nearRadius }
            "loot_total" -> total
            "loot_revealed" -> revealed
            "loot_left" -> state.revealedSlots.size + (total - revealed)
            "opener" -> state.opener ?: ""
            "announce.precise" -> drop.type.announce.precise
            "guards_alive" -> guards
            else -> null
        }
    }
}

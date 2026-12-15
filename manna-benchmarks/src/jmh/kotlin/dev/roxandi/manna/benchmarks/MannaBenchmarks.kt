// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.benchmarks

import dev.roxandi.manna.engine.content.MannaContentCompiler
import dev.roxandi.manna.engine.content.MannaEnvironment
import dev.roxandi.manna.engine.domain.DropType
import dev.roxandi.manna.engine.domain.LootTable
import dev.roxandi.manna.engine.location.LocationSampler
import dev.roxandi.manna.engine.location.PlayerPosition
import dev.roxandi.manna.engine.location.SamplerContext
import dev.roxandi.manna.engine.location.SamplerRequest
import dev.roxandi.manna.engine.location.Surface
import dev.roxandi.manna.engine.location.TerrainView
import dev.roxandi.manna.engine.location.samplerRequestOf
import dev.roxandi.manna.engine.loot.LootContext
import dev.roxandi.manna.engine.loot.LootRoller
import dev.roxandi.manna.engine.loot.RewardRef
import dev.roxandi.manna.engine.loot.RolledItem
import dev.roxandi.manna.engine.machine.DropInput
import dev.roxandi.manna.engine.machine.DropMachine
import dev.roxandi.manna.engine.machine.DropState
import dev.roxandi.manna.engine.machine.MachineContext
import dev.roxandi.manna.engine.reveal.RevealLoot
import dev.roxandi.manna.engine.reveal.RevealPlanner
import dev.roxandi.manna.engine.reveal.RevealSettings
import dev.roxandi.manna.engine.schedule.ScheduleScope
import dev.roxandi.manna.testkit.MannaFixtures
import dev.roxandi.quill.actions.HandlerSet
import dev.roxandi.quill.core.DiagnosticSink
import dev.roxandi.quill.core.RandomSource
import dev.roxandi.quill.core.SeededRandom
import dev.roxandi.quill.core.SourcePos
import dev.roxandi.quill.expr.CompiledExpr
import dev.roxandi.quill.expr.DurationUnit
import dev.roxandi.quill.expr.ExprContext
import dev.roxandi.quill.expr.ExpressionCompiler
import dev.roxandi.quill.expr.test
import dev.roxandi.quill.testkit.VirtualClock
import org.openjdk.jmh.annotations.Benchmark
import org.openjdk.jmh.annotations.BenchmarkMode
import org.openjdk.jmh.annotations.Fork
import org.openjdk.jmh.annotations.Measurement
import org.openjdk.jmh.annotations.Mode
import org.openjdk.jmh.annotations.OutputTimeUnit
import org.openjdk.jmh.annotations.Scope
import org.openjdk.jmh.annotations.Setup
import org.openjdk.jmh.annotations.State
import org.openjdk.jmh.annotations.Warmup
import org.openjdk.jmh.infra.Blackhole
import java.nio.file.Files
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText

/** The benchmarks of TESTING section 7 with their targets; the baseline lives in `manna-benchmarks/BASELINE.md`. */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(1)
open class MannaBenchmarks {
    private val clock = VirtualClock()
    private lateinit var context: MachineContext
    private lateinit var due: List<DropState>
    private var dueAt = 0L
    private lateinit var table: LootTable
    private lateinit var roller: LootRoller
    private lateinit var planner: RevealSettings
    private val loot27 = (0 until PLAN_ITEMS).map { RevealLoot(it, rarity = if (it % 9 == 0) "rare" else "common") }
    private lateinit var conditions: List<CompiledExpr<Boolean>>
    private lateinit var sampler: LocationSampler
    private lateinit var request: SamplerRequest

    @Setup
    fun setUp() {
        val root = Files.createTempDirectory("manna-bench")
        MannaFixtures.all().forEach { (path, text) ->
            root.resolve(path).also { it.parent.createDirectories() }.writeText(text)
        }
        root.resolve("loot/bench.yml").writeText(benchTable())
        val compiled =
            MannaContentCompiler(
                MannaEnvironment(
                    variables = mapOf("MANNA_WEBHOOK_EVENTS" to URL, "MANNA_WEBHOOK_STAFF" to URL, "HOOK" to URL),
                    knownWorlds = setOf("world"),
                    worldMaxHeight = 320,
                ),
            ).compile(root)
        val snapshot = checkNotNull(compiled.snapshot) { compiled.diagnostics.joinToString("\n") }
        val type: DropType = snapshot.drops.getValue("common")

        context = MachineContext.of(type, HandlerSet(emptyList()))
        // Each drop has just started falling; the benchmark wakes all of them at their landing deadline.
        due =
            (0 until DROPS).map { index ->
                var state = DropMachine.initial("drop-$index", clock.nowMillis)
                var at = clock.nowMillis
                while (state.phase.name != "FALLING") {
                    at = state.deadline ?: at
                    state = DropMachine.step(state, DropInput.Wake(at), context).state
                }
                state
            }
        dueAt = due.maxOf { it.deadline ?: 0L }

        table = snapshot.loot.getValue("bench")
        roller =
            LootRoller(
                LootContext(
                    whenCondition = { _, _ -> true },
                    items = { entry, _ -> RolledItem(entry.item?.format(), entry.amount.first, entry.bytes) },
                    maxStack = { 64 },
                    nested = { snapshot.loot.getValue(it) },
                    external = { _, _ -> emptyList() },
                    reward = { RewardRef(it.reward, null) },
                ),
            )
        planner = RevealSettings.of(type.reveal, type.container)

        val compiler = ExpressionCompiler(ScheduleScope.always(), clock, DurationUnit.MILLIS) {}
        val sink = DiagnosticSink()
        conditions = CONDITIONS.map { checkNotNull(compiler.condition(it, SourcePos("bench", 1, 1), sink)) }

        sampler = LocationSampler(FlatTerrain, clock, SeededRandom(1))
        request = samplerRequestOf(snapshot.locations.getValue("wilds")).copy(attempts = 1)
    }

    /** `DropMachine.step` for 100 drops with their deadline come: under 1 ms. */
    @Benchmark
    fun machineStep100(sink: Blackhole) {
        for (state in due) sink.consume(DropMachine.step(state, DropInput.Wake(dueAt), context))
    }

    /** A roll of a table of 50 entries, 9 rolls: under 50 µs. */
    @Benchmark
    fun lootRoll50x9(): Any = roller.roll(table, SeededRandom(7))

    /** The reveal plan of 27 items: under 50 µs. */
    @Benchmark
    fun revealPlan27(): Any = RevealPlanner(planner, SeededRandom(7)).plan(loot27)

    /** The conditions of a schedule, 5 expressions: under 10 µs. */
    @Benchmark
    fun scheduleConditions5(): Boolean = conditions.all { it.test(Facts) }

    /** The check of one point candidate without a chunk load: under 20 µs. */
    @Benchmark
    fun pointCandidate(): Any = sampler.sample(request, SamplerContext("world")).join()

    private object Facts : ExprContext {
        override val random: RandomSource = SeededRandom(1)

        override fun value(
            name: String,
            args: List<Any>,
        ): Any? =
            when (name) {
                "online" -> 12
                "max_players" -> 50
                "tps" -> 19.8
                "mspt" -> 22.0
                "uptime" -> 3_600_000L
                "active_total" -> 2
                "active", "looted_today" -> 1
                "since_last" -> 600_000L
                "time_in", "day_in" -> true
                else -> null
            }
    }

    /** A world of grass at height 64 where everything is allowed: the checks run, no chunk is read. */
    private object FlatTerrain : TerrainView {
        private fun <T> now(value: T) = CompletableFuture.completedFuture(value)

        override fun isWorldAllowed(world: String) = now(true)

        override fun isInsideBorder(
            world: String,
            x: Int,
            z: Int,
        ) = now(true)

        override fun distanceFromSpawn(
            world: String,
            x: Int,
            z: Int,
        ) = now(Math.hypot(x.toDouble(), z.toDouble()))

        override fun surface(
            world: String,
            x: Int,
            z: Int,
        ) = now(Surface(64, "minecraft:grass_block", "minecraft:plains"))

        override fun skyHeight(world: String) = 320

        override fun blockAt(
            world: String,
            x: Int,
            y: Int,
            z: Int,
        ) = now("minecraft:air")

        override fun canSpawnAt(
            world: String,
            x: Int,
            y: Int,
            z: Int,
            avoidClaims: Boolean,
        ) = now(true)

        override fun playersAround(
            world: String,
            x: Int,
            z: Int,
            radius: Int,
        ) = now(0)

        override fun playersNear(
            world: String,
            permission: String?,
            worlds: List<String>,
        ) = now(emptyList<PlayerPosition>())
    }

    private companion object {
        const val DROPS = 100
        const val PLAN_ITEMS = 27
        const val URL = "https://example.com/hook"
        val CONDITIONS =
            listOf(
                "online >= 3",
                "tps > 18",
                "active_total < 3",
                "since_last('rare') > 20m",
                "time_in('18:00-23:30') && looted_today('common') < 10",
            )

        fun benchTable(): String =
            buildString {
                appendLine("config-version: 1")
                appendLine("rolls: 9")
                appendLine("pools:")
                repeat(5) { pool ->
                    appendLine("  - weight: ${10 + pool}")
                    appendLine("    entries:")
                    repeat(
                        10,
                    ) { entry ->
                        appendLine(
                            "      - { item: minecraft:stone, amount: 1..${entry + 1}, weight: ${entry + 1} }",
                        )
                    }
                }
            }
    }
}

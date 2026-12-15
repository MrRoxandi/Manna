// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.loadtest

import dev.roxandi.manna.core.runtime.MannaCore
import dev.roxandi.manna.core.runtime.PerfReport
import dev.roxandi.manna.core.storage.DropPoint
import dev.roxandi.manna.engine.domain.RevealMode
import dev.roxandi.manna.engine.machine.DropInput
import dev.roxandi.manna.engine.machine.DropPhase
import dev.roxandi.manna.engine.machine.Intent
import dev.roxandi.manna.engine.schedule.SpawnRequest
import java.nio.file.Path
import java.util.Locale
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText

/**
 * The driver of `loadTest` (TESTING section 8), started only when the server runs with `-Dmanna.loadtest=<report>`:
 * it keeps [TARGET] drops of the load profile alive, opens them and takes from them in place of players, records the
 * tick budget for [MINUTES] minutes after a warm-up, writes the report and stops the server.
 */
internal class LoadDriver(
    private val core: MannaCore,
    private val report: Path,
    private val stopServer: () -> Unit,
    private val log: (String) -> Unit,
    private val types: List<String> = TYPES,
    private val target: Int = TARGET,
    private val minuteTicks: Long = MINUTE_TICKS,
    private val world: String = WORLD,
) {
    private var tick = 0L
    private var spawned = 0
    private var personalOpens = 0
    private var personalTakes = 0
    private val minutes = ArrayList<PerfReport>()
    private val phases = ArrayList<Map<DropPhase, Int>>()

    fun start() {
        core.scheduler.runEveryTick(::tick)
        log("load test: $target drops, ${minuteTicks / TICKS_PER_SECOND} s warm-up, $MINUTES min measured")
    }

    // The drops start spread over a third of the warm-up, then the dead ones are replaced at once.
    private val spread = minuteTicks / 3

    private fun tick() {
        tick++
        val missing = target - core.manager.size
        val allowed = if (tick < spread) (tick * target / spread).toInt() - spawned else missing
        repeat(minOf(missing, allowed).coerceAtLeast(0)) { spawn() }
        if (tick % TICKS_PER_SECOND == 0L) players()
        val measured = tick - minuteTicks
        if (measured == 0L) core.runtime.report()
        if (measured > 0 && measured % minuteTicks == 0L) minute()
    }

    private fun spawn() {
        val index = spawned++ % target
        val point = DropPoint(world, (index % GRID - GRID / 2) * SPACING, HEIGHT, (index / GRID - GRID / 2) * SPACING)
        val type = types[index % types.size]
        core.start(SpawnRequest(type, "loadtest", core.clock.nowMillis), point, force = true, now = true) {}
    }

    // In place of players: every landed drop is opened, and 30 revealing drops each lose an item a second.
    @Suppress("NestedBlockDepth") // one branch per phase of the simulated players
    private fun players() {
        val now = core.clock.nowMillis
        var takers = TAKERS
        core.manager.drops.toList().forEach { drop ->
            when (drop.state.phase) {
                DropPhase.LANDED, DropPhase.OPENING -> {
                    val result = core.manager.input(drop.id, DropInput.ContainerOpened(BOT, now))
                    if (drop.type.reveal.mode == RevealMode.PERSONAL &&
                        result?.intents?.any { it is Intent.OpenContainerFor } == true
                    ) {
                        val loot = checkNotNull(drop.loot)
                        core.containers.assignPersonal(drop, loot, PLAYERS)
                        personalOpens++
                    }
                }

                DropPhase.REVEALING, DropPhase.OPEN -> {
                    val entry =
                        drop.state.revealedSlots.entries
                            .firstOrNull()
                    if (entry != null && takers-- > 0) {
                        val (slot, revealed) = entry
                        val loot = checkNotNull(drop.loot)
                        val owner = loot.items[revealed.step.itemIndex].owner
                        val result = core.manager.input(drop.id, DropInput.TakeAttempt(owner ?: BOT, slot, "left", now))
                        if (result?.intents?.any { it is Intent.AllowTake } == true) {
                            core.containers.takeWithoutPlayer(drop, owner ?: BOT, slot)
                            if (owner != null) personalTakes++
                        }
                    }
                }

                else -> {}
            }
        }
    }

    private fun minute() {
        minutes += core.runtime.report()
        phases +=
            core.manager.drops
                .groupingBy { it.state.phase }
                .eachCount()
        if (minutes.size < MINUTES) return
        val maxMillis = minutes.maxOf { it.maxNanos } / NANOS_PER_MILLI
        report.parent.createDirectories()
        report.writeText(text(maxMillis))
        log("load test: max ${"%.2f".format(Locale.ROOT, maxMillis)} ms per tick, report $report")
        stopServer()
    }

    private fun text(maxMillis: Double): String =
        buildString {
            val ms = { nanos: Long -> "%.2f".format(Locale.ROOT, nanos / NANOS_PER_MILLI) }
            appendLine("# loadTest")
            appendLine()
            appendLine("$target drops, $MINUTES minutes after a ${minuteTicks / TICKS_PER_SECOND} s warm-up.")
            appendLine("${PLAYERS.size} simulated players per personal drop.")
            appendLine("personal_opens=$personalOpens personal_takes=$personalTakes")
            appendLine()
            appendLine("| Minute | Ticks | Max, ms | p99, ms | p95, ms | Mean, ms | Phases |")
            appendLine("| --- | --- | --- | --- | --- | --- | --- |")
            minutes.forEachIndexed { index, minute ->
                val counts =
                    phases[index].entries.sortedBy { it.key }.joinToString { (phase, count) ->
                        "${phase.name.lowercase()} $count"
                    }
                appendLine(
                    "| ${index + 1} | ${minute.ticks} | ${ms(minute.maxNanos)} | ${ms(minute.p99Nanos)} | " +
                        "${ms(minute.p95Nanos)} | ${ms(minute.meanNanos)} | $counts |",
                )
            }
            appendLine()
            appendLine("Work by kind over the last minute, ms in total:")
            appendLine()
            minutes.last().byKindNanos.entries.sortedByDescending { it.value }.forEach { (kind, nanos) ->
                appendLine("- $kind: ${ms(nanos)}")
            }
            appendLine()
            appendLine("Worst single call of each kind over the last minute, ms:")
            appendLine()
            minutes.last().maxByKindNanos.entries.sortedByDescending { it.value }.forEach { (kind, nanos) ->
                appendLine("- $kind: ${ms(nanos)}")
            }
            appendLine()
            appendLine("max_ms=${"%.3f".format(Locale.ROOT, maxMillis)}")
        }

    internal companion object {
        /** The system property that starts the driver; its value is the path of the report. */
        const val PROPERTY = "manna.loadtest"
        const val TARGET = 100
        const val TAKERS = 30
        const val MINUTES = 3
        const val TICKS_PER_SECOND = 20L
        const val MINUTE_TICKS = 60 * TICKS_PER_SECOND
        const val GRID = 10
        const val SPACING = 48.0
        const val HEIGHT = 100.0
        const val WORLD = "world"
        const val BOT = "loadtest-bot"
        val PLAYERS = listOf("$BOT-1", "$BOT-2", "$BOT-3")
        const val NANOS_PER_MILLI = 1_000_000.0
        val TYPES = listOf("load_fast", "load_slow")
    }
}

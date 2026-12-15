// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.runtime

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.TaskHandle
import dev.roxandi.quill.core.Clock
import java.util.logging.Level
import java.util.logging.Logger

/**
 * The heartbeat of Manna on the main thread (ARCHITECTURE section 6). Each tick it wakes the drops whose deadline has
 * come ([wake], required work), queues the periodic checks of this tick's slot ([check], optional work) and closes
 * the tick in the [budget]; a drop that only waits costs nothing (R-PERF-03).
 */
internal class MannaRuntime(
    private val scheduler: RuntimeScheduler,
    private val clock: Clock,
    private val budget: TickBudget,
    private val logger: Logger,
    val load: LoadMeter,
    checkPeriodTicks: Int,
    private val wake: (DropId) -> Unit,
    private val check: (DropId) -> Unit,
    /** Required work of every tick, given the tick number: batched writes, schedules. */
    private val onTick: (Long) -> Unit = {},
    /** Optional work of every tick (R-PERF-04): particles and holograms; skipped while the last one still waits. */
    private val visuals: (Long) -> Unit = {},
) {
    val deadlines = DeadlineWheel<DropId>()
    val checks = SpreadChecks<DropId>(checkPeriodTicks)

    private var tick = 0L
    private var heartbeat: TaskHandle? = null
    private var visualsQueued = false

    fun start() {
        if (heartbeat == null) heartbeat = scheduler.runEveryTick(::tick)
    }

    fun stop() {
        heartbeat?.let(scheduler::cancel)
        heartbeat = null
    }

    /** The work of the last minute, for `/manna debug perf`. */
    fun report(): PerfReport = budget.report()

    /** One tick; public to the module so a test can drive it without a scheduler. */
    fun tick() {
        deadlines.due(clock.nowMillis).forEach { id -> budget.measure(WAKE) { guarded(id, wake) } }
        checks.dueAt(tick).forEach { id -> budget.defer(CHECK) { guarded(id, check) } }
        val current = tick
        budget.measure(PERIODIC) { onTick(current) }
        if (!visualsQueued) {
            visualsQueued = true
            budget.defer(VISUAL) {
                visualsQueued = false
                visuals(current)
            }
        }
        if (tick % LoadMeter.SAMPLE_EVERY_TICKS == 0L) load.sample()
        tick++
        budget.endTick()
    }

    // One broken drop must not stop the others of the tick.
    @Suppress("TooGenericExceptionCaught")
    private fun guarded(
        id: DropId,
        work: (DropId) -> Unit,
    ) {
        try {
            work(id)
        } catch (failure: RuntimeException) {
            logger.log(Level.SEVERE, "drop $id failed on tick $tick", failure)
        }
    }

    private companion object {
        const val WAKE = "wake"
        const val CHECK = "check"
        const val PERIODIC = "periodic"
        const val VISUAL = "visual"
    }
}

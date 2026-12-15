// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.runtime

import dev.roxandi.manna.engine.content.MannaDiagnosticCode
import dev.roxandi.quill.core.Clock
import java.time.Duration

/**
 * The time Manna spends on the main thread, tick by tick (ARCHITECTURE section 7). Required work (a wake, a take, a
 * change of phase) runs at once through [measure]; optional work (holograms, particles, player checks) waits in
 * [defer] and runs at the end of the tick only while the tick is under `perf.soft-limit`, the rest moves to the next
 * tick (R-PERF-04). The only class besides the benchmarks that reads `System.nanoTime`.
 */
internal class TickBudget(
    private val softLimit: Duration,
    private val clock: Clock,
    private val warn: (String) -> Unit,
    private val nanos: () -> Long = System::nanoTime,
) {
    private val optional = ArrayDeque<Pair<String, () -> Unit>>()
    private var spent = 0L
    private val spentByKind = HashMap<String, Long>()

    private val totals = LongArray(WINDOW)
    private val byKind = HashMap<String, LongArray>()
    private var index = 0
    private var recorded = 0
    private var lastWarnAt: Long? = null

    /** Optional work still waiting for a tick with time to spare. */
    val deferred: Int get() = optional.size

    /** Runs required [work] now and counts its time under [kind]. */
    fun <T> measure(
        kind: String,
        work: () -> T,
    ): T {
        val start = nanos()
        try {
            return work()
        } finally {
            val took = nanos() - start
            spent += took
            spentByKind.merge(kind, took, Long::plus)
        }
    }

    /** Queues optional [work] of [kind] for the end of this tick or a later one. */
    fun defer(
        kind: String,
        work: () -> Unit,
    ) {
        optional.addLast(kind to work)
    }

    /** Runs the deferred work while the tick is under the soft limit, then closes the tick. */
    fun endTick() {
        val limit = softLimit.toNanos()
        while (optional.isNotEmpty() && spent < limit) {
            val (kind, work) = optional.removeFirst()
            measure(kind, work)
        }
        if (spent > limit) warnOverLimit()
        record()
    }

    /** The ticks of the last minute: the distribution of [PerfReport] for `loadTest` and `/manna debug perf`. */
    fun report(): PerfReport {
        val ticks = totals.copyOf(recorded).sorted()
        return PerfReport(
            ticks = recorded,
            maxNanos = ticks.lastOrNull() ?: 0L,
            p99Nanos = percentile(ticks, P99),
            p95Nanos = percentile(ticks, P95),
            meanNanos = if (ticks.isEmpty()) 0L else ticks.sum() / ticks.size,
            byKindNanos = byKind.mapValues { (_, values) -> values.sum() }.filterValues { it > 0 },
            maxByKindNanos =
                byKind
                    .mapValues { (_, values) -> (0 until recorded).maxOf { values[it] } }
                    .filterValues { it > 0 },
        )
    }

    private fun record() {
        totals[index] = spent
        byKind.values.forEach { values -> values[index] = 0L }
        spentByKind.forEach { (kind, took) -> byKind.getOrPut(kind) { LongArray(WINDOW) }[index] = took }
        index = (index + 1) % WINDOW
        recorded = minOf(recorded + 1, WINDOW)
        spent = 0L
        spentByKind.clear()
    }

    private fun warnOverLimit() {
        val now = clock.nowMillis
        val last = lastWarnAt
        if (last != null && now - last < WARN_EVERY_MILLIS) return
        lastWarnAt = now
        warn(
            "${MannaDiagnosticCode.PERF_SOFT_LIMIT.id}: Manna spent ${spent / NANOS_PER_MILLI} ms on one tick, " +
                "over perf.soft-limit of ${softLimit.toMillis()} ms; optional work moves to the next tick",
        )
    }

    private fun percentile(
        sorted: List<Long>,
        fraction: Double,
    ): Long = if (sorted.isEmpty()) 0L else sorted[((sorted.size - 1) * fraction).toInt()]

    private companion object {
        /** One minute of ticks. */
        const val WINDOW = 1_200
        const val WARN_EVERY_MILLIS = 60_000L
        const val NANOS_PER_MILLI = 1_000_000L
        const val P99 = 0.99
        const val P95 = 0.95
    }
}

/**
 * The work of Manna per tick over the last minute, in nanoseconds; [byKindNanos] sums each kind and [maxByKindNanos]
 * holds the worst single call of each kind, so a spike can be attributed without a profiler.
 */
internal data class PerfReport(
    val ticks: Int,
    val maxNanos: Long,
    val p99Nanos: Long,
    val p95Nanos: Long,
    val meanNanos: Long,
    val byKindNanos: Map<String, Long>,
    val maxByKindNanos: Map<String, Long> = emptyMap(),
)

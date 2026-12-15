// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.runtime

import dev.roxandi.quill.testkit.VirtualClock
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Duration

@Tag("R-PERF-04")
class TickBudgetTest {
    private val clock = VirtualClock()
    private val warnings = mutableListOf<String>()

    /** A stopwatch the work moves by hand: an "artificial delay" costs no real time. */
    private var nanos = 0L

    private val budget = TickBudget(Duration.ofMillis(30), clock, { warnings += it }, { nanos })

    private fun work(millis: Long) {
        nanos += millis * 1_000_000
    }

    @Test
    fun `optional work runs at the end of a tick under the soft limit`() {
        val ran = mutableListOf<String>()
        budget.measure("wake") { work(5) }
        budget.defer("hologram") { ran += "hologram" }
        budget.defer("check") { ran += "check" }

        budget.endTick()

        ran shouldContainExactly listOf("hologram", "check")
        budget.deferred shouldBe 0
        warnings shouldHaveSize 0
    }

    @Test
    fun `over the soft limit optional work moves to the next tick and required work still runs`() {
        val ran = mutableListOf<String>()
        var required = false
        budget.measure("wake") { work(40) }
        budget.measure("take") { required = true }
        budget.defer("hologram") { ran += "hologram" }

        budget.endTick()

        required shouldBe true
        ran shouldHaveSize 0
        budget.deferred shouldBe 1

        budget.endTick()
        ran shouldContainExactly listOf("hologram")
    }

    @Test
    fun `optional work stops as soon as the tick reaches the limit`() {
        val ran = mutableListOf<Int>()
        repeat(5) { index ->
            budget.defer("particles") {
                ran += index
                work(12)
            }
        }

        budget.endTick()

        // 0 + 12 + 12 = 24 ms < 30 lets a third run; 36 ms stops the rest.
        ran shouldContainExactly listOf(0, 1, 2)
        budget.deferred shouldBe 2
    }

    @Test
    fun `MN-PERF-001 is warned at most once a minute`() {
        repeat(3) {
            budget.measure("wake") { work(31) }
            budget.endTick()
        }
        warnings shouldHaveSize 1
        warnings.single() shouldStartWith "MN-PERF-001"

        clock.advanceTicks(1_200)
        budget.measure("wake") { work(31) }
        budget.endTick()
        warnings shouldHaveSize 2
    }

    @Test
    fun `the report gives max, percentiles, mean and time by kind of the last minute`() {
        repeat(100) { tick ->
            budget.measure("wake") { work(tick + 1L) }
            budget.endTick()
        }

        val report = budget.report()

        report.ticks shouldBe 100
        report.maxNanos shouldBe 100 * MS
        report.p99Nanos shouldBe 99 * MS
        report.p95Nanos shouldBe 95 * MS
        report.meanNanos shouldBe 50 * MS + MS / 2
        report.byKindNanos shouldBe mapOf("wake" to 5_050 * MS)
    }

    @Test
    fun `the report keeps only the last minute of ticks`() {
        budget.measure("old") { work(1) }
        budget.endTick()
        repeat(1_200) {
            budget.measure("wake") { work(2) }
            budget.endTick()
        }

        val report = budget.report()

        report.ticks shouldBe 1_200
        report.maxNanos shouldBe 2 * MS
        report.byKindNanos shouldBe mapOf("wake" to 2_400 * MS)
    }

    @Test
    fun `an empty report is zero`() {
        budget.report() shouldBe PerfReport(0, 0, 0, 0, 0, emptyMap())
    }

    @Test
    fun `failing required work is still counted`() {
        shouldThrow<IllegalStateException> { budget.measure("wake") { work(40).also { error("boom") } } }
        budget.defer("hologram") {}

        budget.endTick()

        budget.deferred shouldBe 1
    }

    private companion object {
        const val MS = 1_000_000L
    }
}

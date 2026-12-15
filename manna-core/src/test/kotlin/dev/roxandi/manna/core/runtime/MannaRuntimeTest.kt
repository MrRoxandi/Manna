// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.runtime

import dev.roxandi.manna.api.DropId
import dev.roxandi.quill.testkit.VirtualClock
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import org.mockbukkit.mockbukkit.plugin.PluginMock
import java.time.Duration

class MannaRuntimeTest {
    private lateinit var server: ServerMock
    private lateinit var plugin: PluginMock
    private val clock = VirtualClock()
    private val woken = mutableListOf<DropId>()
    private val checked = mutableListOf<DropId>()
    private var nanos = 0L
    private var mspt = 4.0

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
        plugin = MockBukkit.createMockPlugin("Manna")
    }

    @AfterEach
    fun tearDown() {
        MockBukkit.unmock()
    }

    private fun runtime(
        wake: (DropId) -> Unit = { woken += it },
        check: (DropId) -> Unit = { checked += it },
    ) = MannaRuntime(
        scheduler = MannaScheduler(plugin, folia = false),
        clock = clock,
        budget = TickBudget(Duration.ofMillis(30), clock, {}, { nanos }),
        logger = plugin.logger,
        load = LoadMeter({ 20.0 }, { mspt }),
        checkPeriodTicks = 20,
        wake = wake,
        check = check,
    )

    /** One server tick of 50 ms of virtual time. */
    private fun tick(count: Long = 1) =
        repeat(count.toInt()) {
            clock.advanceTicks(1)
            server.scheduler.performOneTick()
        }

    @Test
    @Tag("R-PERF-03")
    fun `of 100 drops a tick wakes only those whose deadline has come`() {
        val runtime = runtime().also(MannaRuntime::start)
        val drops = (1..100).map { DropId("drop-$it") }
        // Drops 1..10 wake in 5 ticks, the other 90 wait an hour.
        drops.forEachIndexed { index, id ->
            runtime.deadlines.schedule(id, clock.nowMillis + if (index < 10) 250 else 3_600_000)
        }

        tick(4)
        woken.size shouldBe 0
        tick(1)
        woken shouldContainExactly drops.take(10)
        tick(100)
        woken.size shouldBe 10
        runtime.deadlines.size shouldBe 90
    }

    @Test
    @Tag("R-PERF-03")
    fun `the checks of 100 drops are spread over the ticks of the period`() {
        val runtime = runtime().also(MannaRuntime::start)
        val drops = (1..100).map { DropId("drop-$it") }
        drops.forEach(runtime.checks::add)

        val perTick =
            (0 until 20).map {
                val before = checked.size
                tick()
                checked.size - before
            }

        checked shouldContainExactlyInAnyOrder drops
        perTick.max() shouldBeLessThanOrEqual 15
    }

    @Test
    @Tag("R-PERF-04")
    fun `under an artificial delay the checks move to a later tick but wakes do not`() {
        val drops = (1..100).map { DropId("drop-$it") }
        val runtime =
            runtime(wake = {
                woken += it
                nanos += 40_000_000
            })
        drops.forEach(runtime.checks::add)
        runtime.deadlines.schedule(DropId("slow"), clock.nowMillis)
        val firstSlot = runtime.checks.dueAt(0)

        runtime.tick()

        woken shouldContainExactly listOf(DropId("slow"))
        checked.size shouldBe 0
        runtime.tick()
        checked shouldContainExactlyInAnyOrder firstSlot + runtime.checks.dueAt(1)
    }

    @Test
    fun `a failing drop does not stop the other drops of the tick`() {
        val runtime =
            runtime(wake = {
                if (it.value == "broken") error("boom")
                woken += it
            })
        runtime.deadlines.schedule(DropId("broken"), clock.nowMillis)
        runtime.deadlines.schedule(DropId("fine"), clock.nowMillis)

        runtime.tick()

        woken shouldContainExactly listOf(DropId("fine"))
    }

    @Test
    fun `stop ends the heartbeat and start twice runs one`() {
        val runtime = runtime()
        runtime.start()
        runtime.start()
        runtime.deadlines.schedule(DropId("a"), clock.nowMillis + 50)
        runtime.deadlines.schedule(DropId("b"), clock.nowMillis + 50)

        tick()
        woken.size shouldBe 2

        runtime.stop()
        runtime.deadlines.schedule(DropId("c"), clock.nowMillis)
        tick()
        woken.size shouldBe 2
    }

    @Test
    fun `the load meter is sampled every hundred ticks`() {
        val runtime = runtime()

        repeat(100) { runtime.tick() }
        mspt = 10.0
        runtime.tick()
        runtime.load.mspt shouldBe 7.0
    }
}

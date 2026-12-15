// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.runtime

import dev.roxandi.manna.engine.domain.Interval
import dev.roxandi.manna.engine.schedule.PickWeight
import dev.roxandi.manna.engine.schedule.ScheduleDef
import dev.roxandi.manna.engine.schedule.ScheduleEngine
import dev.roxandi.manna.engine.schedule.ScheduleLimits
import dev.roxandi.manna.engine.schedule.ScheduleState
import dev.roxandi.manna.engine.schedule.SpawnRequest
import dev.roxandi.quill.core.SeededRandom
import dev.roxandi.quill.core.value.QDuration
import dev.roxandi.quill.testkit.VirtualClock
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Instant
import kotlin.time.Duration.Companion.minutes

class ScheduleRunnerTest {
    private val clock = VirtualClock()
    private val requests = mutableListOf<SpawnRequest>()
    private val saved = mutableListOf<Map<String, ScheduleState>>()
    private var counts = DropCounts()

    private fun def(
        id: String,
        priority: Int = 0,
        conditions: List<String> = emptyList(),
        limits: ScheduleLimits = ScheduleLimits(),
    ) = ScheduleDef(
        id = id,
        every = Interval.Fixed(QDuration.ofMillis(600_000)),
        pick = mapOf("common" to PickWeight.Fixed(1.0)),
        conditions = conditions,
        limits = limits,
        priority = priority,
    )

    private fun facts() =
        ServerFacts(
            online = 10,
            maxPlayers = 100,
            tps = 20.0,
            mspt = 5.0,
            uptime = 1,
            worlds = listOf("world"),
            random = SeededRandom(1),
            now = Instant.ofEpochMilli(clock.nowMillis).atZone(clock.zone),
            restartAt = null,
            drops = counts,
            worldStates = emptyMap(),
            players = emptyList(),
        )

    private fun runner(vararg defs: ScheduleDef) =
        ScheduleRunner(
            engine = ScheduleEngine(clock, SeededRandom(3), checks = ScheduleRunner.checks(Conditions(clock) {})),
            defs = defs.toList(),
            clock = clock,
            facts = ::facts,
            spawn = { requests += it },
            save = { saved += it },
        )

    @Test
    @Tag("R-SCH-10")
    fun `two schedules due in one tick fire in the order of priority`() {
        val runner = runner(def("b", priority = 1), def("a", priority = 0))
        runner.start(emptyMap())
        clock.advance(10.minutes)

        runner.tick()

        requests.map { it.caller } shouldContainExactly listOf("schedule:a", "schedule:b")
        saved.last().keys shouldBe setOf("a", "b")
    }

    @Test
    @Tag("R-SCH-09")
    fun `start keeps a stored moment that has not come and nothing fires before it`() {
        val runner = runner(def("a"))
        val stored = ScheduleState(nextAt = clock.nowMillis + 3_600_000, paused = true)

        runner.start(mapOf("a" to stored, "removed" to ScheduleState()))
        runner.tick()

        runner.states shouldBe mapOf("a" to stored)
        requests shouldHaveSize 0
    }

    @Test
    @Tag("R-SCH-06")
    fun `the checks fail on a reached limit and on conditions that do not hold`() {
        counts = DropCounts(activeByType = mapOf("common" to 3))

        ScheduleRunner
            .checks(Conditions(clock) {})
            .failure(
                def("a", limits = ScheduleLimits(activeTotal = 3)),
                0,
                facts(),
            ).shouldNotBeNull() shouldContain
            "active_total"
        ScheduleRunner
            .checks(Conditions(clock) {})
            .failure(
                def("b", conditions = listOf("online > 50")),
                0,
                facts(),
            ).shouldNotBeNull() shouldContain
            "conditions"
        ScheduleRunner.checks(Conditions(clock) {}).failure(def("c"), 0, facts()) shouldBe null
        ScheduleRunner
            .checks(
                Conditions(clock) {
                },
            ).failure(def("d", conditions = listOf("online > 5", "tps > 1")), 0, facts()) shouldBe
            null
    }
}

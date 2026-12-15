// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.schedule

import dev.roxandi.manna.engine.content.MannaContentCompiler
import dev.roxandi.manna.engine.content.MannaEnvironment
import dev.roxandi.quill.core.Severity
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.time.DayOfWeek
import java.time.ZoneOffset
import kotlin.io.path.createParentDirectories
import kotlin.io.path.writeText

class ScheduleDefTest {
    private val utc = ZoneOffset.UTC

    @Test
    @Tag("R-SCH-07")
    fun `on_fail reads skip, retry and wait_until_true with the defaults of the DSL`() {
        OnFail.parse("skip") shouldBe OnFail.Skip
        OnFail.parse("retry(5m, 3)") shouldBe OnFail.Retry(interval = minutes(5), times = 3)
        OnFail.parse("retry(2m)") shouldBe OnFail.Retry(interval = minutes(2), times = ScheduleDef.DEFAULT_RETRIES)
        OnFail.parse("retry") shouldBe
            OnFail.Retry(interval = ScheduleDef.DEFAULT_RETRY, times = ScheduleDef.DEFAULT_RETRIES)
        OnFail.parse("wait_until_true(30m)", poll = seconds(10)) shouldBe
            OnFail.WaitUntilTrue(duration = minutes(30), poll = seconds(10))
        OnFail.parse("wait_until_true") shouldBe
            OnFail.WaitUntilTrue(duration = OnFail.DEFAULT_WAIT, poll = ScheduleDef.DEFAULT_POLL)
    }

    @Test
    @Tag("R-SCH-09")
    fun `catch_up takes its keys and refuses anything else with the safe default`() {
        CatchUp.of("run_once") shouldBe CatchUp.RUN_ONCE
        CatchUp.of(" SKIP ") shouldBe CatchUp.SKIP
        CatchUp.of("later") shouldBe CatchUp.SKIP
    }

    @Test
    @Tag("R-SCH-04")
    fun `days of a text allow short and long names in any case`() {
        Recurrence.daysOf("MON,TUE") shouldBe setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY)
        Recurrence.daysOf("Friday") shouldBe setOf(DayOfWeek.FRIDAY)
        Recurrence.daysOf("  sat  ") shouldBe setOf(DayOfWeek.SATURDAY)
        Recurrence.daysOf("MON-fri") shouldBe
            setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
        Recurrence.daysOf("") shouldBe emptySet()
    }

    @Test
    @Tag("R-SCH-05")
    fun `a weighted pick gives every type its share and honours the ticket ends`() {
        val weights = mapOf("a" to 1.0, "b" to 3.0, "zero" to 0.0)
        Recurrence.pick(weights, 0.0) shouldBe "a"
        Recurrence.pick(weights, 0.24) shouldBe "a"
        Recurrence.pick(weights, 0.26) shouldBe "b"
        Recurrence.pick(weights, 1.0) shouldBe "b"
        Recurrence.pick(mapOf("zero" to 0.0), 0.5) shouldBe ""
    }

    @Test
    @Tag("R-SCH-05")
    fun `pick weights of a tree read numbers and formulas`() {
        val weights = ScheduleDef.pick(mapOf("common" to " 50 ", "storm" to "=weather('world') == 'thunder' ? 40 : 0"))
        weights.getValue("common") shouldBe PickWeight.Fixed(50.0)
        (weights.getValue("storm") is PickWeight.Formula) shouldBe true
        ScheduleDef.pick(mapOf("broken" to "abc")).getValue("broken") shouldBe PickWeight.Fixed(0.0)
    }

    @Test
    @Tag("R-SCH-07")
    fun `on_fail reads missing and broken arguments with the defaults`() {
        OnFail.parse("retry(abc, x)") shouldBe
            OnFail.Retry(interval = ScheduleDef.DEFAULT_RETRY, times = ScheduleDef.DEFAULT_RETRIES)
        OnFail.parse("wait_until_true(abc)") shouldBe
            OnFail.WaitUntilTrue(duration = OnFail.DEFAULT_WAIT, poll = ScheduleDef.DEFAULT_POLL)
        OnFail.parse("retry(5m,)") shouldBe
            OnFail.Retry(interval = minutes(5), times = ScheduleDef.DEFAULT_RETRIES)
        OnFail.parse("retry(,3)") shouldBe
            OnFail.Retry(interval = ScheduleDef.DEFAULT_RETRY, times = 3)
    }

    @Test
    @Tag("R-SCH-02")
    fun `a one-value range keeps its value and invalid limits are no limit`() {
        val recurrence = Recurrence(ScheduleDef(id = "one", every = interval("1h")), utc)

        recurrence.delay(interval("1h", "1h"), FixedRandom(0.5)) shouldBe hours(1)
        ScheduleDef.limits("x", "y", "z", "bad") shouldBe ScheduleLimits(null, null, null, null)
        Recurrence.pick(mapOf("a" to 0.0), 0.5) shouldBe ""
        Recurrence.pick(mapOf("a" to 1.0), 1.0) shouldBe "a"
    }

    @Test
    @Tag("R-SCH-06")
    fun `limits check each kind on its own and pass when it is not reached`() {
        val facts = FakeFacts(seeded(1))
        facts.worlds = listOf("a", "b")
        facts.perWorld["a"] = 1

        ScheduleLimits(activePerWorld = 2).exceeded(facts, "common") shouldBe null
        facts.perWorld["a"] = 2
        facts.perWorld["b"] = 2
        ScheduleLimits(activePerWorld = 2).exceeded(facts, "common") shouldBe "active_per_world 2 reached in [a, b]"
        ScheduleLimits(activeTotal = 5).exceeded(facts, "common") shouldBe null
        ScheduleLimits(activePerType = 2).exceeded(facts, "common") shouldBe null
        ScheduleLimits(cooldownPerType = dur("2m")).exceeded(facts, "common") shouldBe null
    }

    @Test
    @Tag("R-SCH-06")
    fun `limits skip a check whose type or worlds are absent`() {
        val facts = FakeFacts(seeded(1))
        facts.worlds = emptyList()

        ScheduleLimits(activePerWorld = 2).exceeded(facts, "common") shouldBe null
        ScheduleLimits(activePerType = 2).exceeded(facts, null) shouldBe null
        ScheduleLimits(cooldownPerType = dur("2m")).exceeded(facts, null) shouldBe null
        ScheduleLimits(activeTotal = 1).exceeded(facts, "common") shouldBe null
    }

    @Test
    @Tag("R-SCH-06")
    fun `limits read whole numbers and a duration`() {
        val limits =
            ScheduleDef.limits(
                activeTotal = "3",
                activePerWorld = "x",
                activePerType = null,
                cooldownPerType = "20m",
            )
        limits.activeTotal shouldBe 3
        limits.activePerWorld shouldBe null
        limits.activePerType shouldBe null
        limits.cooldownPerType?.millis shouldBe minutes(20)
    }

    @Test
    @Tag("R-SCH-03")
    fun `a window and a duration of the DSL are read like the compiler reads them`() {
        ScheduleDef.window("18:00-23:30")?.start?.hour shouldBe 18
        ScheduleDef.window("not a window") shouldBe null
        ScheduleDef.duration("1h30m")?.millis shouldBe minutes(90)
        ScheduleDef.duration("nonsense") shouldBe null
    }

    @Test
    @Tag("R-SCH-05")
    fun `the scope of a schedule holds the always names only`() {
        val scope = ScheduleScope.always()
        scope.declares("online") shouldBe true
        scope.declares("drop") shouldBe false
        scope.declares("loc") shouldBe false
    }

    @Test
    @Tag("MN-COND-001")
    fun `a drop function in a schedule condition is reported as the wrong context`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", "config-version: 1\n")
        write(
            root,
            "schedules/bad.yml",
            """
            config-version: 1
            every: 1h
            pick: {common: 1}
            conditions: ["players_near(10) > 0"]
            """,
        )

        val diagnostics = compiler().compile(root).diagnostics.filter { it.code.id == "MN-COND-001" }

        diagnostics.size shouldBe 1
        diagnostics.single().severity shouldBe Severity.ERROR
        diagnostics.single().pos.file shouldBe "schedules/bad.yml"
        diagnostics.single().pos.line shouldBe 4
    }

    @Test
    @Tag("MN-COND-001")
    fun `a spawn variable in a pick weight is reported as the wrong context`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", "config-version: 1\n")
        write(
            root,
            "schedules/weight.yml",
            """
            config-version: 1
            every: 1h
            pick: {rare: "=biome == 'minecraft:plains' ? 10 : 0"}
            """,
        )

        val diagnostics = compiler().compile(root).diagnostics.filter { it.code.id == "MN-COND-001" }

        diagnostics.size shouldBe 1
        diagnostics.single().severity shouldBe Severity.ERROR
    }

    @Test
    @Tag("R-COND-01")
    @Tag("R-COND-04")
    fun `always functions of a schedule condition compile`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", "config-version: 1\n")
        write(
            root,
            "schedules/good.yml",
            """
            config-version: 1
            every: 1h
            pick: {common: 1, rare: "=online > 25 ? 10 : 0"}
            conditions: ["online >= 5", "weather('world') == 'clear'", "not restart_soon(10m)"]
            """,
        )

        val result = compiler().compile(root)

        result.diagnostics.filter { it.severity == Severity.ERROR } shouldBe emptyList()
        result.snapshot
            ?.schedules
            ?.get("good")
            ?.conditions
            ?.size shouldBe 3
    }

    private fun compiler(): MannaContentCompiler = MannaContentCompiler(MannaEnvironment(knownWorlds = setOf("world")))

    private fun write(
        root: Path,
        path: String,
        text: String,
    ) {
        root.resolve(path).createParentDirectories().writeText(text.trimIndent() + "\n")
    }

    private fun seconds(n: Long): Long = n * 1_000
}

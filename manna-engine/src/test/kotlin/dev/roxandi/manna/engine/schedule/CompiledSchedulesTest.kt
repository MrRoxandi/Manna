// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.schedule

import dev.roxandi.manna.engine.domain.Interval
import dev.roxandi.quill.core.value.QDuration
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import dev.roxandi.manna.engine.domain.PickWeight as CompiledWeight
import dev.roxandi.manna.engine.domain.ScheduleDef as CompiledSchedule
import dev.roxandi.manna.engine.domain.ScheduleLimits as CompiledLimits

@Tag("R-SCH-05")
class CompiledSchedulesTest {
    private val compiled =
        CompiledSchedule(
            id = "evening",
            enabled = true,
            every = null,
            cron = null,
            windows = emptyList(),
            days = listOf(DayOfWeek.FRIDAY, DayOfWeek.FRIDAY),
            pick =
                mapOf(
                    "common" to CompiledWeight.Fixed(3.0),
                    "rare" to CompiledWeight.Formula("=online > 25 ? 1 : 0"),
                ),
            conditions = listOf("online >= 5"),
            limits =
                CompiledLimits(
                    activeTotal = 3,
                    activePerWorld = 2,
                    activePerType = 1,
                    cooldownPerType = QDuration(20),
                ),
            onFail = "wait_until_true(10m)",
            catchUp = "run_once",
            priority = 4,
        )

    @Test
    fun `a compiled schedule keeps its moments, picks, limits and failure rule`() {
        val def = compiled.toEngine(poll = 15_000)

        def.id shouldBe "evening"
        def.days shouldBe setOf(DayOfWeek.FRIDAY)
        def.pick["common"] shouldBe PickWeight.Fixed(3.0)
        def.pick["rare"].shouldBeInstanceOf<PickWeight.Formula>().text shouldBe "=online > 25 ? 1 : 0"
        def.conditions shouldBe listOf("online >= 5")
        def.limits shouldBe ScheduleLimits(QDuration(20), 3, 2, 1)
        def.onFail shouldBe OnFail.WaitUntilTrue(600_000, 15_000)
        def.catchUp shouldBe CatchUp.RUN_ONCE
        def.priority shouldBe 4
        def.poll shouldBe 15_000
    }

    @Test
    fun `an unevaluated formula weighs nothing`() {
        val formula =
            compiled
                .toEngine()
                .pick
                .getValue("rare")
                .shouldBeInstanceOf<PickWeight.Formula>()

        formula.evaluate(
            FakeFacts(
                dev.roxandi.quill.testkit
                    .SeededRandom(1),
            ),
        ) shouldBe 0.0
    }

    @Test
    fun `the interval is kept`() {
        val every = Interval.Fixed(QDuration(1_200))

        compiled.copy(every = every).toEngine().every shouldBe every
    }
}

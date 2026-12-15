// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.despawn

import dev.roxandi.manna.engine.domain.DespawnRule
import dev.roxandi.manna.engine.machine.DropPhase
import dev.roxandi.quill.core.value.QDuration
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

class DespawnEvaluatorTest {
    private fun rule(
        idle: Long? = null,
        emptyFor: Long? = null,
        maxAge: Long? = null,
        whenCondition: String? = null,
        reason: String? = null,
        radius: Int = 32,
        unload: String? = null,
    ) = DespawnRule(
        idle = idle?.let(QDuration::ofMillis),
        idleRadius = radius,
        emptyFor = emptyFor?.let(QDuration::ofMillis),
        maxAge = maxAge?.let(QDuration::ofMillis),
        whenCondition = whenCondition,
        reason = reason,
        onChunkUnload = unload,
    )

    private fun check(
        now: Long,
        phase: DropPhase = DropPhase.OPEN,
        nearest: Double? = null,
        empty: Boolean = false,
    ) = DespawnCheck(now, phase, createdAt = 0, nearest = nearest, empty = empty)

    @Test
    @Tag("R-DESP-02")
    fun `idle counts from the last player within the radius`() {
        val rules = listOf(rule(idle = 900_000))
        var watch: DespawnWatch? = null

        fun at(
            now: Long,
            nearest: Double? = null,
        ): String? =
            DespawnEvaluator
                .evaluate(rules, check(now, nearest = nearest), watch) { false }
                .also {
                    watch =
                        it.watch
                }.reason

        at(0).shouldBeNull()
        at(600_000, nearest = 10.0).shouldBeNull()
        at(1_400_000, nearest = 40.0).shouldBeNull()
        at(1_500_000) shouldBe "despawn:idle"
    }

    @Test
    @Tag("R-DESP-02")
    fun `empty_for counts while the container stays empty`() {
        val rules = listOf(rule(emptyFor = 20_000))
        var watch: DespawnWatch? = null

        fun at(
            now: Long,
            empty: Boolean,
        ): String? =
            DespawnEvaluator
                .evaluate(rules, check(now, empty = empty), watch) { false }
                .also {
                    watch =
                        it.watch
                }.reason

        at(0, empty = true).shouldBeNull()
        at(10_000, empty = false).shouldBeNull()
        at(15_000, empty = true).shouldBeNull()
        at(34_000, empty = true).shouldBeNull()
        at(35_000, empty = true) shouldBe "despawn:empty_for"
    }

    @Test
    @Tag("R-DESP-01")
    fun `the first rule that holds names the reason`() {
        val rules = listOf(rule(whenCondition = "online < 2", reason = "server_empty"), rule(maxAge = 50))
        DespawnEvaluator.evaluate(rules, check(50), null) { true }.reason shouldBe "despawn:server_empty"
        DespawnEvaluator.evaluate(rules, check(50), null) { false }.reason shouldBe "despawn:max_age"
        DespawnEvaluator.evaluate(listOf(rule(whenCondition = "x")), check(50), null) { true }.reason shouldBe
            "despawn:when"
    }

    @Test
    @Tag("R-DESP-04")
    fun `before the landing only when and max_age count`() {
        val rules = listOf(rule(idle = 0), rule(emptyFor = 0), rule(maxAge = 7_200_000))
        val falling = check(3_000_000, phase = DropPhase.FALLING, empty = true)
        val result = DespawnEvaluator.evaluate(rules, falling, null) { false }
        result.reason.shouldBeNull()
        DespawnEvaluator.evaluate(rules, falling.copy(now = 7_200_000), null) { false }.reason shouldBe
            "despawn:max_age"
    }

    @Test
    fun `on_chunk_unload is no periodic check`() {
        DespawnEvaluator.evaluate(listOf(rule(unload = "despawn")), check(50), null) { true }.reason.shouldBeNull()
    }
}

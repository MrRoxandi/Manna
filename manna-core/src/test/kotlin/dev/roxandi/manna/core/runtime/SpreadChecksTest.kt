// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.runtime

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Tag("R-PERF-03")
class SpreadChecksTest {
    private val ids = (1..100).map { "drop-$it" }

    @Test
    fun `a period checks every drop exactly once, in the slot of its hash modulo the period`() {
        val checks = SpreadChecks<String>(20)
        ids.forEach(checks::add)

        val seen =
            (0L until 20L).flatMap { tick ->
                checks.dueAt(tick).onEach { Math.floorMod(it.hashCode(), 20) shouldBe tick.toInt() }
            }

        seen shouldContainExactlyInAnyOrder ids
    }

    @Test
    fun `the checks are spread over the ticks of the period`() {
        val checks = SpreadChecks<String>(20)
        ids.forEach(checks::add)

        // 100 drops over 20 ticks average 5 a tick; no tick takes a large share of them.
        (0L until 20L).forEach { tick -> checks.dueAt(tick).size shouldBeLessThanOrEqual 15 }
        (0L until 20L).count { checks.dueAt(it).isNotEmpty() } shouldBe 20
    }

    @Test
    fun `the slots repeat every period and a removed key is no longer checked`() {
        val checks = SpreadChecks<String>(20)
        ids.forEach(checks::add)
        val slot = checks.slotOf("drop-7").toLong()

        checks.dueAt(slot + 40) shouldBe checks.dueAt(slot)
        checks.remove("drop-7")
        checks.dueAt(slot) shouldNotContain "drop-7"
    }

    @Test
    fun `a period below one tick is refused`() {
        shouldThrow<IllegalArgumentException> { SpreadChecks<String>(0) }
    }
}

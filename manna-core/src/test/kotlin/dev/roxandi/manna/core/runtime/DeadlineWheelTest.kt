// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.runtime

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Tag("R-PERF-03")
class DeadlineWheelTest {
    @Test
    fun `due takes out only the keys whose deadline has come, earliest first`() {
        val wheel = DeadlineWheel<String>()
        wheel.schedule("late", 300)
        wheel.schedule("early", 100)
        wheel.schedule("same", 100)

        wheel.due(99).shouldBeEmpty()
        wheel.due(200) shouldContainExactly listOf("early", "same")
        wheel.size shouldBe 1
        wheel.due(200).shouldBeEmpty()
        wheel.due(300) shouldContainExactly listOf("late")
    }

    @Test
    fun `a new deadline replaces the old one and null removes it`() {
        val wheel = DeadlineWheel<String>()
        wheel.schedule("a", 100)
        wheel.schedule("a", 500)

        wheel.deadlineOf("a") shouldBe 500
        wheel.due(100).shouldBeEmpty()
        wheel.schedule("a", null)
        wheel.deadlineOf("a") shouldBe null
        wheel.size shouldBe 0
    }

    @Test
    fun `cancel keeps the other keys of the same moment and ignores an unknown key`() {
        val wheel = DeadlineWheel<String>()
        wheel.schedule("a", 100)
        wheel.schedule("b", 100)

        wheel.cancel("a")
        wheel.cancel("unknown")
        wheel.due(100) shouldContainExactly listOf("b")
    }
}

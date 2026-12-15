// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.carrier

import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Tag("R-CAR-02")
class FallPathTest {
    // 6 blocks a second.
    private val speed = 6.0 / 1000

    @Test
    fun `without a brake the height falls at the speed`() {
        val path = FallPath(120.0, speed, 0.0, 0.3)
        path.millis shouldBe 20_000
        path.heightAt(0) shouldBe 120.0
        path.heightAt(10_000) shouldBe (60.0 plusOrMinus 1e-9)
        path.heightAt(20_000) shouldBe 0.0
        path.heightAt(-5) shouldBe 120.0
    }

    @Test
    fun `the last blocks of the brake are slower`() {
        val path = FallPath(120.0, speed, 6.0, 0.5)
        // 114 blocks at 6/s, then 6 blocks at 3/s.
        path.millis shouldBe 21_000
        path.heightAt(19_000) shouldBe (6.0 plusOrMinus 1e-9)
        path.heightAt(20_000) shouldBe (3.0 plusOrMinus 1e-9)
        path.heightAt(21_000) shouldBe 0.0
    }

    @Test
    fun `a brake longer than the fall brakes the whole way`() {
        val path = FallPath(10.0, speed, 50.0, 1.0)
        path.millis shouldBe 1_666
        path.heightAt(0) shouldBe 10.0
    }

    @Test
    fun `no height or no speed lands at once`() {
        FallPath(0.0, speed, 0.0, 0.3).millis shouldBe 0
        FallPath(10.0, 0.0, 0.0, 0.3).millis shouldBe 0
        FallPath(10.0, 0.0, 0.0, 0.3).heightAt(0) shouldBe 0.0
    }
}

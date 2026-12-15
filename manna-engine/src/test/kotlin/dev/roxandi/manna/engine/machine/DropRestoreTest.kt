// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.machine

import dev.roxandi.manna.engine.domain.CarrierKind
import dev.roxandi.manna.engine.domain.OpeningMode
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Tag("R-PERS-02")
@Tag("R-PERS-03")
class DropRestoreTest {
    private val rules =
        MachineRules(
            announceEnabled = true,
            announced = 120_000,
            carrier = CarrierKind.SKY_FALL,
            fall = 20_000,
            lock = 90_000,
            maxWait = 600_000,
            opening = OpeningRules(OpeningMode.HOLD, 8_000, 3, 45.0, emptySet(), emptySet(), true, "pause", 0, 0),
            openTimeout = 300_000,
            persist = true,
            chunkUnloadDespawns = false,
        )

    private val savedAt = 1_000_000L
    private val now = 1_600_000L

    private fun state(phase: DropPhase) =
        DropState(
            id = "d",
            phase = phase,
            since = 990_000,
            createdAt = 900_000,
            deadline = 1_050_000,
            holds = mapOf("Steve" to 4_000L),
            viewers = setOf("Alex"),
            nearby = mapOf("Steve" to 2.0),
            playersInRadii = mapOf(10 to setOf("Steve")),
            clicks = mapOf("Steve" to ClickState(1, 2)),
            progressMarks = mapOf("Steve" to setOf(25)),
        )

    @Test
    fun `announced continues with the time it had left, the offline time does not count`() {
        val restored = DropRestore.restore(state(DropPhase.ANNOUNCED), savedAt, now, rules)

        restored.phase shouldBe DropPhase.ANNOUNCED
        restored.since shouldBe 1_590_000
        restored.deadline shouldBe 1_650_000
        restored.deadline!! - now shouldBe 1_050_000 - savedAt
    }

    @Test
    fun `max_age keeps counting by the wall clock`() {
        DropRestore.restore(state(DropPhase.OPEN), savedAt, now, rules).createdAt shouldBe 900_000
    }

    @Test
    fun `what the players were doing is gone`() {
        val restored = DropRestore.restore(state(DropPhase.REVEALING), savedAt, now, rules)

        restored.holds shouldBe emptyMap()
        restored.viewers shouldBe emptySet()
        restored.nearby shouldBe emptyMap()
        restored.playersInRadii shouldBe emptyMap()
        restored.clicks shouldBe emptyMap()
        restored.progressMarks shouldBe emptyMap()
    }

    @Test
    fun `falling lands at once on the next wake`() {
        val restored = DropRestore.restore(state(DropPhase.FALLING), savedAt, now, rules)

        restored.phase shouldBe DropPhase.FALLING
        restored.deadline shouldBe now
    }

    @Test
    fun `opening goes back to landed, unlocked and waiting for an opener`() {
        val restored = DropRestore.restore(state(DropPhase.OPENING), savedAt, now, rules)

        restored.phase shouldBe DropPhase.LANDED
        restored.unlocked shouldBe true
        restored.holds shouldBe emptyMap()
        restored.deadline shouldBe restored.since + rules.maxWait
    }

    @Test
    fun `revealing keeps the revealed items and continues the plan from the next one`() {
        val item = RevealedItem(RevealStep(at = 0, slot = 4, itemIndex = 0), revealedAt = 995_000)
        val saved =
            state(DropPhase.REVEALING).copy(
                revealedSlots = mapOf(4 to item),
                revealed = 1,
                nextStep = 1,
                revealDue = listOf(995_000, 1_010_000),
            )

        val restored = DropRestore.restore(saved, savedAt, now, rules)

        restored.revealedSlots shouldBe mapOf(4 to item)
        restored.nextStep shouldBe 1
        restored.revealDue shouldBe listOf(1_595_000, 1_610_000)
    }

    @Test
    fun `a clock that went back counts no offline time and an ended drop stays as it is`() {
        DropRestore.restore(state(DropPhase.OPEN), savedAt, savedAt - 10, rules).since shouldBe 990_000
        val ended = state(DropPhase.ENDED)
        DropRestore.restore(ended, savedAt, now, rules) shouldBe ended
    }

    @Test
    fun `a drop that waits for an input keeps no deadline`() {
        DropRestore.restore(state(DropPhase.REVEALING).copy(deadline = null), savedAt, now, rules).deadline shouldBe
            null
    }
}

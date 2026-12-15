// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.placeholder

import dev.roxandi.manna.core.runtime.ActiveDrop
import dev.roxandi.manna.core.runtime.MannaCore
import dev.roxandi.manna.core.storage.DropPoint
import dev.roxandi.manna.engine.schedule.ScheduleState
import dev.roxandi.quill.testkit.VirtualClock
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.bukkit.Location
import org.bukkit.entity.Player
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.nio.file.Path
import kotlin.io.path.readText
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

@Tag("R-BRG-03")
class MannaPlaceholdersTest {
    private val clock = VirtualClock()
    private var states = emptyMap<String, ScheduleState>()
    private val core =
        mockk<MannaCore>(relaxed = true) {
            every { this@mockk.clock } returns this@MannaPlaceholdersTest.clock
            every { schedules.states } answers { states }
        }
    private val values = MannaPlaceholders { core }

    @Test
    fun `without a core nothing is answered`() {
        MannaPlaceholders { null }.resolve("active_count", null) shouldBe null
    }

    @Test
    fun `the next firing is the soonest of the schedules that are not paused`() {
        values.resolve("next_in", null) shouldBe ""
        val now = clock.nowMillis
        states =
            mapOf(
                "soon" to ScheduleState(nextAt = now + 90.minutes.inWholeMilliseconds + 5_000, lastPicked = "rare"),
                "paused" to ScheduleState(nextAt = now + 1_000, paused = true, lastPicked = "never"),
                "none" to ScheduleState(),
                "late" to ScheduleState(nextAt = now + 5.hours.inWholeMilliseconds, lastPicked = "common"),
            )

        values.resolve("next_in", null) shouldBe "1:30:05"
        values.resolve("next_type", null) shouldBe "rare"
        states = mapOf("near" to ScheduleState(nextAt = now + 65_000))
        values.resolve("next_in", null) shouldBe "01:05"
        values.resolve("next_type", null) shouldBe ""
        states = mapOf("past" to ScheduleState(nextAt = now - 5_000))
        values.resolve("next_in", null) shouldBe "00:00"
    }

    @Test
    fun `a player counter starts again on the next day and the player keys need a player`() {
        val alex = mockk<Player> { every { name } returns "Alex" }
        values.taken("Alex", 2)
        values.taken("Alex", 3)
        values.resolve("player_looted_today", alex) shouldBe "5"
        values.resolve("player_looted_today", null) shouldBe null
        values.resolve("unknown_key", alex) shouldBe null

        clock.advance(1.days)
        values.resolve("player_looted_today", alex) shouldBe "0"
        values.taken("Alex", 1)
        values.resolve("player_looted_today", alex) shouldBe "1"
    }

    @Test
    fun `every placeholder of the public guide is answered`() {
        val drop = mockk<ActiveDrop>(relaxed = true)
        every { drop.point } returns DropPoint("world", 0.0, 64.0, 0.0)
        every { core.manager.drops } returns listOf(drop)
        every { core.actions.substitutions(drop) } returns mapOf("drop.name" to "Cargo")
        val player =
            mockk<Player>(relaxed = true) {
                every { name } returns "Alex"
                every { world.name } returns "world"
                every { location } returns Location(null, 10.0, 64.0, 10.0)
            }
        val documented =
            Regex("%manna_([a-z0-9_]+)%")
                .findAll(Path.of("../guide/placeholders.md").readText())
                .map { it.groupValues[1] }
                .toList()

        documented.size shouldBe 7
        documented.forEach { values.resolve(it, player).shouldNotBeNull() }
    }
}

// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.bettermodel

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.bukkit.Location
import org.bukkit.World
import org.bukkit.entity.ItemDisplay
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.util.function.Consumer

@Tag("R-CAR-04")
class BetterModelCallsTest {
    private val anchor = mockk<ItemDisplay>(relaxed = true)
    private val world = mockk<World>()
    private val at = mockk<Location> { every { this@mockk.world } returns this@BetterModelCallsTest.world }
    private val done = mutableListOf<String>()

    @BeforeEach
    fun setUp() {
        every { world.spawn(at, ItemDisplay::class.java, any<Consumer<ItemDisplay>>()) } answers {
            thirdArg<Consumer<ItemDisplay>>().accept(anchor)
            anchor
        }
    }

    private val calls =
        BetterModelCalls { name, _ ->
            if (name != "crate") return@BetterModelCalls null
            Rig(
                once = { animation, then ->
                    done += animation
                    then.run()
                    true
                },
                loop = { animation -> done.add(animation) },
                close = { done += "close" },
            )
        }

    @Test
    fun `a model rides a display that is not saved and goes away with it`() {
        calls.create(at, "nothing").shouldBeNull()
        val handle = calls.create(at, "crate").shouldNotBeNull()

        handle.name shouldBe "crate"
        var finished = false
        handle.play("land") { finished = true } shouldBe true
        finished shouldBe true
        handle.loop("idle") shouldBe true
        handle.move(at)
        handle.close()

        done shouldBe listOf("land", "idle", "close")
        verify { anchor.isPersistent = false }
        verify { anchor.teleport(at) }
        verify(exactly = 2) { anchor.remove() }
    }
}

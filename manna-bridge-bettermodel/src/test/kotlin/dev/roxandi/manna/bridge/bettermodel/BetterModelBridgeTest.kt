// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.bettermodel

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.MannaService
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import io.mockk.verify
import org.bukkit.Location
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.util.logging.Logger

@Tag("R-CAR-04")
class BetterModelBridgeTest {
    private val calls = mutableListOf<String>()
    private val warnings = mutableListOf<String>()
    private var known = setOf("fall", "land", "idle", "open", "empty")

    private val api =
        ModelApi { _, name ->
            if (name != "crate") return@ModelApi null
            object : ModelHandle {
                override val name = name

                override fun play(
                    animation: String,
                    then: (() -> Unit)?,
                ): Boolean {
                    calls += "play $animation"
                    then?.invoke()
                    return animation in known
                }

                override fun loop(animation: String): Boolean {
                    calls += "loop $animation"
                    return animation in known
                }

                override fun move(location: Location) {
                    calls += "move"
                }

                override fun close() {
                    calls += "close"
                }
            }
        }
    private val visuals = BetterModelVisuals(api, warnings::add)
    private val id = DropId("d")
    private val at = mockk<Location>()

    @Test
    fun `a model falls, lands into idle, opens, empties and goes away`() {
        visuals.spawn(id, at, "crate") shouldBe true
        visuals.animate(id, "fall") shouldBe true
        visuals.move(id, at)
        visuals.animate(id, "land") shouldBe true
        visuals.animate(id, "open") shouldBe true
        visuals.animate(id, "empty") shouldBe true
        visuals.remove(id)
        visuals.remove(id)

        calls shouldBe
            listOf("loop fall", "move", "play land", "loop idle", "play open", "play empty", "close")
        visuals.animate(id, "idle") shouldBe false
    }

    @Test
    fun `an unknown model falls back and a missing animation warns once`() {
        visuals.spawn(id, at, "nothing") shouldBe false
        visuals.spawn(id, at, "nothing") shouldBe false
        known = setOf("idle")
        visuals.spawn(id, at, "crate")
        calls.clear()

        visuals.animate(id, "land") shouldBe false
        visuals.animate(id, "land") shouldBe false

        calls.count { it == "loop idle" } shouldBe 4
        warnings shouldHaveSize 2
    }

    @Test
    fun `a second spawn of a drop closes the model before it`() {
        visuals.spawn(id, at, "crate")
        visuals.spawn(id, at, "crate")

        calls shouldBe listOf("close")
    }

    @Test
    @Tag("R-BRG-01")
    fun `enable registers the visual provider`() {
        val service = mockk<MannaService>(relaxed = true)

        BetterModelBridge(service, Logger.getAnonymousLogger()).enable()

        verify { service.registerVisualProvider(any<BetterModelVisuals>()) }
    }
}

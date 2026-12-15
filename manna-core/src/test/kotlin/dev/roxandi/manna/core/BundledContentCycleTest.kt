// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core

import dev.roxandi.manna.core.runtime.LoadMeter
import dev.roxandi.manna.core.runtime.MannaCore
import dev.roxandi.manna.core.runtime.PointSource
import dev.roxandi.manna.core.storage.DropPoint
import dev.roxandi.manna.engine.content.MannaContentCompiler
import dev.roxandi.manna.engine.content.MannaEnvironment
import dev.roxandi.manna.engine.machine.DropInput
import dev.roxandi.manna.engine.machine.DropPhase
import dev.roxandi.manna.engine.schedule.SpawnRequest
import dev.roxandi.quill.testkit.VirtualClock
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import kotlin.io.path.Path
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

/** The content bundled in the plugin: it compiles clean and its types go through the whole cycle (P1-11). */
class BundledContentCycleTest {
    @TempDir
    lateinit var dir: Path

    private lateinit var server: ServerMock
    private val clock = VirtualClock()
    private var core: MannaCore? = null

    private val compiled by lazy {
        MannaContentCompiler(MannaEnvironment(knownWorlds = setOf("world"), worldMaxHeight = 320))
            .compile(Path("../manna-plugin/src/main/resources/content"))
    }

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
    }

    @AfterEach
    fun tearDown() {
        core?.stop()
        MockBukkit.unmock()
    }

    @Test
    fun `the bundled content compiles without a diagnostic, its schedule off`() {
        compiled.diagnostics.shouldBeEmpty()
        val snapshot = compiled.snapshot.shouldNotBeNull()
        snapshot.drops.keys shouldBe setOf("common", "rare", "legendary", "storm")
        snapshot.schedules.values
            .single()
            .enabled shouldBe false
    }

    @ParameterizedTest
    @ValueSource(strings = ["common", "rare", "legendary", "storm"])
    fun `a bundled type goes from its start to its end`(type: String) {
        val snapshot =
            compiled.snapshot!!.let { base ->
                base.copy(drops = base.drops.mapValues { (_, it) -> it.copy(conditions = emptyList()) })
            }
        val core =
            MannaCore(
                plugin = MockBukkit.createMockPlugin("Manna"),
                snapshot = snapshot,
                handlers = compiled.handlers,
                database = sqlite(dir),
                clock = clock,
                restartAt = { null },
                points =
                    PointSource {
                        _,
                        _,
                        ->
                        CompletableFuture.completedFuture(DropPoint("elsewhere", 0.0, 64.0, 0.0))
                    },
                load = LoadMeter({ 20.0 }, { 5.0 }),
            ).also { this.core = it }
        core.start(emptyList(), emptyMap())
        // Two players keep `online < 2` from ending the drop; the point lies in no loaded world, so nothing is placed.
        server.addPlayer("Steve")
        server.addPlayer("Alex")
        core.spawn(SpawnRequest(type, "test", clock.nowMillis))
        val drop = core.manager.drops.single()

        repeat(STEPS) {
            if (drop.state.isEnded) return@repeat
            clock.advance(10.seconds)
            core.manager.input(drop.id, DropInput.ContainerOpened("Steve", clock.nowMillis))
            core.manager.input(drop.id, DropInput.HoldProgress("Steve", HOLD_TICKS, clock.nowMillis))
            core.manager.wake(drop.id)
        }
        (drop.state.phase >= DropPhase.OPEN) shouldBe true

        clock.advance(2.hours)
        repeat(CHECK_TICKS) { core.runtime.tick() }
        core.manager.find(drop.id) shouldBe null
    }

    private companion object {
        const val STEPS = 200
        const val HOLD_TICKS = 200L
        const val CHECK_TICKS = 40
    }
}

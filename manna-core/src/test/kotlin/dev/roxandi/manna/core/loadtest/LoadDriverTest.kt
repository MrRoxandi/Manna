// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.loadtest

import dev.roxandi.manna.core.EXAMPLES_COMPILED
import dev.roxandi.manna.core.runtime.LoadMeter
import dev.roxandi.manna.core.runtime.MannaCore
import dev.roxandi.manna.core.sqlite
import dev.roxandi.manna.engine.domain.RevealMode
import dev.roxandi.quill.testkit.VirtualClock
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import java.nio.file.Path
import kotlin.io.path.readText
import kotlin.time.Duration.Companion.seconds

@Tag("R-PERF-01")
class LoadDriverTest {
    @TempDir
    lateinit var dir: Path

    private lateinit var server: ServerMock
    private var core: MannaCore? = null

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
    }

    @AfterEach
    fun tearDown() {
        core?.stop()
        MockBukkit.unmock()
    }

    @ParameterizedTest
    @EnumSource(value = RevealMode::class, names = ["STEPWISE", "PERSONAL"])
    fun `the driver exercises the selected reveal mode and reports personal activity`(mode: RevealMode) {
        val clock = VirtualClock()
        val snapshot =
            EXAMPLES_COMPILED.snapshot!!.let { base ->
                base.copy(
                    drops =
                        base.drops.mapValues { (_, type) ->
                            type.copy(
                                conditions = emptyList(),
                                despawn = emptyList(),
                                reveal = type.reveal.copy(mode = mode),
                            )
                        },
                )
            }
        val core =
            MannaCore(
                plugin = MockBukkit.createMockPlugin("Manna"),
                snapshot = snapshot,
                handlers = EXAMPLES_COMPILED.handlers,
                database = sqlite(dir),
                clock = clock,
                restartAt = { null },
                load = LoadMeter({ 20.0 }, { 5.0 }),
            ).also { this.core = it }
        core.start(emptyList(), emptyMap())
        val report = dir.resolve("report/report.md")
        var stopped = false
        val lines = mutableListOf<String>()
        LoadDriver(
            core,
            report,
            { stopped = true },
            { lines += it },
            listOf("common"),
            target = 5,
            minuteTicks = 30,
        ).start()

        repeat(30 * (LoadDriver.MINUTES + 1) + 1) {
            if (stopped) return@repeat
            clock.advance(5.seconds)
            server.scheduler.performOneTick()
        }

        stopped shouldBe true
        core.manager.size shouldBe 5
        report.readText() shouldContain "max_ms="
        report.readText() shouldContain "3 simulated players per personal drop"
        if (mode == RevealMode.PERSONAL) {
            report.readText() shouldContain Regex("personal_opens=[1-9][0-9]* personal_takes=[1-9][0-9]*")
        } else {
            report.readText() shouldContain "personal_opens=0 personal_takes=0"
        }
        lines.last() shouldContain "load test: max"
    }
}

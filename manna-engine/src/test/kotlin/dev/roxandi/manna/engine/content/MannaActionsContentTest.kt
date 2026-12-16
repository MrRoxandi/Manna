// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.engine.content

import dev.roxandi.manna.engine.actions.MannaActions
import dev.roxandi.manna.engine.domain.CarrierKind
import dev.roxandi.manna.engine.domain.OpeningMode
import dev.roxandi.manna.engine.machine.MachineRules
import dev.roxandi.quill.core.DiagnosticCode
import dev.roxandi.quill.core.DiagnosticSink
import dev.roxandi.quill.core.SystemClock
import dev.roxandi.quill.core.value.QDuration
import dev.roxandi.quill.core.value.Rate
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

class MannaActionsContentTest {
    @Test
    @Tag("R-ACT-05")
    @Tag("R-DROP-02")
    fun `the examples compile their on blocks with countdown marks`() {
        val result = compileExamples()
        result.diagnostics.shouldBeEmpty()

        val handlers = result.handlers.getValue("legendary")

        MannaActions.countdowns(handlers) shouldBe listOf(30_000L)
        MannaActions.handlersFor(handlers, "countdown", mapOf("at" to QDuration.ofMillis(30_000))).size shouldBe 1
        MannaActions.handlersFor(handlers, "countdown", mapOf("at" to QDuration.ofMillis(60_000))).size shouldBe 0
        val land = MannaActions.handlersFor(handlers, "land", emptyMap()).single()
        land.actions.size shouldBe 5
    }

    @Test
    @Tag("R-ACT-05")
    @Tag("R-DESP-01")
    fun `storm skips the duplicate countdown and keeps localized finish hooks`() {
        val result = compileExamples()
        result.diagnostics.shouldBeEmpty()
        val handlers = result.handlers.getValue("storm")

        MannaActions.countdowns(handlers).shouldBeEmpty()
        MannaActions
            .handlersFor(handlers, "land", emptyMap())
            .single()
            .actions.size shouldBe 5
        MannaActions
            .handlersFor(handlers, "looted", emptyMap())
            .single()
            .actions.size shouldBe 1
        MannaActions
            .handlersFor(handlers, "despawn", emptyMap())
            .single()
            .actions.size shouldBe 1
        MannaActions
            .handlersFor(handlers, "end", emptyMap())
            .single()
            .actions.size shouldBe 3
    }

    @Test
    @Tag("R-DROP-04")
    @Tag("R-TIME-01")
    @Tag("R-CAR-02")
    fun `compiled rules follow the falling time and the opening mode`() {
        val type = checkNotNull(compileExamples().snapshot).drops.getValue("legendary")
        val rules = MachineRules.of(type)

        // 114 blocks at 6/s, then the brake: 6 blocks at 6/s x 0.3 (R-CAR-02).
        rules.fall shouldBe 22_333
        rules.lock shouldBe 90_000
        rules.opening.mode shouldBe OpeningMode.HOLD
        rules.chunkUnloadDespawns shouldBe false

        val noHeight = type.copy(carrier = type.carrier.copy(fromHeight = 0))
        MachineRules.of(noHeight).fall shouldBe 0
        val noSpeed = type.copy(carrier = type.carrier.copy(speed = Rate(0.0, QDuration.ofMillis(1_000))))
        MachineRules.of(noSpeed).fall shouldBe 0
    }

    @Test
    @Tag("R-ACT-05")
    fun `countdown marks and player radii come from the compiled handlers`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", TEST_CONFIG)
        writeDrop(
            root,
            DEFAULT_DROP +
                "\n" +
                """
                on:
                  countdown{at=30s}:
                    - message{msg=hi}
                  countdown:
                    - message{msg=hi}
                  player_enter{r=16}:
                    - message{msg=hi}
                  player_enter:
                    - message{msg=hi}
                """.trimIndent(),
        )

        val result = compileRoot(root)

        result.snapshot shouldNotBe null
        val handlers = result.handlers.getValue("test")
        MannaActions.countdowns(handlers) shouldBe listOf(30_000L)
        MannaActions.playerRadii(handlers) shouldBe setOf(16)
    }

    @Test
    @Tag("R-ACT-05")
    fun `a drop without an on block has an empty handler set`() {
        val handlers = MannaActions.compile(null, SystemClock(), MannaSchemas.values(), DiagnosticSink())

        handlers.handlers.shouldBeEmpty()
    }

    @Test
    @Tag("R-ACT-05")
    fun `an unknown event is a compilation error with its position`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", TEST_CONFIG)
        writeDrop(
            root,
            DEFAULT_DROP +
                "\n" +
                """
                on:
                  nope:
                    - message{msg=hi}
                """.trimIndent(),
        )

        val result = compileRoot(root)

        result.snapshot shouldBe null
        result.diagnostics.any { it.code == DiagnosticCode.ACTION_UNKNOWN_WORD } shouldBe true
    }

    @Test
    @Tag("R-CAR-02")
    fun `carrier type may name an addon carrier and nothing else unknown`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", TEST_CONFIG)
        writeDrop(root, DEFAULT_DROP + "\ncarrier:\n  type: balloon")

        compileRoot(root).snapshot shouldBe null

        val carriers = MannaContentCompiler(TEST_ENVIRONMENT, carriers = setOf("balloon"))
        val carrier = snapshotOf(carriers.compile(root)).drops.getValue("test").carrier
        carrier.type shouldBe CarrierKind.SKY_FALL
        carrier.motion shouldBe "balloon"
    }

    @Test
    @Tag("R-COND-02")
    fun `a condition may call a function of an addon`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", TEST_CONFIG)
        writeDrop(root, DEFAULT_DROP + "\nconditions: [moon_is_blue()]")

        compileRoot(root).snapshot shouldBe null

        val compiler =
            MannaContentCompiler(TEST_ENVIRONMENT, vocabulary = { _, scope ->
                scope.function("moon_is_blue", emptyList(), Boolean::class)
            })
        compiler.compile(root).diagnostics.shouldBeEmpty()
    }

    @Test
    @Tag("R-COND-02")
    fun `a condition of an action line reads the whole drop context`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", TEST_CONFIG)
        writeDrop(root, DEFAULT_DROP + "\n" + """on: { land: ["message{msg=hi} @all ?online > 5"] }""")

        compileRoot(root).diagnostics.shouldBeEmpty()
    }
}

// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.runtime

import dev.roxandi.manna.api.addon.MannaExtension
import dev.roxandi.manna.engine.actions.MannaActions
import dev.roxandi.manna.engine.schedule.WorldFacts
import dev.roxandi.quill.actions.ActionRegistry
import dev.roxandi.quill.actions.MechanicDef
import dev.roxandi.quill.core.DiagnosticSink
import dev.roxandi.quill.core.ListNode
import dev.roxandi.quill.core.MapEntry
import dev.roxandi.quill.core.MapNode
import dev.roxandi.quill.core.ScalarNode
import dev.roxandi.quill.core.ScalarType
import dev.roxandi.quill.core.SourcePos
import dev.roxandi.quill.core.SystemClock
import dev.roxandi.quill.core.value.ValueRegistry
import dev.roxandi.quill.expr.DurationUnit
import dev.roxandi.quill.expr.ExprScope
import dev.roxandi.quill.testkit.VirtualClock
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Tag("R-EXP-02")
class MannaExtensionTest {
    private val extension =
        object : MannaExtension {
            override fun actions(registry: ActionRegistry) {
                registry.mechanic(MechanicDef("confetti"))
            }

            override fun expressions(scope: ExprScope) {
                scope.function("moon_is_blue", emptyList(), Boolean::class)
            }

            override fun value(
                name: String,
                args: List<Any>,
            ): Any? = if (name == "moon_is_blue") true else null
        }

    private val clock = VirtualClock()
    private val conditions =
        Conditions(
            clock,
            warn = {},
            vocabulary = { scope -> extension.expressions(scope) },
            extensions = { listOf(extension) },
        )

    private fun context(): ConditionContext {
        val drop = mockk<ActiveDrop>(relaxed = true)
        return ConditionContext(mockk<WorldFacts>(relaxed = true), drop = drop)
    }

    @Test
    fun `a condition function of an extension compiles and evaluates`() {
        conditions.test(ConditionKind.SCHEDULE, "moon_is_blue()", context()) shouldBe true
    }

    @Test
    fun `an action line reads a function of an extension`() {
        val values = conditions.bridged(context())

        values.value("moon_is_blue", emptyList()) shouldBe true
    }

    @Test
    fun `a condition without the extension is unknown`() {
        val plain = Conditions(clock) {}
        plain.test(ConditionKind.SCHEDULE, "moon_is_blue()", context()) shouldBe false
    }

    @Test
    fun `an action mechanic of an extension compiles`() {
        val pos = SourcePos("test", 1, 1)
        val line = ListNode(listOf(ScalarNode("confetti", ScalarType.STRING, pos)), pos)
        val on = MapNode(mapOf("take" to MapEntry(ScalarNode("take", ScalarType.STRING, pos), line)), pos)
        val sink = DiagnosticSink()
        val handlers =
            MannaActions.compile(on, SystemClock(), ValueRegistry(), sink, DurationUnit.MILLIS) { registry, scope ->
                extension.actions(registry)
                extension.expressions(scope)
            }
        sink.diagnostics shouldBe emptyList()
        handlers.of("take").size shouldBe 1
    }
}

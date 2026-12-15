// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.reveal

import dev.roxandi.quill.core.Clock
import dev.roxandi.quill.core.Diagnostic
import dev.roxandi.quill.core.DiagnosticSink
import dev.roxandi.quill.core.RandomSource
import dev.roxandi.quill.core.SourcePos
import dev.roxandi.quill.expr.CompiledExpr
import dev.roxandi.quill.expr.DurationUnit
import dev.roxandi.quill.expr.ExprContext
import dev.roxandi.quill.expr.ExprScope
import dev.roxandi.quill.expr.ExpressionCompiler

/** The lowest and the highest speed of revealing (R-REV-07). */
public const val MIN_SCALE: Double = 0.25
public const val MAX_SCALE: Double = 4.0

/** The position of a formula that a test builds instead of reading from a file. */
public val REVEAL_POSITION: SourcePos = SourcePos("<reveal>", 1, 1)

/** The values of the reveal context (DSL section 10) that `scale` may read. */
public sealed interface RevealFacts {
    /** Players looking at the container. */
    public val viewers: Int

    /** Players within `near_radius` of the drop. */
    public val nearby: Int
}

/** The snapshot the runner takes before each delay (R-REV-07); [random] serves `random()` inside a formula. */
public data class RevealSnapshot(
    override val viewers: Int,
    override val nearby: Int,
    public val random: RandomSource,
) : RevealFacts

/**
 * The vocabulary of `scale` (DSL section 10, context "drop"): `viewers` and `nearby` as numbers, plus the number
 * functions of the library such as `clamp`. A name from another context, such as `players_near`, is `QL-EXP-001` when
 * the formula compiles.
 */
public object RevealScope {
    private val bodies: Map<String, (List<Any>) -> Any> =
        linkedMapOf<String, (List<Any>) -> Any>(
            "min" to { args -> minOf(args[0] as Double, args[1] as Double) },
            "max" to { args -> maxOf(args[0] as Double, args[1] as Double) },
            "clamp" to { args -> clamp(args[0] as Double, args[1] as Double, args[2] as Double) },
            "abs" to { args -> Math.abs(args[0] as Double) },
            "floor" to { args -> StrictMath.floor(args[0] as Double) },
            "ceil" to { args -> StrictMath.ceil(args[0] as Double) },
            "round" to { args -> StrictMath.round(args[0] as Double).toDouble() },
        )

    /** The scope of a `scale` formula. */
    public fun scope(): ExprScope =
        ExprScope().apply {
            variable("viewers", Int::class)
            variable("nearby", Int::class)
            function("min", listOf(Double::class, Double::class), Double::class)
            function("max", listOf(Double::class, Double::class), Double::class)
            function("clamp", listOf(Double::class, Double::class, Double::class), Double::class)
            function("abs", listOf(Double::class), Double::class)
            function("floor", listOf(Double::class), Double::class)
            function("ceil", listOf(Double::class), Double::class)
            function("round", listOf(Double::class), Double::class)
        }

    internal fun body(name: String): ((List<Any>) -> Any)? = bodies[name]

    private fun clamp(
        value: Double,
        from: Double,
        to: Double,
    ): Double = value.coerceIn(minOf(from, to), maxOf(from, to))
}

/**
 * The speed of revealing at one moment (R-REV-07): the `scale` formula on a [RevealFacts] snapshot, limited to
 * `0.25…4`. A formula that fails at evaluation or a value that is not a number gives 1, so revealing is never stopped
 * by its own speed; the compile diagnostics say why a formula is refused.
 *
 * @param warn receives the failed evaluations, at most once a minute of [clock] for one formula (Quill R-EXP-06)
 */
public class RevealScale(
    private val formula: String,
    private val clock: Clock,
    private val warn: (Diagnostic) -> Unit = {},
    diagnostics: DiagnosticSink? = null,
    position: SourcePos = REVEAL_POSITION,
) {
    private val scope: ExprScope = RevealScope.scope()

    // A formula that is a number reads nothing, so it never compiles.
    private val expression: CompiledExpr<Double>? =
        if (isNumber(formula)) {
            null
        } else {
            ExpressionCompiler(scope, clock, DurationUnit.MILLIS, warn)
                .formula(formula.trim(), position, diagnostics ?: DiagnosticSink())
        }

    /** The formula is a number, so no snapshot changes the speed. */
    public val isConstant: Boolean get() = expression == null

    /** The speed for [facts], between [MIN_SCALE] and [MAX_SCALE]. */
    public fun evaluate(facts: RevealFacts): Double = limit(evaluateRaw(facts))

    /** The speed for [facts] before the lower and the upper limit. */
    public fun evaluateRaw(facts: RevealFacts): Double =
        when {
            formula.isBlank() -> SCALE_FALLBACK

            isNumber(formula) -> formula.trim().toDouble()

            // A refused formula stays at 1 rather than stopping the reveal.
            else -> expression?.evaluate(RevealExpressionContext(facts), SCALE_FALLBACK) ?: SCALE_FALLBACK
        }

    /** The companion of `1`: a speed that no formula changes. */
    public companion object {
        public fun one(clock: Clock): RevealScale = RevealScale("1", clock)
    }

    private fun isNumber(text: String): Boolean = text.trim().toDoubleOrNull()?.isFinite() == true

    private inner class RevealExpressionContext(
        private val facts: RevealFacts,
    ) : ExprContext {
        override val random: RandomSource
            get() = (facts as? RevealSnapshot)?.random ?: error("random() needs a RevealSnapshot")

        override fun value(
            name: String,
            args: List<Any>,
        ): Any? =
            when (name) {
                "viewers" -> facts.viewers.toDouble()
                "nearby" -> facts.nearby.toDouble()
                else -> RevealScope.body(name)?.invoke(args)
            }
    }
}

private fun limit(value: Double): Double =
    when {
        !value.isFinite() -> SCALE_FALLBACK
        value <= MIN_SCALE -> MIN_SCALE
        value >= MAX_SCALE -> MAX_SCALE
        else -> value
    }

/** The speed of revealing from a snapshot: `nearby` players make it a little faster. Kept for tests and defaults. */
public object Scales {
    /** The `scale` of the legendary example, `1 + clamp(nearby - 1, 0, 6) * 0.1` (DSL section 5). */
    public const val BY_NEARBY: String = "1 + clamp(nearby - 1, 0, 6) * 0.1"

    /** A scale of a formula around a clock that never moves; a test passes its own clock for warnings. */
    public fun of(
        formula: String,
        clock: Clock,
    ): RevealScale = RevealScale(formula, clock)
}

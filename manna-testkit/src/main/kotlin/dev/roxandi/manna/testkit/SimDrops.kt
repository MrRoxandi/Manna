// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.testkit

import dev.roxandi.manna.engine.actions.MannaActions
import dev.roxandi.manna.engine.machine.DropInput
import dev.roxandi.manna.engine.machine.DropMachine
import dev.roxandi.manna.engine.machine.DropState
import dev.roxandi.manna.engine.machine.Intent
import dev.roxandi.manna.engine.machine.JournalEntry
import dev.roxandi.manna.engine.machine.MachineContext
import dev.roxandi.manna.engine.machine.StepResult
import dev.roxandi.quill.actions.ActionContext
import dev.roxandi.quill.actions.ActionRuntime
import dev.roxandi.quill.actions.HandlerSet
import dev.roxandi.quill.core.RandomSource
import dev.roxandi.quill.expr.ExprContext
import dev.roxandi.quill.testkit.Executed
import dev.roxandi.quill.testkit.FakeActionHost
import dev.roxandi.quill.testkit.SeededRandom
import dev.roxandi.quill.testkit.VirtualClock
import kotlin.time.Duration.Companion.milliseconds

/**
 * A drop machine on virtual time (TESTING section 6): steps are explicit, delayed actions run through [FakeActionHost]
 * and the whole journal of phases, events and intents is kept for assertions and artifacts.
 */
public class SimDrops(
    public val clock: VirtualClock,
    public val context: MachineContext,
    /** The compiled `on:` block of the simulated type; an empty set runs no actions. */
    public val handlers: HandlerSet = HandlerSet(emptyList()),
    seed: Long = 1,
) {
    private val host = FakeActionHost(clock)
    private val runtime = ActionRuntime {}
    private val random = SeededRandom(seed)
    private val variables = LinkedHashMap<String, Any>()

    /** The current state of the simulated drop. */
    public var state: DropState = DropMachine.initial("sim", clock.nowMillis)
        private set

    /** Every journal line of every step, in order. */
    public val journal: MutableList<JournalEntry> = ArrayList()

    /** Every event the machine fired. */
    public val fired: MutableList<Intent.FireEvent> = ArrayList()

    /** Every intent the machine returned. */
    public val intents: MutableList<Intent> = ArrayList()

    /** Every mechanic the action runtime executed, in order. */
    public val executed: List<Executed> get() = host.executed

    /** Starts the drop: the first wake enters `announced` or the phase after the skipped ones. */
    public fun start(): StepResult = step(DropInput.Wake(clock.nowMillis))

    /** Moves the clock to [at] and wakes the drop there. */
    public fun wakeAt(at: Long): StepResult {
        if (at > clock.nowMillis) advanceTo(at)
        return step(DropInput.Wake(clock.nowMillis))
    }

    /** Moves the clock by [millis] and runs the delayed actions that became due. */
    public fun advance(millis: Long) {
        clock.advance(millis.milliseconds)
        host.advance(millis.milliseconds)
    }

    /** Moves the clock to [at] and runs the delayed actions that became due. */
    public fun advanceTo(at: Long) {
        require(at >= clock.nowMillis) { "time cannot go back: $at < ${clock.nowMillis}" }
        val millis = at - clock.nowMillis
        if (millis > 0) advance(millis)
    }

    /** One step of the machine with its events routed to the `on:` handlers; the clock moves to [input.at]. */
    public fun step(input: DropInput): StepResult {
        if (input.at > clock.nowMillis) advance(input.at - clock.nowMillis)
        val result = DropMachine.step(state, input, context)
        state = result.state
        journal += result.journal
        intents += result.intents
        result.intents.forEach { intent ->
            if (intent is Intent.FireEvent) dispatch(intent)
        }
        return result
    }

    /** The journal as text, for a report or a golden file. */
    public fun journalText(): String = journal.joinToString(separator = "\n") { "${it.at}\t${it.kind}\t${it.detail}" }

    private fun dispatch(event: Intent.FireEvent) {
        fired += event
        variables.putAll(event.vars)
        val selected = MannaActions.handlersFor(handlers, event.event, event.args)
        val actionContext = ActionContext(event.event, MapExprContext(variables.toMap(), random))
        selected.forEach { runtime.run(it.actions, actionContext, host) }
    }

    private class MapExprContext(
        private val values: Map<String, Any>,
        override val random: RandomSource,
    ) : ExprContext {
        override fun value(
            name: String,
            args: List<Any>,
        ): Any? = values[name]
    }
}

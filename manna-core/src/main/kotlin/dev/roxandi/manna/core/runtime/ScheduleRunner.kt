// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.runtime

import dev.roxandi.manna.engine.schedule.FiringChecks
import dev.roxandi.manna.engine.schedule.ScheduleDef
import dev.roxandi.manna.engine.schedule.ScheduleEngine
import dev.roxandi.manna.engine.schedule.ScheduleState
import dev.roxandi.manna.engine.schedule.SpawnRequest
import dev.roxandi.manna.engine.schedule.WorldFacts
import dev.roxandi.manna.engine.schedule.dueOrder
import dev.roxandi.manna.engine.schedule.exceeded
import dev.roxandi.quill.core.Clock

/**
 * Runs the enabled schedules on the main thread: a due schedule fires on a fresh snapshot of the world, and a firing
 * that succeeds asks [spawn] for a drop. The states that changed go to [save] (R-SCH-08, R-SCH-09).
 */
internal class ScheduleRunner(
    private val engine: ScheduleEngine,
    private val defs: List<ScheduleDef>,
    private val clock: Clock,
    private val facts: () -> WorldFacts,
    private val spawn: (SpawnRequest) -> Unit,
    private val save: (Map<String, ScheduleState>) -> Unit,
) {
    var states: Map<String, ScheduleState> = emptyMap()
        private set

    /** Starts every schedule from its stored state; a moment missed while the server was off is caught up. */
    fun start(stored: Map<String, ScheduleState>) {
        val now = clock.nowMillis
        states = defs.associate { def -> def.id to engine.start(def, stored[def.id] ?: ScheduleState(), now) }
        save(states)
    }

    /** Changes the state of [id], such as a pause or a skip from a command, and writes it (R-SCH-08). */
    fun change(
        id: String,
        transform: (ScheduleState) -> ScheduleState,
    ): Boolean {
        val state = states[id] ?: return false
        val changed = transform(state)
        states = states + (id to changed)
        save(mapOf(id to changed))
        return true
    }

    fun tick() {
        val now = clock.nowMillis
        val due =
            defs
                .mapNotNull { def ->
                    states[def.id]?.let { def to it }
                }.filter { (def, state) -> engine.isDue(def, state, now) }
        if (due.isEmpty()) return
        val snapshot = facts()
        val changed = LinkedHashMap<String, ScheduleState>()
        engine.dueOrder(due).forEach { (def, state) ->
            val result = engine.tick(def, state, snapshot, now)
            changed[def.id] = result.state
            result.request?.let(spawn)
        }
        states = states + changed
        save(changed)
    }

    companion object {
        /** The checks of a firing (R-SCH-06): the limits, then the conditions of the schedule context (R-COND-02). */
        fun checks(conditions: Conditions): FiringChecks =
            FiringChecks { def, _, facts ->
                def.limits.exceeded(facts, null)
                    ?: "the conditions of ${def.id} do not hold".takeUnless {
                        conditions.all(ConditionKind.SCHEDULE, def.conditions, ConditionContext(facts))
                    }
            }
    }
}

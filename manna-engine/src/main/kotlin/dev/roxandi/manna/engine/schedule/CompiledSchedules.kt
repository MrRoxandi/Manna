// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.schedule

import dev.roxandi.manna.engine.domain.PickWeight as CompiledWeight
import dev.roxandi.manna.engine.domain.ScheduleDef as CompiledSchedule

/**
 * The schedule the engine runs for a compiled one (DSL section 6). A formula weight keeps its text; until the runtime
 * evaluates it, it weighs nothing, so a formula never picks a type by accident.
 *
 * @param poll `checks.schedule_poll` in milliseconds, the step of `wait_until_true`
 */
public fun CompiledSchedule.toEngine(poll: Long = ScheduleDef.DEFAULT_POLL): ScheduleDef =
    ScheduleDef(
        id = id,
        every = every,
        cron = cron,
        windows = windows,
        days = days.toSet(),
        pick =
            pick.mapValues { (_, weight) ->
                when (weight) {
                    is CompiledWeight.Fixed -> PickWeight.Fixed(weight.value)
                    is CompiledWeight.Formula -> PickWeight.Formula(weight.text)
                }
            },
        conditions = conditions,
        limits =
            ScheduleLimits(
                cooldownPerType = limits.cooldownPerType,
                activeTotal = limits.activeTotal,
                activePerWorld = limits.activePerWorld,
                activePerType = limits.activePerType,
            ),
        onFail = OnFail.parse(onFail, poll),
        catchUp = CatchUp.of(catchUp),
        priority = priority,
        poll = poll,
    )

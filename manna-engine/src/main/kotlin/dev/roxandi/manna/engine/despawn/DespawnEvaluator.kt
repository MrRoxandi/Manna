// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.despawn

import dev.roxandi.manna.engine.domain.DespawnRule
import dev.roxandi.manna.engine.machine.DropPhase

/** What one periodic check sees of a drop (R-DESP-01). Times are milliseconds of the clock. */
public data class DespawnCheck(
    public val now: Long,
    public val phase: DropPhase,
    /** When the drop was created; `max_age` counts from it by the wall clock (R-PERS-03). */
    public val createdAt: Long,
    /** The distance of the nearest player in the world of the drop, or null when there is none. */
    public val nearest: Double?,
    /** Every entry revealed and none left in a slot (R-DESP-02, `empty_for`). */
    public val empty: Boolean,
)

/** What the evaluator remembers between the checks of one drop. */
public data class DespawnWatch(
    /** The last check that saw a player within `idle_radius`, or the first check after the landing. */
    public val lastNearAt: Long,
    /** Since when the container has been empty, or null. */
    public val emptySince: Long? = null,
)

/** The rule that fired, as `despawn:<reason>`, and the watch for the next check. */
public data class DespawnResult(
    public val reason: String?,
    public val watch: DespawnWatch,
)

/**
 * The rules of `despawn` (R-DESP-01, R-DESP-02, R-DESP-04): checked in their order, the first that holds ends the drop.
 * Before the landing only `when` and `max_age` count. `on_chunk_unload` is not a check: the runtime feeds the unload to
 * the machine.
 */
public object DespawnEvaluator {
    public fun evaluate(
        rules: List<DespawnRule>,
        check: DespawnCheck,
        previous: DespawnWatch?,
        condition: (String) -> Boolean,
    ): DespawnResult {
        val landed = check.phase >= DropPhase.LANDED
        val watch = if (landed) watch(rules, check, previous) else previous
        val fired =
            rules.firstNotNullOfOrNull { rule ->
                val holds =
                    when {
                        rule.maxAge != null -> {
                            check.now - check.createdAt >= rule.maxAge.millis
                        }

                        rule.whenCondition != null -> {
                            condition(rule.whenCondition)
                        }

                        !landed || watch == null -> {
                            false
                        }

                        rule.idle != null -> {
                            check.now - watch.lastNearAt >= rule.idle.millis
                        }

                        rule.emptyFor != null -> {
                            watch.emptySince?.let { check.now - it >= rule.emptyFor.millis } ==
                                true
                        }

                        else -> {
                            false
                        }
                    }
                if (holds) "despawn:" + (rule.reason ?: name(rule)) else null
            }
        return DespawnResult(fired, watch ?: DespawnWatch(check.now))
    }

    private fun watch(
        rules: List<DespawnRule>,
        check: DespawnCheck,
        previous: DespawnWatch?,
    ): DespawnWatch {
        val radius = rules.filter { it.idle != null }.maxOfOrNull { it.idleRadius }
        val near = radius != null && check.nearest != null && check.nearest <= radius
        val lastNear = if (near || previous == null) check.now else previous.lastNearAt
        val emptySince = if (check.empty) previous?.emptySince ?: check.now else null
        return DespawnWatch(lastNear, emptySince)
    }

    private fun name(rule: DespawnRule): String =
        when {
            rule.idle != null -> "idle"
            rule.emptyFor != null -> "empty_for"
            rule.maxAge != null -> "max_age"
            rule.whenCondition != null -> "when"
            else -> "on_chunk_unload"
        }
}

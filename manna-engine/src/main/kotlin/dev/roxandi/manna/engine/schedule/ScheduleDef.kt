// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.schedule

import dev.roxandi.manna.engine.domain.Interval
import dev.roxandi.quill.core.DiagnosticSink
import dev.roxandi.quill.core.ScalarNode
import dev.roxandi.quill.core.ScalarType
import dev.roxandi.quill.core.SourcePos
import dev.roxandi.quill.core.value.CronExpr
import dev.roxandi.quill.core.value.QDuration
import dev.roxandi.quill.core.value.TimeWindow
import dev.roxandi.quill.core.value.ValueRegistry
import java.time.DayOfWeek
import java.time.LocalTime

/**
 * One schedule the engine runs (DSL section 6). Exactly one of [every] and [cron] is set (R-SCH-01); `every` is a
 * duration, a range of them or a distribution (R-SCH-02).
 *
 * The defaults are the ones of the DSL: no windows is the whole day, no days is every day, `retry(5m, 3)` for a
 * failure and `skip` for a moment that passed while the plugin was off.
 */
public data class ScheduleDef(
    public val id: String,
    public val every: Interval? = null,
    public val cron: CronExpr? = null,
    /** The moments when the schedule may fire; empty means the whole day (R-SCH-03). */
    public val windows: List<TimeWindow> = emptyList(),
    /** The days when the schedule may fire; empty means every day (R-SCH-04). */
    public val days: Set<DayOfWeek> = emptySet(),
    /** The types of `pick` and their weights (R-SCH-05). */
    public val pick: Map<String, PickWeight> = emptyMap(),
    /** The expressions of the schedule context (R-COND-01). */
    public val conditions: List<String> = emptyList(),
    public val limits: ScheduleLimits = ScheduleLimits(),
    public val onFail: OnFail = OnFail.Retry(DEFAULT_RETRY, DEFAULT_RETRIES),
    public val catchUp: CatchUp = CatchUp.SKIP,
    public val priority: Int = DEFAULT_PRIORITY,
    /** `checks.schedule_poll`, the step of `wait_until_true` (R-SCH-07). */
    public val poll: Long = DEFAULT_POLL,
) {
    /** Whether [day] and [time] are allowed by the days of R-SCH-04 and the windows of R-SCH-03. */
    public fun allows(
        day: DayOfWeek,
        time: LocalTime,
    ): Boolean = (days.isEmpty() || day in days) && (windows.isEmpty() || windows.any { it.contains(time) })

    public companion object {
        public const val DEFAULT_RETRY: Long = 5 * 60 * 1_000L
        public const val DEFAULT_RETRIES: Int = 3
        public const val DEFAULT_POLL: Long = 30 * 1_000L
        public const val DEFAULT_PRIORITY: Int = 0

        /** `pick` of a compiled tree: a number is a fixed weight, anything else a formula of the schedule context. */
        public fun pick(weights: Map<String, String>): Map<String, PickWeight> =
            weights.mapValues { (_, text) -> weight(text) }

        /** `limits` of a compiled tree; a missing or unreadable value is no limit. */
        public fun limits(
            activeTotal: String?,
            activePerWorld: String?,
            activePerType: String?,
            cooldownPerType: String?,
        ): ScheduleLimits =
            ScheduleLimits(
                cooldownPerType = cooldownPerType?.let(::duration),
                activeTotal = activeTotal?.toIntOrNull(),
                activePerWorld = activePerWorld?.toIntOrNull(),
                activePerType = activePerType?.toIntOrNull(),
            )

        /** A duration of the DSL, such as `20m` or `1h30m`; null when it is not one. */
        public fun duration(text: String): QDuration? =
            ValueRegistry().duration.parse(ScalarNode(text.trim(), ScalarType.STRING, POS), DiagnosticSink())

        // A formula is written with a leading '='; anything else is a number. The expression engine of the caller
        // evaluates a formula later, so a compiled formula has no evaluator of its own.
        private fun weight(text: String): PickWeight {
            val trimmed = text.trim()
            return if (trimmed.startsWith("=")) {
                PickWeight.Formula(trimmed)
            } else {
                PickWeight.Fixed(trimmed.toDoubleOrNull() ?: 0.0)
            }
        }

        /** A time window `HH:mm-HH:mm` as a Quill value; null when it is not one (R-SCH-03). */
        public fun window(text: String): TimeWindow? =
            runCatching {
                TimeWindow.parse(ScalarNode(text.trim(), ScalarType.STRING, POS), DiagnosticSink())
            }.getOrNull()

        private val POS = SourcePos("schedules", 1, 1)
    }
}

/** A weight of `pick` (R-SCH-05). */
public sealed interface PickWeight {
    public data class Fixed(
        public val value: Double,
    ) : PickWeight

    /**
     * A formula of the schedule context, such as `=online > 25 ? 10 : 0`, computed on a snapshot (R-SCH-05). The
     * expression engine of Quill runs the text; [evaluate] gives its value, and a value that is not a positive number
     * weighs nothing.
     */
    public data class Formula(
        public val text: String,
        /** The value of [text] on a snapshot, computed by the caller; zero until it is supplied. */
        public val evaluate: (WorldFacts) -> Double = { 0.0 },
    ) : PickWeight
}

/** `limits` on a [WorldFacts] snapshot (R-SCH-06); a limit that is reached fails the firing. */
public fun ScheduleLimits.exceeded(
    facts: WorldFacts,
    type: String?,
): String? =
    when {
        activeTotal != null && facts.activeTotal >= activeTotal -> {
            "active_total $activeTotal reached"
        }

        activePerWorld != null &&
            facts.worlds.isNotEmpty() &&
            facts.worlds.all { world -> facts.activeIn(world) >= activePerWorld } -> {
            "active_per_world $activePerWorld reached in ${facts.worlds}"
        }

        activePerType != null && type != null && facts.active(type) >= activePerType -> {
            "active_per_type $activePerType reached for $type"
        }

        cooldownPerType != null && type != null && facts.sinceLast(type) < cooldownPerType.millis -> {
            "cooldown_per_type of $type is not over"
        }

        else -> {
            null
        }
    }

/** `limits` of a schedule (DSL section 6, R-SCH-06); null means no limit. */
public data class ScheduleLimits(
    /** From the end of the previous drop of the same type. */
    public val cooldownPerType: QDuration? = null,
    public val activeTotal: Int? = null,
    public val activePerWorld: Int? = null,
    public val activePerType: Int? = null,
)

/**
 * `on_fail` of a schedule (DSL section 6, R-SCH-07). A failure is a limit that is reached, a false condition or no
 * type left to choose; the engine applies one of these instead of throwing.
 */
public sealed interface OnFail {
    /** Wait for the next moment. */
    public data object Skip : OnFail

    /** Up to [times] more attempts, [interval] apart from the failed moment. */
    public data class Retry(
        public val interval: Long,
        public val times: Int,
    ) : OnFail

    /** Check every [poll] for [duration] after the failed moment; a condition that becomes true creates the drop. */
    public data class WaitUntilTrue(
        public val duration: Long,
        public val poll: Long,
    ) : OnFail

    public companion object {
        public const val DEFAULT_RETRY: Long = ScheduleDef.DEFAULT_RETRY
        public const val DEFAULT_TIMES: Int = ScheduleDef.DEFAULT_RETRIES
        public const val DEFAULT_WAIT: Long = 30 * 60 * 1_000L

        /**
         * Reads `skip`, `retry(5m, 3)` or `wait_until_true(30m)`; a missing argument takes the default of the DSL and
         * an unknown text is [Retry] with the defaults, which is what the DSL says happens to an absent `on_fail`.
         *
         * @param poll `checks.schedule_poll`, the step of `wait_until_true`
         */
        public fun parse(
            text: String,
            poll: Long = ScheduleDef.DEFAULT_POLL,
        ): OnFail {
            val name =
                text
                    .trim()
                    .substringBefore('(')
                    .trim()
                    .lowercase()
            val inside = text.substringAfter('(', "").substringBeforeLast(')', "")
            val args = if (inside.isBlank()) emptyList() else inside.split(',').map { it.trim() }
            return when (name) {
                "skip" -> {
                    Skip
                }

                "wait_until_true" -> {
                    WaitUntilTrue(duration = millis(args.firstOrNull()) ?: DEFAULT_WAIT, poll = poll.coerceAtLeast(1))
                }

                else -> {
                    Retry(
                        interval = millis(args.firstOrNull()) ?: DEFAULT_RETRY,
                        times = args.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(0) ?: DEFAULT_TIMES,
                    )
                }
            }
        }

        private fun millis(text: String?): Long? = text?.takeIf { it.isNotEmpty() }?.let(ScheduleDef::duration)?.millis
    }
}

/** `catch_up` of a schedule (DSL section 6, R-SCH-09). */
public enum class CatchUp {
    /** Recalculate from the current moment. */
    SKIP,

    /** Fire once, if the conditions hold. */
    RUN_ONCE,
    ;

    public companion object {
        /** The key of the DSL; an unknown key is [SKIP], the safe default. */
        public fun of(key: String): CatchUp =
            entries.firstOrNull { it.name.equals(key.trim(), ignoreCase = true) } ?: SKIP
    }
}

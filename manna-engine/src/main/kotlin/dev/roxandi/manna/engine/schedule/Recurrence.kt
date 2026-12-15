// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.schedule

import dev.roxandi.manna.engine.domain.Interval
import dev.roxandi.quill.core.RandomSource
import dev.roxandi.quill.core.value.CronExpr
import dev.roxandi.quill.core.value.Distribution
import dev.roxandi.quill.core.value.TimeWindow
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.roundToLong

/**
 * The moments a schedule fires at (R-SCH-02…04, R-TIME-02). Times are milliseconds since the epoch; the local time,
 * the weekday and the daylight saving transitions come from [zone], the `timezone` of `config.yml`.
 */
public class Recurrence(
    private val def: ScheduleDef,
    private val zone: ZoneId,
) {
    /** Whether the schedule fires by `every` (a duration or a range) rather than by `cron` (R-SCH-01). */
    public val isEvery: Boolean get() = def.every != null

    /**
     * The first moment after [after] that the trigger, the windows and the days allow.
     *
     * `every` draws its delay from the range through [random] (R-SCH-02) and then moves to the start of the nearest
     * window (R-SCH-03); `cron` walks the local days, so a daylight saving change keeps the wall time (R-TIME-02).
     *
     * @throws IllegalArgumentException when the schedule has both or neither of `every` and `cron` (R-SCH-01)
     */
    public fun nextAfter(
        after: Long,
        random: RandomSource,
    ): Long {
        val every = def.every
        val cron = def.cron
        require((every == null) != (cron == null)) { "schedule '${def.id}' needs exactly one of every and cron" }
        return if (every != null) nextInterval(after, every, random) else nextCron(after, checkNotNull(cron))
    }

    /**
     * The moment of the [attempt]-th firing after [from] with every delay drawn again, which is how the retries of
     * R-SCH-07 and the catch-up of R-SCH-09 count when every draw comes from the same stream.
     */
    public fun nthAfter(
        from: Long,
        attempt: Int,
        random: RandomSource,
    ): Long {
        require(isEvery) { "the attempts of R-SCH-07 need a schedule with every" }
        require(attempt >= 0) { "attempt must not be negative: $attempt" }
        val every = checkNotNull(def.every)
        var moment = from
        repeat(attempt + 1) { moment = nextInterval(moment, every, random) }
        return moment
    }

    /** The delay of one firing, in milliseconds, drawn from [interval] (R-SCH-02). */
    public fun delay(
        interval: Interval,
        random: RandomSource,
    ): Long =
        when (interval) {
            is Interval.Fixed -> {
                interval.value.millis.coerceAtLeast(MIN_DELAY)
            }

            is Interval.Between -> {
                val from = interval.from.millis.coerceAtLeast(MIN_DELAY)
                val to = interval.to.millis.coerceAtLeast(from)
                between(from, to, random.nextDouble())
            }

            is Interval.Random -> {
                draw(interval.distribution, random).roundToLong().coerceAtLeast(MIN_DELAY)
            }
        }

    // A distribution gives one value: a normal is cut at the fourth deviation, so it never runs away; a weighted
    // choice reads its keys as numbers, because a weighted delay is written with one number per choice.
    private fun draw(
        distribution: Distribution,
        random: RandomSource,
    ): Double =
        when (distribution) {
            is Distribution.Uniform -> {
                distribution.from + random.nextDouble() * (distribution.to - distribution.from)
            }

            is Distribution.Normal -> {
                val mean = distribution.mean
                val reach = distribution.deviation * NORMAL_REACH
                (mean + (random.nextDouble() * 2.0 - 1.0) * reach).coerceIn(mean - reach, mean + reach)
            }

            is Distribution.Weighted -> {
                val choices = distribution.weights.entries.associate { (choice, weight) -> choice to weight }
                val picked = pick(choices, random.nextDouble())
                picked.toDoubleOrNull() ?: 0.0
            }
        }

    private fun nextInterval(
        after: Long,
        interval: Interval,
        random: RandomSource,
    ): Long {
        val from = momentAt(after).atZone(zone)
        // R-SCH-03: from outside a window the first moment is the start of the nearest one, not one delay later.
        if (!def.allows(from.dayOfWeek, from.toLocalTime())) return moveInto(from)
        return moveInto(from.plus(Duration.ofMillis(delay(interval, random))))
    }

    private fun nextCron(
        after: Long,
        cron: CronExpr,
    ): Long {
        var moment = after
        repeat(MAX_CRON_STEPS) {
            val candidate = cron.next(momentAt(moment).atZone(zone))
            if (isAllowed(candidate)) return candidate.toInstant().toEpochMilli()
            moment = candidate.toInstant().toEpochMilli()
        }
        throw IllegalStateException("schedule '${def.id}' has no allowed cron moment within $MAX_CRON_STEPS steps")
    }

    /** Whether the days of R-SCH-04 and the windows of R-SCH-03 allow the [candidate] moment. */
    private fun isAllowed(candidate: ZonedDateTime): Boolean = def.allows(candidate.dayOfWeek, candidate.toLocalTime())

    /** The first moment at or after [moment] that the windows and the days allow, in [zone]. */
    public fun moveInto(moment: ZonedDateTime): Long {
        val firstDay = moment.toLocalDate()
        var date = firstDay
        repeat(MAX_DAYS_AHEAD) {
            val start = startOn(date, moment.toLocalTime(), first = date == firstDay)
            if (start != null) {
                return date
                    .atTime(start)
                    .atZone(zone)
                    .toInstant()
                    .toEpochMilli()
            }
            date = date.plusDays(1)
        }
        throw IllegalStateException("schedule '${def.id}' allows no moment within $MAX_DAYS_AHEAD days of $moment")
    }

    // The start of the allowed part of [day]: the current time when a window still contains it, otherwise the next
    // window start; on a later day the first window starts at its own time.
    private fun startOn(
        day: LocalDate,
        time: LocalTime,
        first: Boolean,
    ): LocalTime? =
        when {
            def.days.isNotEmpty() && day.dayOfWeek !in def.days -> {
                null
            }

            def.windows.isEmpty() -> {
                if (first) time else LocalTime.MIDNIGHT
            }

            first && def.windows.any { it.contains(time) } -> {
                time
            }

            else -> {
                def.windows
                    .map { it.start }
                    .filter { !first || it > time }
                    .minOrNull()
            }
        }

    private fun momentAt(millis: Long): Instant =
        try {
            Instant.ofEpochMilli(millis)
        } catch (e: ArithmeticException) {
            throw IllegalArgumentException("$millis is not a moment", e)
        }

    public companion object {
        /** A weighted draw at `ticket` in `[0, 1)` over `name: weight`; empty when no weight is positive. */
        public fun pick(
            weights: Map<String, Double>,
            ticket: Double,
        ): String {
            val positive = weights.entries.filter { it.value > 0.0 }
            val total = positive.sumOf { it.value }
            var left = ticket.coerceIn(0.0, MAX_TICKET) * total
            val winner =
                if (total <= 0.0) {
                    null
                } else {
                    positive.firstOrNull { entry ->
                        left -= entry.value
                        left < 0.0
                    } ?: positive.last()
                }
            return winner?.key ?: ""
        }

        /** The weekdays of a text such as `FRI`, `MON-FRI` or `sat,sun` (R-SCH-04). */
        public fun daysOf(text: String): Set<DayOfWeek> = parseDays(text)

        internal fun between(
            from: Long,
            to: Long,
            unit: Double,
        ): Long = if (to <= from) from else from + (unit * (to - from).toDouble()).roundToLong()

        // The day names of R-SCH-04 in every case the document writes them: `MON` and `mon`, `monday` and `Monday`.
        private val DAYS: Map<String, DayOfWeek> =
            DayOfWeek.entries
                .flatMap { day ->
                    val name = day.name
                    listOf(name, name.take(SHORT_NAME), name.lowercase(), name.lowercase().take(SHORT_NAME))
                        .map { it to day }
                }.toMap()

        private const val MIN_DELAY = 1L
        private const val MAX_TICKET = 1.0 - 1e-9
        private const val NORMAL_REACH = 4.0
        private const val MAX_CRON_STEPS = 1_000
        private const val MAX_DAYS_AHEAD = 8
        private const val DAYS_PER_WEEK = 7
        private const val SHORT_NAME = 3

        internal const val SPECIFIC_DAYS = 2

        internal fun dayOf(text: String?): DayOfWeek? {
            val name = text?.trim().orEmpty()
            return DAYS[name] ?: DAYS[name.uppercase()]
        }
    }
}

internal fun parseDays(text: String): Set<DayOfWeek> {
    val days = sortedSetOf<DayOfWeek>()
    for (part in text.split(',', ' ')) {
        if (part.isBlank()) continue
        val bounds = part.trim().split('-')
        val from = Recurrence.dayOf(bounds.getOrNull(0))
        if (bounds.size == Recurrence.SPECIFIC_DAYS) {
            val to = Recurrence.dayOf(bounds.getOrNull(1))
            if (from != null && to != null) {
                for (day in from.value..to.value) days.add(DayOfWeek.of(day))
            }
        } else if (from != null) {
            days.add(from)
        }
    }
    return days
}

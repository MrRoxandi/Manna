// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.schedule

import dev.roxandi.manna.engine.domain.Interval
import dev.roxandi.quill.core.DiagnosticSink
import dev.roxandi.quill.core.RandomSource
import dev.roxandi.quill.core.ScalarNode
import dev.roxandi.quill.core.ScalarType
import dev.roxandi.quill.core.SourcePos
import dev.roxandi.quill.core.value.CronExpr
import dev.roxandi.quill.core.value.Distribution
import dev.roxandi.quill.core.value.QDuration
import dev.roxandi.quill.core.value.TimeWindow
import dev.roxandi.quill.core.value.ValueRegistry
import dev.roxandi.quill.testkit.VirtualClock
import io.kotest.assertions.withClue
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotStartWith
import io.kotest.property.Arb
import io.kotest.property.arbitrary.long
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

class RecurrenceTest {
    private val utc = ZoneOffset.UTC
    private val berlin = ZoneId.of("Europe/Berlin")

    @Test
    @Tag("R-SCH-01")
    fun `a schedule with both every and cron, or with neither, is refused`() {
        val both = ScheduleDef(id = "both", every = interval("10m"), cron = cron("* * * * *"))
        val neither = ScheduleDef(id = "neither")
        val random = FixedRandom(1.0)
        runCatching { Recurrence(both, utc).nextAfter(0, random) }.exceptionOrNull() shouldBe
            IllegalArgumentException("schedule 'both' needs exactly one of every and cron")
        runCatching { Recurrence(neither, utc).nextAfter(0, random) }.exceptionOrNull() shouldBe
            IllegalArgumentException("schedule 'neither' needs exactly one of every and cron")
    }

    @Test
    @Tag("R-SCH-02")
    fun `every 40m to 70m draws a new delay from the range after each firing`() {
        val def = ScheduleDef(id = "draw", every = interval("40m", "70m"), windows = listOf(window("18:00-23:30")))
        val recurrence = Recurrence(def, utc)
        val random = FixedRandom(0.5)
        val start = local("2025-06-06T00:00:00Z")
        val first = recurrence.nextAfter(start, random)
        val second = recurrence.nextAfter(first, random)
        val third = recurrence.nextAfter(second, random)
        // R-SCH-03: the day starts before the window, so the first moment is its start and the draw counts from there.
        first.local(utc) shouldBe ZonedDateTime.parse("2025-06-06T18:00:00Z")
        hoursBetween(first, second) shouldBe (55.0 plusOrMinus 0.01)
        // The third draw still lies inside the window; the next one that overshoots moves to the next start (R-SCH-03).
        third.local(utc) shouldBe ZonedDateTime.parse("2025-06-06T19:50:00Z")
    }

    @Test
    @Tag("R-SCH-02")
    fun `the delays of a range cover it and never leave it`() {
        val def = ScheduleDef(id = "range", every = interval("40m", "70m"))
        val recurrence = Recurrence(def, utc)
        runBlocking {
            checkAll(Arb.long(0L, 10_000L), Arb.long(0L, 1_000L)) { seed, key ->
                withClue("seed $seed, key $key") {
                    val random = seeded(seed).fork(key)
                    val delay = recurrence.delay(interval("40m", "70m"), random)
                    (delay in minutes(40) until minutes(70) + 1) shouldBe true
                }
            }
        }
    }

    @Test
    @Tag("R-SCH-02")
    @Tag("R-SCH-03")
    fun `S-01 every 40m to 70m inside 18 00 to 23 30 over a virtual day`() {
        val clock = VirtualClock(local("2025-06-06T00:00:00Z"), utc)
        val recurrence = Recurrence(eveningSchedule(), clock.zone)
        val random = seeded(42).fork(7)
        val moments = ArrayList<ZonedDateTime>()
        var moment = recurrence.nextAfter(clock.nowMillis, random)
        while (moment < local("2025-06-07T00:00:00Z")) {
            moments += moment.local(clock.zone)
            moment = recurrence.nextAfter(moment, random)
        }
        withClue("moments of the day: $moments") {
            (moments.size >= 4) shouldBe true
            moments.forEach { at ->
                (at.toLocalTime() >= LocalTime.of(18, 0)) shouldBe true
                (at.toLocalTime() < LocalTime.of(23, 30)) shouldBe true
            }
            moments.indices.drop(1).forEach { index ->
                val gap = hoursBetween(moments[index - 1].toInstant(), moments[index].toInstant())
                // Inside the window the gap is the drawn one; a run that would end after 23:30 waits for 18:00.
                withClue("gap $gap between ${moments[index - 1]} and ${moments[index]}") {
                    (gap in 40.0..70.0) shouldBe true
                }
            }
        }
    }

    @Test
    @Tag("R-SCH-02")
    @Tag("R-SCH-03")
    fun `S-01 every drawn moment lands inside the window for any seed`() {
        runBlocking {
            checkAll(Arb.long(0L, 10_000L)) { seed ->
                val recurrence = Recurrence(eveningSchedule(), utc)
                var moment = local("2025-06-06T00:00:00Z")
                repeat(6) { step ->
                    moment = recurrence.nextAfter(moment, seeded(seed).fork(step.toLong()))
                    val time = moment.local(utc).toLocalTime()
                    withClue("seed $seed, step $step, time $time") {
                        (time >= LocalTime.of(18, 0) && time < LocalTime.of(23, 30)) shouldBe true
                    }
                }
            }
        }
    }

    @Test
    @Tag("R-SCH-03")
    fun `a moment outside the window moves to the start of the next window`() {
        val def =
            ScheduleDef(
                id = "evening",
                every = interval("40m", "70m"),
                windows = listOf(window("18:00-23:30")),
                days = setOf(DayOfWeek.FRIDAY),
                pick =
                    mapOf("common" to PickWeight.Fixed(1.0)),
            )
        val recurrence = Recurrence(def, utc)
        recurrence.nextAfter(local("2025-06-06T10:00:00Z"), FixedRandom(0.0)).local(utc) shouldBe
            ZonedDateTime.parse("2025-06-06T18:00:00Z")
        // The window ends at 23:30 on Friday; the next one is the following Friday.
        recurrence.nextAfter(local("2025-06-06T23:20:00Z"), FixedRandom(0.0)).local(utc) shouldBe
            ZonedDateTime.parse("2025-06-13T18:00:00Z")
        // Inside the window the drawn delay applies.
        recurrence.nextAfter(local("2025-06-06T18:20:00Z"), FixedRandom(0.25)).local(utc) shouldBe
            ZonedDateTime.parse("2025-06-06T19:07:30Z")
    }

    @Test
    @Tag("R-SCH-03")
    fun `a window that wraps over midnight contains both of its sides`() {
        val def = ScheduleDef(id = "night", every = interval("1h"), windows = listOf(window("22:00-02:00")))
        Recurrence(def, utc).nextAfter(local("2025-06-06T21:00:00Z"), FixedRandom(0.0)).local(utc) shouldBe
            ZonedDateTime.parse("2025-06-06T22:00:00Z")
        def.allows(DayOfWeek.FRIDAY, LocalTime.of(23, 30)) shouldBe true
        def.allows(DayOfWeek.FRIDAY, LocalTime.of(1, 30)) shouldBe true
        def.allows(DayOfWeek.FRIDAY, LocalTime.of(2, 0)) shouldBe false
    }

    @Test
    @Tag("R-SCH-03")
    fun `several windows move to the earliest one that still lies ahead`() {
        val def =
            ScheduleDef(
                id = "two",
                every = interval("1h"),
                windows = listOf(window("06:00-08:00"), window("18:00-20:00")),
            )
        Recurrence(def, utc).nextAfter(local("2025-06-06T07:30:00Z"), FixedRandom(0.0)).local(utc) shouldBe
            ZonedDateTime.parse("2025-06-06T18:00:00Z")
        Recurrence(def, utc).nextAfter(local("2025-06-06T19:30:00Z"), FixedRandom(0.0)).local(utc) shouldBe
            ZonedDateTime.parse("2025-06-07T06:00:00Z")
    }

    @Test
    @Tag("R-SCH-04")
    fun `days allow only the listed weekdays, Monday to Friday and single days`() {
        Recurrence.daysOf("sat, SUN") shouldBe setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
        Recurrence.daysOf("MON-FRI") shouldBe
            setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
        Recurrence.daysOf("wed") shouldBe setOf(DayOfWeek.WEDNESDAY)
        Recurrence.daysOf("") shouldBe emptySet()
        Recurrence.daysOf("monday tuesday") shouldBe setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY)
        Recurrence.daysOf("Funday") shouldBe emptySet()

        val weekend = ScheduleDef(id = "weekend", every = interval("1h"), days = Recurrence.daysOf("SAT,SUN"))
        Recurrence(weekend, utc)
            .nextAfter(local("2025-06-02T12:00:00Z"), FixedRandom(0.5))
            .local(utc)
            .toLocalDate()
            .toString() shouldBe "2025-06-07"
    }

    @Test
    @Tag("R-SCH-01")
    @Tag("R-TIME-02")
    fun `S-02 cron 0 18 on Friday keeps 18 00 across the spring change of Europe`() {
        val recurrence = Recurrence(fridaySchedule(), berlin)
        var after = local("2025-03-20T00:00:00+01:00[Europe/Berlin]")
        listOf(
            "2025-03-21T18:00:00+01:00[Europe/Berlin]",
            "2025-03-28T18:00:00+01:00[Europe/Berlin]",
            "2025-04-04T18:00:00+02:00[Europe/Berlin]",
            "2025-04-11T18:00:00+02:00[Europe/Berlin]",
        ).forEach { expected ->
            after = recurrence.nextAfter(after, FixedRandom(0.0))
            withClue("after $after") { after.local(berlin) shouldBe ZonedDateTime.parse(expected) }
        }
    }

    @Test
    @Tag("R-SCH-01")
    @Tag("R-TIME-02")
    fun `S-02 cron 0 18 on Friday keeps 18 00 across the autumn change of Europe`() {
        val recurrence = Recurrence(fridaySchedule(), berlin)
        var after = local("2025-10-16T00:00:00+02:00[Europe/Berlin]")
        listOf(
            "2025-10-17T18:00:00+02:00[Europe/Berlin]",
            "2025-10-24T18:00:00+02:00[Europe/Berlin]",
            "2025-10-31T18:00:00+01:00[Europe/Berlin]",
            "2025-11-07T18:00:00+01:00[Europe/Berlin]",
        ).forEach { expected ->
            after = recurrence.nextAfter(after, FixedRandom(0.0))
            withClue("after $after") { after.local(berlin) shouldBe ZonedDateTime.parse(expected) }
        }
    }

    @Test
    @Tag("R-TIME-02")
    fun `cron in a zone without changes keeps the wall time too`() {
        Recurrence(fridaySchedule(), utc).nextAfter(local("2025-06-02T00:00:00Z"), FixedRandom(0.0)).local(utc) shouldBe
            ZonedDateTime.parse("2025-06-06T18:00:00Z")
    }

    @Test
    @Tag("R-TIME-02")
    fun `a cron at 02 30 of a spring Sunday, a time that never comes, still gives a moment`() {
        val clock = ZoneId.of("Europe/Berlin")
        val def = ScheduleDef(id = "gap", cron = cron("30 2 * * SUN"))
        val next = Recurrence(def, clock).nextAfter(local("2025-03-29T12:00:00+01:00[Europe/Berlin]"), FixedRandom(0.0))
        // 2025-03-30 has no 02:30 in Berlin: the moment is the first instant after the gap, 03:00.
        next.local(clock) shouldBe ZonedDateTime.parse("2025-03-30T03:00:00+02:00[Europe/Berlin]")
    }

    @Test
    @Tag("R-SCH-03")
    @Tag("R-SCH-04")
    fun `cron waits for the next Friday when its window and day are over`() {
        val def = fridaySchedule().copy(windows = listOf(window("18:00-19:00")), days = setOf(DayOfWeek.FRIDAY))
        Recurrence(
            def,
            berlin,
        ).nextAfter(local("2025-06-06T18:30:00+02:00[Europe/Berlin]"), FixedRandom(0.0)).local(berlin) shouldBe
            ZonedDateTime.parse("2025-06-13T18:00:00+02:00[Europe/Berlin]")
    }

    @Test
    @Tag("R-SCH-03")
    @Tag("R-TIME-02")
    fun `a cron whose window never meets its moment gives up instead of looping`() {
        val never = ScheduleDef(id = "never", cron = cron("0 18 * * FRI"), windows = listOf(window("08:00-17:00")))
        runCatching { Recurrence(never, utc).nextAfter(local("2025-06-02T00:00:00Z"), FixedRandom(0.0)) }
            .exceptionOrNull()
            ?.message shouldBe "schedule 'never' has no allowed cron moment within 1000 steps"
    }

    @Test
    @Tag("R-SCH-02")
    fun `a fixed every keeps the drawn delay exact and attempts count from the first`() {
        val def = ScheduleDef(id = "fixed", every = interval("40m"))
        val start = local("2025-06-06T12:00:00Z")
        Recurrence(def, utc).nextAfter(start, FixedRandom(0.99)) shouldBe start + minutes(40)
        Recurrence(def, utc).nthAfter(start, 0, FixedRandom(0.99)) shouldBe start + minutes(40)
        Recurrence(def, utc).nthAfter(start, 2, FixedRandom(0.99)) shouldBe start + 3 * minutes(40)
        Recurrence(def, utc).isEvery shouldBe true
        Recurrence(fridaySchedule(), utc).isEvery shouldBe false
    }

    @Test
    @Tag("R-SCH-01")
    fun `every refuses a cron schedule and a negative attempt, and impossible moments are refused`() {
        runCatching {
            Recurrence(
                fridaySchedule(),
                utc,
            ).nthAfter(0, 1, FixedRandom(0.0))
        }.exceptionOrNull()?.message shouldBe
            "the attempts of R-SCH-07 need a schedule with every"
        val evening = Recurrence(eveningSchedule(), utc)
        runCatching { evening.nthAfter(0, -1, FixedRandom(0.0)) }.exceptionOrNull()?.message shouldBe
            "attempt must not be negative: -1"
        val huge = Recurrence(ScheduleDef(id = "huge", every = interval("1h")), utc)
        runCatching { huge.nextAfter(Long.MAX_VALUE - 1, FixedRandom(0.0)) }.exceptionOrNull() shouldNotBe null
    }

    @Test
    @Tag("R-SCH-02")
    fun `a distribution of every gives a delay inside its own range`() {
        val recurrence = Recurrence(eveningSchedule(), utc)
        val normal =
            recurrence.delay(
                Interval.Random(Distribution.Normal(mean = minutes(50).toDouble(), deviation = 2.0)),
                FixedRandom(0.5),
            )
        // The half of the draw is the mean, rounded to milliseconds.
        normal shouldBe minutes(50)
        val weighted =
            recurrence.delay(
                Interval.Random(
                    Distribution.Weighted(
                        mapOf(minutes(40).toString() to 1.0, minutes(70).toString() to 1.0),
                    ),
                ),
                FixedRandom(0.5),
            )
        (weighted in minutes(40)..minutes(70)) shouldBe true
        val uniform =
            recurrence.delay(
                Interval.Random(Distribution.Uniform(from = minutes(30).toDouble(), to = minutes(40).toDouble())),
                FixedRandom(0.5),
            )
        uniform shouldBe minutes(35)
    }

    @Test
    @Tag("R-SCH-03")
    @Tag("R-SCH-04")
    fun `the facts of the always context read the clock and the day list of a schedule`() {
        val clock = VirtualClock(local("2025-06-06T19:30:00Z"), utc)
        val facts = FakeFacts(seeded(1)).also { it.clockZoned = java.time.ZonedDateTime.parse("2025-06-06T19:30:00Z") }
        facts.timeIn("18:00-23:30") shouldBe true
        facts.timeIn("08:00-17:00") shouldBe false
        facts.timeIn("not a window") shouldBe false
        facts.dayIn("MON-FRI") shouldBe true
        facts.dayIn("SAT,SUN") shouldBe false
        Recurrence.daysOf("MON-FRI").toString() shouldNotStartWith "[FRIDAY"
        Recurrence.daysOf("MON-FRI").size shouldBe 5
        clock.nowMillis shouldBe local("2025-06-06T19:30:00Z")
    }
}

// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.schedule

import dev.roxandi.quill.testkit.VirtualClock
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.ZoneOffset

class ScheduleEngineTest {
    private val utc = ZoneOffset.UTC
    private val start = local("2025-06-06T18:00:00Z")

    private fun engine(
        checks: FiringChecks = FiringChecks.NONE,
        now: Long = start,
    ): Pair<ScheduleEngine, FakeFacts> {
        val clock = VirtualClock(now, utc)
        val facts = FakeFacts(seeded(42)).also { it.now = now }
        return ScheduleEngine(clock, seeded(7), checks = checks) to facts
    }

    /** A schedule that fires at once: `every` is short and its next moment is drawn from the current one. */
    private fun nowSchedule(id: String = "evening"): ScheduleDef =
        eveningSchedule().copy(id = id, windows = emptyList())

    @Test
    @Tag("R-SCH-05")
    fun `S-03 a false condition retries three times and then skips`() {
        val (engine, facts) =
            engine(
                checks =
                    FiringChecks { _, _, snapshot ->
                        if (snapshot.online <
                            5
                        ) {
                            "online below 5"
                        } else {
                            null
                        }
                    },
            )
        val def = nowSchedule().copy(onFail = OnFail.Retry(interval = minutes(5), times = 3))
        var state = engine.start(def, ScheduleState(nextAt = start))
        facts.online = 3

        val fired = engine.tick(def, state, facts, start)
        fired.spawned shouldBe false
        state = fired.state
        repeat(3) { attempt ->
            val moment = start + (attempt + 1) * minutes(5)
            facts.now = moment
            val retried = engine.tick(def, state, facts, moment)
            withClue("retry ${attempt + 1}") {
                retried.spawned shouldBe false
                retried.state.retries shouldBe attempt + 1
            }
            state = retried.state
        }
        // The fourth failure gives up and waits for the next moment of the schedule.
        facts.now = start + 4 * minutes(5)
        val givenUp = engine.tick(def, state, facts, facts.now)
        givenUp.spawned shouldBe false
        givenUp.state.pending shouldBe null
        (checkNotNull(givenUp.state.nextAt) > facts.now) shouldBe true
    }

    @Test
    @Tag("R-SCH-05")
    @Tag("R-SCH-07")
    fun `S-03 a condition that holds on the second retry creates the drop`() {
        val (engine, facts) =
            engine(
                checks =
                    FiringChecks { _, _, snapshot ->
                        if (snapshot.online <
                            5
                        ) {
                            "online below 5"
                        } else {
                            null
                        }
                    },
            )
        val def = nowSchedule().copy(onFail = OnFail.Retry(interval = minutes(5), times = 3))
        var state = engine.start(def, ScheduleState(nextAt = start))
        facts.online = 3
        state = engine.tick(def, state, facts, start).state

        facts.online = 8
        val moment = start + minutes(5)
        facts.now = moment
        val retried = engine.tick(def, state, facts, moment)
        retried.request?.caller shouldBe "schedule:evening"
        withClue("request ${retried.request}") {
            (retried.request?.typeId in setOf("common", "rare")) shouldBe true
        }
        retried.state.retries shouldBe 0
    }

    @Test
    @Tag("R-SCH-07")
    fun `wait_until_true polls until its deadline and then gives up`() {
        var online = 3
        val (engine, facts) = engine(checks = FiringChecks { _, _, _ -> if (online < 5) "online below 5" else null })
        val def = nowSchedule().copy(onFail = OnFail.WaitUntilTrue(duration = minutes(30), poll = seconds(30)))
        var state = engine.start(def, ScheduleState(nextAt = start))

        val failed = engine.tick(def, state, facts, start)
        failed.spawned shouldBe false
        failed.state.pending?.deadline shouldBe start + seconds(30)
        state = failed.state
        // Not yet due: nothing happens.
        engine.isDue(def, state, start + seconds(10)) shouldBe false
        engine.isDue(def, state, start + seconds(31)) shouldBe true

        // Polls until the deadline, each one failing; the poll that reaches it expires the wait.
        var now = start
        var expired = engine.tick(def, state, facts, now)
        while (state.pending != null) {
            now = checkNotNull(state.pending).deadline
            facts.now = now
            expired = engine.tick(def, state, facts, now)
            state = expired.state
        }
        expired.spawned shouldBe false
        expired.state.pending shouldBe null
        withClue("note ${expired.note}") { (expired.note.orEmpty().contains("expired")) shouldBe true }

        // And a condition that becomes true during the wait fires.
        online = 3
        val (secondEngine, secondFacts) =
            engine(
                checks =
                    FiringChecks { _, _, _ ->
                        if (online <
                            5
                        ) {
                            "online below 5"
                        } else {
                            null
                        }
                    },
            )
        val failedAgain =
            secondEngine.tick(
                def,
                secondEngine.start(def, ScheduleState(nextAt = start)),
                secondFacts,
                start,
            )
        online = 9
        secondFacts.now = start + seconds(30)
        val fired = secondEngine.tick(def, failedAgain.state, secondFacts, start + seconds(30))
        fired.spawned shouldBe true
    }

    @Test
    @Tag("R-SCH-07")
    fun `on_fail skip waits for the next moment without a retry`() {
        val (engine, facts) = engine(checks = FiringChecks { _, _, _ -> "tps too low" })
        val def = nowSchedule().copy(onFail = OnFail.Skip)
        val failed = engine.tick(def, engine.start(def, ScheduleState(nextAt = start)), facts, start)

        failed.spawned shouldBe false
        failed.state.pending shouldBe null
        (checkNotNull(failed.state.nextAt) > start) shouldBe true
    }

    @Test
    @Tag("R-SCH-06")
    fun `a reached limit fails the firing`() {
        val def = nowSchedule().copy(limits = ScheduleLimits(activeTotal = 2))
        val (engine, facts) =
            engine(
                checks =
                    FiringChecks {
                        schedule,
                        _,
                        snapshot,
                        ->
                        schedule.limits.exceeded(snapshot, "common")
                    },
            )
        facts.activeTotal = 2

        val failed = engine.tick(def, engine.start(def, ScheduleState(nextAt = start)), facts, start)

        failed.spawned shouldBe false
        failed.note shouldBe "active_total 2 reached"
    }

    @Test
    @Tag("R-SCH-06")
    fun `limits of the types, the worlds and the cooldown read the facts`() {
        val facts = FakeFacts(seeded(1)).also { it.now = start }
        facts.activeTotal = 5
        facts.perType["rare"] = 1
        facts.perWorld["world"] = 4
        facts.lastEnded["rare"] = start - minutes(5)

        ScheduleLimits().exceeded(facts, "rare") shouldBe null
        ScheduleLimits(activeTotal = 5).exceeded(facts, "rare") shouldBe "active_total 5 reached"
        ScheduleLimits(activePerType = 1).exceeded(facts, "rare") shouldBe "active_per_type 1 reached for rare"
        ScheduleLimits(activePerType = 1).exceeded(facts, "common") shouldBe null
        ScheduleLimits(activePerWorld = 4).exceeded(facts, null) shouldBe "active_per_world 4 reached in [world]"
        ScheduleLimits(cooldownPerType = dur("20m")).exceeded(facts, "rare") shouldBe
            "cooldown_per_type of rare is not over"
        ScheduleLimits(cooldownPerType = dur("2m")).exceeded(facts, "rare") shouldBe null
    }

    @Test
    @Tag("R-SCH-05")
    fun `pick follows the weights and a formula weight on the online count`() {
        val def =
            nowSchedule().copy(
                every = interval("1t"),
                pick =
                    mapOf(
                        "common" to PickWeight.Fixed(90.0),
                        "legendary" to
                            PickWeight.Formula("=online > 25 ? 10 : 0") { if (it.online > 25) 10.0 else 0.0 },
                    ),
            )
        val (engine, facts) = engine()
        val picks = ArrayList<String>()
        var state = engine.start(def, ScheduleState(nextAt = start))
        var moment = start
        repeat(400) { round ->
            facts.online = if (round % 2 == 0) 10 else 100
            val result = engine.tick(def, state, facts, moment)
            picks += checkNotNull(result.request).typeId
            state = result.state
            moment = checkNotNull(state.nextAt)
        }
        // The legendary weight is zero on a small server and positive on a busy one, so both are seen.
        picks.any { it == "common" } shouldBe true
        picks.any { it == "legendary" } shouldBe true
        val legendaryShare = picks.count { it == "legendary" }.toDouble() / picks.size
        // On the busy half the formula weighs ten against ninety: about one pick in twenty overall.
        withClue("legendary share $legendaryShare") { (legendaryShare in 0.03..0.08) shouldBe true }
    }

    @Test
    @Tag("R-SCH-05")
    fun `a pick without a positive weight fails the firing`() {
        val def =
            nowSchedule().copy(
                pick = mapOf("storm" to PickWeight.Formula("x") { Double.NaN }),
                onFail = OnFail.Skip,
            )
        val (engine, facts) = engine()
        val failed = engine.tick(def, engine.start(def, ScheduleState(nextAt = start)), facts, start)

        failed.spawned shouldBe false
        failed.note shouldBe "no type of pick has a positive weight; skipped"
    }

    @Test
    @Tag("R-SCH-10")
    fun `two schedules due at one moment fire by priority and then by id`() {
        val (engine, facts) = engine()
        val late = nowSchedule("late").copy(priority = 10)
        val first = nowSchedule("beta")
        val second = nowSchedule("alpha")
        val due =
            listOf(
                late to ScheduleState(nextAt = start),
                first to ScheduleState(nextAt = start),
                second to ScheduleState(nextAt = start),
            )

        engine.dueOrder(due).map { it.first.id } shouldBe listOf("alpha", "beta", "late")
        engine.nextDue(due)?.first?.id shouldBe "alpha"
        engine.nextDue(listOf(late to ScheduleState(nextAt = start + 1))) shouldBe null
        facts.online = 10
    }

    @Test
    @Tag("R-SCH-08")
    fun `a paused schedule does not fire and resumes where it waited`() {
        val (engine, facts) = engine()
        val def = nowSchedule()
        val paused = engine.start(def, ScheduleState(nextAt = start)).pause()

        engine.isDue(def, paused, start) shouldBe false
        engine.tick(def, paused, facts, start).spawned shouldBe false

        val resumed = paused.resume()
        engine.isDue(def, resumed, start) shouldBe true
        engine.tick(def, resumed, facts, start).spawned shouldBe true
        resumed.resume() shouldBe resumed
    }

    @Test
    @Tag("R-SCH-08")
    fun `skip passes the next moment`() {
        val (engine, facts) = engine()
        val def = nowSchedule()
        val skipped = engine.start(def, ScheduleState(nextAt = start)).skip()

        val result = engine.tick(def, skipped, facts, start)

        result.spawned shouldBe false
        result.note shouldBe "skipped"
        result.state.skipNext shouldBe false
        // Skipping a waiting firing drops the retry and waits for the next moment.
        val pending =
            ScheduleState(nextAt = start, pending = ScheduleState.Pending(start + minutes(5), "x"), retries = 1)
        val skippedPending = pending.skip()
        skippedPending.pending shouldBe null
        skippedPending.retries shouldBe 0
    }

    @Test
    @Tag("R-SCH-08")
    fun `a pause asked while the moment is due does not fire that moment`() {
        val (engine, facts) = engine()
        val def = nowSchedule()
        val state = engine.start(def, ScheduleState(nextAt = start))
        val paused = state.copy(pausedWhenDue = true)

        val waiting = engine.tick(def, paused, facts, start)
        waiting.spawned shouldBe false
        val later = start + minutes(1)
        facts.now = later
        val skipped = engine.tick(def, waiting.state, facts, later)
        skipped.spawned shouldBe false
        skipped.note shouldBe "paused, skipped one firing"
        (checkNotNull(skipped.state.nextAt) > later) shouldBe true
    }

    @Test
    @Tag("R-SCH-09")
    fun `S-09 catch_up run_once fires once after a restart and skip waits`() {
        val (engine, facts) = engine(now = start + hours(2))
        val missed = start
        val def = nowSchedule().copy(every = interval("40m"), catchUp = CatchUp.RUN_ONCE)

        val caught = engine.start(def, ScheduleState(nextAt = missed), start + hours(2))
        val first = engine.tick(def, caught, facts, start + hours(2))
        first.spawned shouldBe true
        (checkNotNull(first.state.nextAt) > start + hours(2)) shouldBe true
        val second = engine.tick(def, first.state, facts, start + hours(2))
        second.spawned shouldBe false

        val skipping = engine.start(def.copy(catchUp = CatchUp.SKIP), ScheduleState(nextAt = missed), start + hours(2))
        (checkNotNull(skipping.nextAt) > start + hours(2)) shouldBe true
        engine.tick(def.copy(catchUp = CatchUp.SKIP), skipping, facts, start + hours(2)).spawned shouldBe false
    }

    @Test
    @Tag("R-SCH-09")
    fun `a stored moment that has not come is kept`() {
        val (engine, _) = engine()
        val def = nowSchedule()
        val stored = ScheduleState(nextAt = start + minutes(10), lastAt = start)

        engine.start(def, stored, start) shouldBe stored
        // A state that never fired takes the first moment of the schedule.
        val fresh = engine.start(def, ScheduleState(), start)
        (checkNotNull(fresh.nextAt) > start) shouldBe true
    }

    @Test
    @Tag("R-SCH-09")
    fun `catch_up run_once waits when the following moment is still ahead`() {
        val (engine, facts) = engine(now = start + minutes(10))
        val def = nowSchedule().copy(every = interval("1h"), catchUp = CatchUp.RUN_ONCE)

        val caught = engine.start(def, ScheduleState(nextAt = start), start + minutes(10))

        // The moment after the missed one is still ahead, so the restart does not fire at once.
        (checkNotNull(caught.nextAt) in start + hours(1)..start + hours(2)) shouldBe true
        engine.tick(def, caught, facts, start + minutes(10)).spawned shouldBe false
    }

    @Test
    @Tag("R-SCH-09")
    fun `a state without a moment gets the first moment and an early tick does nothing`() {
        val (engine, facts) = engine()
        val def = nowSchedule()

        val scheduled = engine.tick(def, ScheduleState(), facts, start)
        scheduled.spawned shouldBe false
        scheduled.note shouldBe "scheduled"
        (checkNotNull(scheduled.state.nextAt) > start) shouldBe true

        val early = engine.tick(def, ScheduleState(nextAt = start + hours(1)), facts, start)
        early.spawned shouldBe false
        early.note shouldBe "early"
    }

    @Test
    @Tag("R-SCH-02")
    fun `an every schedule draws its next moment after each firing`() {
        val (engine, facts) = engine()
        val def = nowSchedule().copy(every = interval("40m", "70m"))

        var state = engine.start(def, ScheduleState(nextAt = start))
        var moment = start
        repeat(5) {
            val result = engine.tick(def, state, facts, moment)
            result.spawned shouldBe true
            val next = checkNotNull(result.state.nextAt)
            (next in moment + minutes(40)..moment + minutes(70)) shouldBe true
            state = result.state
            moment = next
        }
    }

    @Test
    @Tag("R-SCH-01")
    fun `the stream of a schedule is stable for its id`() {
        ScheduleEngine.fnv1a("evening") shouldBe ScheduleEngine.fnv1a("evening")
        (ScheduleEngine.fnv1a("evening") != ScheduleEngine.fnv1a("friday")) shouldBe true
    }
}

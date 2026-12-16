// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.engine.machine

import dev.roxandi.manna.engine.domain.CarrierKind
import dev.roxandi.manna.engine.domain.OpeningMode
import dev.roxandi.quill.core.value.QDuration
import dev.roxandi.quill.testkit.SeededRandom
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Suppress("LargeClass") // one machine, one harness: its cases stay together
class DropMachineTest {
    @Suppress("LongMethod")
    @Test
    @Tag("R-DROP-01")
    @Tag("R-DROP-02")
    @Tag("R-DROP-04")
    @Tag("R-DROP-05")
    @Tag("R-DROP-06")
    @Tag("R-DROP-07")
    @Tag("R-DROP-08")
    @Tag("R-DROP-10")
    @Tag("R-DROP-11")
    @Tag("R-OPEN-02")
    @Tag("R-OPEN-03")
    @Tag("R-REV-05")
    @Tag("R-TIME-01")
    fun `S-04 runs the full cycle of the legendary drop without a world`() {
        val claims = RevealStep(0, 0, 0, "diamond", 4, "rare")
        val more =
            listOf(
                RevealStep(4_000, 1, 1, "gold", 8, "common"),
                RevealStep(8_000, 2, 2, "apple", 2, "common"),
                RevealStep(12_000, 3, 3, "scrap", 1, "epic"),
                RevealStep(30_000, 4, 4, "elytra", 1, "legendary"),
                RevealStep(31_000, 5, 5, "chestplate", 1, "epic"),
            )
        val context =
            context(
                rules(
                    announced = 120_000,
                    carrier = CarrierKind.SKY_FALL,
                    fall = 20_000,
                    lock = 90_000,
                    maxWait = 600_000,
                    opening = OpeningMode.HOLD,
                    hold = 8_000,
                    openTimeout = 300_000,
                ),
                lootTotal = 6,
                steps = listOf(claims) + more,
                countdowns = listOf(30_000),
            )
        val run = Harness(context)

        run.wake(0)
        run.state.phase shouldBe DropPhase.ANNOUNCED
        run.wake(90_000)
        run.events("countdown").size shouldBe 1
        run.wake(120_000)
        run.state.phase shouldBe DropPhase.FALLING
        run.wake(140_000)
        run.state.phase shouldBe DropPhase.LANDED
        run.state.unlocked shouldBe false
        run.wake(230_000)
        run.state.unlocked shouldBe true
        run.step(DropInput.ContainerOpened("Steve", 230_001))
        run.state.phase shouldBe DropPhase.OPENING
        run.step(DropInput.ContainerOpened("Steve", 230_501))
        run.step(DropInput.HoldProgress("Steve", 20, 231_001))
        run.step(DropInput.HoldBroken("Steve", "damage", 232_001))
        run.step(DropInput.HoldProgress("Steve", 160, 240_001))
        run.state.phase shouldBe DropPhase.REVEALING
        run.wake(271_001)
        run.state.phase shouldBe DropPhase.OPEN
        run.state.revealed shouldBe 6

        (0..5).forEach { slot -> run.step(DropInput.TakeAttempt("Steve", slot, "left", 272_001L + slot)) }

        run.state.phase shouldBe DropPhase.ENDED
        run.state.endReason shouldBe EndReason.LOOTED
        run.phases() shouldContainExactly
            listOf(
                "scheduled -> announced",
                "announced -> falling",
                "falling -> landed",
                "landed -> opening",
                "opening -> revealing",
                "revealing -> open",
                "open -> ended",
            )
        run.events("announce").size shouldBe 1
        run.events("fall_start").size shouldBe 1
        run.events("land").size shouldBe 1
        run.events("unlock").size shouldBe 1
        run.events("open_start").size shouldBe 1
        run.events("open_break").single().vars["reason"] shouldBe "damage"
        run.events("opened").size shouldBe 1
        run.events("reveal").size shouldBe 6
        run.events("reveal_rare").size shouldBe 4
        run.events("take").size shouldBe 6
        run.events("looted").size shouldBe 1
        run.events("end").single().vars["reason"] shouldBe "looted"
        run.intents.filterIsInstance<Intent.PutItem>().size shouldBe 6
        run.intents.filterIsInstance<Intent.AllowTake>().size shouldBe 6
        run.intents.filterIsInstance<Intent.Cleanup>().size shouldBe 1
    }

    @Test
    @Tag("R-DROP-02")
    fun `disabled phases are skipped without their events`() {
        val context =
            context(
                rules(
                    announceEnabled = false,
                    carrier = CarrierKind.APPEAR,
                    lock = 0,
                    opening = OpeningMode.NONE,
                ),
                lootTotal = 1,
                steps = listOf(RevealStep(0, 0, 0)),
            )
        val run = Harness(context)

        run.wake(0)
        run.state.phase shouldBe DropPhase.LANDED
        run.state.unlocked shouldBe true
        run.step(DropInput.ContainerOpened("Steve", 1))
        run.state.phase shouldBe DropPhase.OPEN

        run.intents
            .filterIsInstance<Intent.PhaseChanged>()
            .map { it.phase } shouldContainExactly listOf(DropPhase.LANDED, DropPhase.REVEALING, DropPhase.OPEN)

        val names = run.fired.map { it.event }
        names shouldNotContain "announce"
        names shouldNotContain "countdown"
        names shouldNotContain "fall_start"
        names shouldNotContain "unlock"
        names shouldNotContain "open_start"
        names shouldNotContain "open_progress"
        names shouldContain "land"
        names shouldContain "opened"
        run.phases() shouldNotContain "scheduled -> announced"
        run.phases() shouldNotContain "announced -> falling"
        run.phases() shouldNotContain "falling -> landed"
        run.phases() shouldNotContain "landed -> opening"
    }

    @Test
    @Tag("R-DROP-02")
    fun `countdown at 30 seconds fires exactly once`() {
        val context =
            context(
                rules(announced = 120_000, carrier = CarrierKind.APPEAR, lock = 0),
                lootTotal = 1,
                steps = listOf(RevealStep(0, 0, 0)),
                countdowns = listOf(30_000, 200_000),
            )
        val run = Harness(context)

        run.wake(0)
        run.wake(1_000)
        run.wake(90_000)
        run.wake(91_000)
        run.wake(120_000)

        run.events("countdown").size shouldBe 1
        val countdown = run.events("countdown").single()
        countdown.args["at"] shouldBe QDuration.ofMillis(30_000)
    }

    @Test
    @Tag("R-OPEN-02")
    @Tag("R-OPEN-03")
    fun `open progress is reported at 25, 50 and 75 once per player`() {
        val context =
            context(
                rules(
                    announceEnabled = false,
                    carrier = CarrierKind.APPEAR,
                    lock = 0,
                    opening = OpeningMode.HOLD,
                    hold = 8_000,
                ),
                lootTotal = 0,
            )
        val run = Harness(context)

        run.wake(0)
        run.step(DropInput.ContainerOpened("Steve", 1))
        run.step(DropInput.HoldProgress("Steve", 40, 2_001))
        run.step(DropInput.HoldProgress("Steve", 40, 4_001))
        run.step(DropInput.HoldProgress("Steve", 40, 6_001))
        run.step(DropInput.HoldProgress("Steve", 40, 8_001))

        run.events("open_progress").map { it.vars["progress"] } shouldContainExactly listOf(25, 50, 75)
        run.state.phase shouldBe DropPhase.ENDED
    }

    @Test
    @Tag("R-OPEN-05")
    fun `clicks faster than the interval are not counted`() {
        val context =
            context(
                rules(
                    announceEnabled = false,
                    carrier = CarrierKind.APPEAR,
                    lock = 0,
                    opening = OpeningMode.CLICKS,
                    clicks = 3,
                    minInterval = 250,
                    hold = 3_000,
                ),
                lootTotal = 1,
                steps = listOf(RevealStep(10_000, 0, 0)),
            )
        val run = Harness(context)

        run.wake(0)
        run.step(DropInput.ContainerOpened("Steve", 1_000))
        run.step(DropInput.ContainerOpened("Steve", 1_100))
        run.step(DropInput.ContainerOpened("Steve", 1_400))
        run.step(DropInput.ContainerOpened("Steve", 1_500))
        run.step(DropInput.HoldBroken("Steve", "damage", 1_550))
        run.state.phase shouldBe DropPhase.OPENING

        run.step(DropInput.ContainerOpened("Steve", 1_700))
        run.state.phase shouldBe DropPhase.REVEALING
    }

    @Test
    @Tag("R-DROP-05")
    @Tag("R-DROP-10")
    fun `max wait without an opener ends the drop as expired`() {
        val context =
            context(
                rules(announceEnabled = false, carrier = CarrierKind.APPEAR, lock = 0, maxWait = 600_000),
                lootTotal = 1,
                steps = listOf(RevealStep(0, 0, 0)),
            )
        val run = Harness(context)

        run.wake(0)
        run.wake(600_000)

        run.state.phase shouldBe DropPhase.ENDED
        run.state.endReason shouldBe EndReason.EXPIRED
        run.events("unlock").size shouldBe 0
    }

    @Test
    @Tag("R-BRG-05")
    fun `a guarded drop stays locked until its lock time passed and the guards are dead`() {
        val rules = rules(announceEnabled = false, lock = 60_000, guarded = true)
        val run = Harness(context(rules, lootTotal = 1, steps = listOf(RevealStep(0, 0, 0))))

        run.wake(0)
        run.wake(90_000)
        run.state.unlocked shouldBe false
        run.step(DropInput.ContainerOpened("Steve", 90_000))
        run.state.phase shouldBe DropPhase.LANDED

        run.step(DropInput.GuardsDead(91_000))
        run.state.unlocked shouldBe true
        run.events("unlock").size shouldBe 1
        run.step(DropInput.GuardsDead(92_000))
        run.events("unlock").size shouldBe 1
    }

    @Test
    @Tag("R-BRG-05")
    fun `guards that die before the lock time do not end it early`() {
        val rules = rules(announceEnabled = false, lock = 60_000, guarded = true)
        val run = Harness(context(rules, lootTotal = 1))

        run.wake(0)
        run.step(DropInput.GuardsDead(30_000))

        run.state.unlocked shouldBe false
    }

    @Test
    @Tag("R-DROP-03")
    fun `conditions lost at the end of the announcement cancel the drop`() {
        val context =
            context(
                rules(announced = 60_000, carrier = CarrierKind.SKY_FALL, fall = 1_000),
                lootTotal = 1,
                steps = listOf(RevealStep(0, 0, 0)),
            )
        val run = Harness(context)

        run.wake(0)
        run.step(DropInput.ConditionsResult("online", false, 1_000))
        run.wake(60_000)

        run.state.phase shouldBe DropPhase.ENDED
        run.state.endReason shouldBe EndReason.CONDITIONS_LOST
        run.events("fall_start").size shouldBe 0
        val notify = run.intents.filterIsInstance<Intent.Notify>().single()
        notify.template shouldBe "cancelled"
    }

    @Test
    @Tag("R-DROP-10")
    fun `a chunk unload despawns only when the rule says so`() {
        val despawn =
            Harness(
                context(
                    rules(announceEnabled = false, carrier = CarrierKind.APPEAR, chunkUnloadDespawns = true),
                    lootTotal = 1,
                ),
            )
        despawn.wake(0)
        despawn.step(DropInput.ChunkUnloaded(1))
        despawn.state.endReason shouldBe EndReason.despawn("on_chunk_unload")
        despawn.events("despawn").single().vars["reason"] shouldBe "on_chunk_unload"
        despawn.events("end").size shouldBe 1

        val keep =
            Harness(
                context(
                    rules(announceEnabled = false, carrier = CarrierKind.APPEAR, chunkUnloadDespawns = false),
                    lootTotal = 1,
                ),
            )
        keep.wake(0)
        keep.step(DropInput.ChunkUnloaded(1))
        keep.state.isEnded shouldBe false
    }

    @Test
    @Tag("R-DROP-10")
    fun `server stop ends only a non-persistent drop`() {
        val persistent =
            Harness(
                context(rules(announceEnabled = false, carrier = CarrierKind.APPEAR, persist = true), lootTotal = 1),
            )
        persistent.wake(0)
        persistent.step(DropInput.ServerStopping(1))
        persistent.state.isEnded shouldBe false

        val transient =
            Harness(
                context(rules(announceEnabled = false, carrier = CarrierKind.APPEAR, persist = false), lootTotal = 1),
            )
        transient.wake(0)
        transient.step(DropInput.ServerStopping(1))
        transient.state.endReason shouldBe EndReason.SERVER_STOP
    }

    @Test
    @Tag("R-DROP-10")
    fun `a command stop ends the drop with its reason`() {
        val cancelled =
            Harness(context(rules(announceEnabled = false, carrier = CarrierKind.APPEAR), lootTotal = 1))
        cancelled.wake(0)
        cancelled.step(DropInput.Command(true, null, 1))
        cancelled.state.endReason shouldBe EndReason.CANCELLED

        val named = Harness(context(rules(announceEnabled = false, carrier = CarrierKind.APPEAR), lootTotal = 1))
        named.wake(0)
        named.step(DropInput.Command(true, "admin_stop", 1))
        named.state.endReason shouldBe EndReason("admin_stop")

        val despawn =
            Harness(context(rules(announceEnabled = false, carrier = CarrierKind.APPEAR), lootTotal = 1))
        despawn.wake(0)
        despawn.step(DropInput.Command(true, "despawn:manual", 1))
        despawn.state.endReason shouldBe EndReason.despawn("manual")
        despawn.events("despawn").single().vars["reason"] shouldBe "manual"
    }

    @Test
    @Tag("R-TIME-01")
    @Tag("R-DROP-10")
    fun `any sequence of wakes and holds reaches an end within the timeouts`() {
        repeat(40) { seed ->
            val context =
                context(
                    rules(
                        announced = 60_000,
                        carrier = CarrierKind.SKY_FALL,
                        fall = 10_000,
                        lock = 30_000,
                        maxWait = 300_000,
                        opening = OpeningMode.HOLD,
                        hold = 8_000,
                        openTimeout = 60_000,
                    ),
                    lootTotal = 3,
                    steps =
                        listOf(
                            RevealStep(0, 0, 0),
                            RevealStep(5_000, 1, 1),
                            RevealStep(10_000, 2, 2),
                        ),
                )
            val run = Harness(context)
            val random = SeededRandom(seed.toLong())
            var iterations = 0
            while (!run.state.isEnded && iterations++ < 2_000) {
                when (run.state.phase) {
                    DropPhase.LANDED -> {
                        if (run.state.unlocked) {
                            run.step(DropInput.ContainerOpened("Steve", run.now + 1))
                        } else {
                            run.wake(run.now + 1_000)
                        }
                    }

                    DropPhase.OPENING -> {
                        run.step(DropInput.HoldProgress("Steve", 40, run.now + 1))
                    }

                    DropPhase.REVEALING -> {
                        run.wake(run.now + 5_000)
                    }

                    DropPhase.OPEN -> {
                        run.wake(run.now + 60_000)
                    }

                    else -> {
                        run.wake(run.now + 1_000L + random.nextInt(20_000))
                    }
                }
            }

            withClue("seed $seed, phase ${run.state.phase}") {
                run.state.isEnded shouldBe true
                run.state.endReason shouldNotBe null
            }
        }
    }

    @Test
    @Tag("R-OPEN-03")
    @Tag("R-OPEN-04")
    @Tag("R-DROP-10")
    fun `nearby players, contests, breaks and denials follow the inputs`() {
        val context =
            context(
                rules(
                    announced = 20_000,
                    carrier = CarrierKind.SKY_FALL,
                    fall = 10_000,
                    lock = 10_000,
                    maxWait = 60_000,
                    opening = OpeningMode.HOLD,
                    hold = 4_000,
                    reset = false,
                    contest = "pause",
                ),
                lootTotal = 2,
                steps = listOf(RevealStep(1_000, 0, 0), RevealStep(2_000, 1, 1)),
                radii = setOf(10),
            )
        val run = Harness(context)

        run.wake(0)
        run.step(DropInput.TakeAttempt("a", 0, "left", 1_000))
        run.step(DropInput.PlayersNear(mapOf("a" to 5.0), 1_500))
        run.step(DropInput.PlayersNear(mapOf("b" to 15.0), 2_000))
        run.step(DropInput.ConditionsResult("online", false, 3_000))
        run.step(DropInput.ConditionsResult("online", true, 3_100))
        run.wake(20_000)
        run.wake(30_000)
        run.wake(40_000)
        run.step(DropInput.ContainerOpened("a", 40_001))
        run.step(DropInput.PlayersNear(mapOf("a" to 5.0, "b" to 5.0), 40_002))
        run.step(DropInput.HoldProgress("a", 20, 41_002))
        run.events("open_progress").size shouldBe 0
        run.step(DropInput.PlayersNear(mapOf("a" to 5.0), 42_000))
        run.step(DropInput.HoldProgress("a", 20, 42_001))
        run.step(DropInput.HoldBroken("a", "leave", 42_002))
        run.step(DropInput.HoldProgress("a", 60, 44_001))
        run.state.phase shouldBe DropPhase.REVEALING
        run.step(DropInput.ContainerClosed("a", 44_002))
        run.wake(45_001)
        run.wake(46_001)
        run.state.phase shouldBe DropPhase.OPEN
        run.step(DropInput.TakeAttempt("a", 9, "left", 46_002))
        run.step(DropInput.TakeAttempt("a", 0, "left", 46_003))
        run.step(DropInput.TakeAttempt("a", 1, "left", 46_004))

        run.events("deny").map { it.vars["reason"] } shouldContain "locked"
        run.events("deny").map { it.vars["reason"] } shouldContain "empty"
        run.events("player_enter").size shouldBe 3
        run.events("player_leave").size shouldBe 2
        run.events("open_break").single().vars["reason"] shouldBe "leave"
        run.events("open_progress").map { it.vars["progress"] } shouldContainExactly listOf(25, 50, 75)
        run.state.endReason shouldBe EndReason.LOOTED
        run.state.viewers shouldBe emptySet()
    }

    @Suppress("LongMethod")
    @Test
    @Tag("R-DROP-01")
    @Tag("R-OPEN-02")
    @Tag("R-OPEN-03")
    fun `guards and missing deadlines are safe`() {
        val zero =
            Harness(
                context(
                    rules(announceEnabled = true, announced = 0, carrier = CarrierKind.SKY_FALL, fall = 0, lock = 0),
                    lootTotal = 0,
                ),
            )
        zero.wake(0)
        zero.state.phase shouldBe DropPhase.LANDED
        zero.step(DropInput.ContainerOpened("a", 1))
        zero.state.isEnded shouldBe true
        zero.step(DropInput.Wake(2))
        zero.state.isEnded shouldBe true

        val locked =
            Harness(
                context(
                    rules(announceEnabled = false, carrier = CarrierKind.APPEAR, lock = 10_000),
                    lootTotal = 1,
                ),
            )
        locked.wake(0)
        locked.step(DropInput.ContainerOpened("a", 1))
        locked.state.phase shouldBe DropPhase.LANDED
        locked.wake(2)
        locked.state.unlocked shouldBe false

        val hold =
            Harness(
                context(
                    rules(
                        announceEnabled = false,
                        carrier = CarrierKind.APPEAR,
                        lock = 0,
                        opening = OpeningMode.HOLD,
                        hold = 4_000,
                    ),
                    lootTotal = 0,
                ),
            )
        hold.wake(0)
        hold.step(DropInput.HoldProgress("a", 10, 1))
        hold.step(DropInput.ContainerOpened("a", 2))
        hold.step(DropInput.HoldProgress("b", 10, 3))
        hold.step(DropInput.HoldBroken("b", "damage", 4))
        hold.step(DropInput.HoldBroken("a", "stand_up", 5))
        hold.step(DropInput.ContainerClosed("a", 6))
        hold.state.phase shouldBe DropPhase.OPENING

        val rules = rules(announceEnabled = false, carrier = CarrierKind.APPEAR)
        val context = context(rules, lootTotal = 1)
        val announced = DropMachine.initial("drop", 0).copy(phase = DropPhase.ANNOUNCED, deadline = null)
        DropMachine.step(announced, DropInput.Wake(1), context).nextWakeAt shouldBe null
        val falling = DropMachine.initial("drop", 0).copy(phase = DropPhase.FALLING, deadline = null)
        DropMachine.step(falling, DropInput.Wake(1), context).state.phase shouldBe DropPhase.FALLING
        val opening = DropMachine.initial("drop", 0).copy(phase = DropPhase.OPENING, deadline = null)
        DropMachine.step(opening, DropInput.Wake(1), context).state.phase shouldBe DropPhase.OPENING

        val blank =
            Harness(context(rules(announceEnabled = false, carrier = CarrierKind.APPEAR), lootTotal = 1))
        blank.wake(0)
        blank.step(DropInput.Command(true, " ", 1))
        blank.state.endReason shouldBe EndReason.CANCELLED
    }

    @Test
    @Tag("R-OPEN-01")
    @Tag("R-OPEN-06")
    fun `viewers of a revealing and open container are tracked`() {
        val context =
            context(
                rules(announceEnabled = false, carrier = CarrierKind.APPEAR, lock = 0),
                lootTotal = 2,
                steps = listOf(RevealStep(0, 0, 0), RevealStep(5_000, 1, 1)),
            )
        val run = Harness(context)

        run.wake(0)
        run.step(DropInput.ContainerOpened("a", 1))
        run.state.phase shouldBe DropPhase.REVEALING
        run.step(DropInput.ContainerOpened("b", 2))
        run.step(DropInput.TakeAttempt("a", 0, "left", 3))
        run.wake(5_001)
        run.state.phase shouldBe DropPhase.OPEN
        run.step(DropInput.ContainerOpened("c", 6_000))
        run.state.viewers shouldBe setOf("a", "b", "c")
        run.step(DropInput.TakeAttempt("a", 1, "left", 6_001))
        run.state.endReason shouldBe EndReason.LOOTED
    }

    @Test
    @Tag("R-DROP-08")
    fun `a revealing drop whose loot is already taken ends as looted`() {
        val context =
            context(
                rules(announceEnabled = false, carrier = CarrierKind.APPEAR, lock = 0),
                lootTotal = 1,
                steps = listOf(RevealStep(0, 0, 0)),
            )
        val revealing =
            DropMachine
                .initial("drop", 0)
                .copy(phase = DropPhase.REVEALING, since = 0, deadline = null, nextStep = 1, taken = 1)

        val result = DropMachine.step(revealing, DropInput.Wake(1), context)

        result.state.endReason shouldBe EndReason.LOOTED
    }

    @Test
    @Tag("R-DROP-07")
    fun `a drop without reveal steps opens at once`() {
        val context =
            context(
                rules(announceEnabled = false, carrier = CarrierKind.APPEAR, lock = 0),
                lootTotal = 1,
            )
        val run = Harness(context)

        run.wake(0)
        run.step(DropInput.ContainerOpened("a", 1))

        run.state.phase shouldBe DropPhase.OPEN
    }

    private fun context(
        rules: MachineRules,
        lootTotal: Int,
        steps: List<RevealStep> = emptyList(),
        countdowns: List<Long> = emptyList(),
        radii: Set<Int> = emptySet(),
    ): MachineContext =
        MachineContext(
            rules = rules,
            lootTotal = lootTotal,
            revealSteps = steps,
            countdownMarks = countdowns,
            playerRadii = radii,
        )

    @Suppress("LongParameterList")
    private fun rules(
        announceEnabled: Boolean = true,
        announced: Long = 120_000,
        carrier: CarrierKind = CarrierKind.APPEAR,
        fall: Long = 0,
        lock: Long = 0,
        maxWait: Long = 600_000,
        opening: OpeningMode = OpeningMode.NONE,
        hold: Long = 8_000,
        clicks: Int = 10,
        minInterval: Long = 250,
        reset: Boolean = true,
        contest: String = "ignore",
        openTimeout: Long = 300_000,
        persist: Boolean = true,
        chunkUnloadDespawns: Boolean = false,
        guarded: Boolean = false,
    ): MachineRules =
        MachineRules(
            announceEnabled = announceEnabled,
            announced = announced,
            carrier = carrier,
            fall = fall,
            lock = lock,
            maxWait = maxWait,
            opening =
                OpeningRules(
                    mode = opening,
                    time = hold,
                    radius = 4,
                    lookAngle = 35.0,
                    require = setOf("look"),
                    breakOn = setOf("damage", "leave"),
                    reset = reset,
                    contest = contest,
                    clicks = clicks,
                    minInterval = minInterval,
                ),
            openTimeout = openTimeout,
            persist = persist,
            chunkUnloadDespawns = chunkUnloadDespawns,
            lockUntilGuardsDead = guarded,
        )

    private class Harness(
        private val context: MachineContext,
        start: Long = 0,
    ) {
        var state: DropState = DropMachine.initial("drop", start)
            private set
        var now: Long = start
            private set
        val intents: MutableList<Intent> = ArrayList()
        val fired: MutableList<Intent.FireEvent> = ArrayList()
        val journal: MutableList<JournalEntry> = ArrayList()

        fun step(input: DropInput): StepResult {
            now = maxOf(now, input.at)
            val result = DropMachine.step(state, input, context)
            state = result.state
            intents += result.intents
            fired += result.intents.filterIsInstance<Intent.FireEvent>()
            journal += result.journal
            return result
        }

        fun wake(at: Long): StepResult {
            now = maxOf(now, at)
            return step(DropInput.Wake(now))
        }

        fun events(name: String): List<Intent.FireEvent> = fired.filter { it.event == name }

        fun phases(): List<String> = journal.filter { it.kind == "phase" }.map { it.detail }
    }
}

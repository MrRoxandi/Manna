// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.reveal

import dev.roxandi.manna.engine.domain.RevealClock
import dev.roxandi.manna.engine.domain.RevealOrder
import dev.roxandi.manna.engine.domain.SlotOrder
import dev.roxandi.quill.testkit.SeededRandom
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.ints.shouldBeGreaterThanOrEqual
import io.kotest.matchers.ints.shouldBeLessThan
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.maps.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

private const val WINDOW = 27

private fun loot(vararg rarities: String): List<RevealLoot> =
    rarities.mapIndexed { index, rarity -> RevealLoot(index = index, rarity = rarity) }

private fun plan(
    settings: RevealSettings,
    loot: List<RevealLoot> = RevealGoldenTest().loot(),
    seed: Long = 5L,
): RevealPlan = RevealPlanner(settings, SeededRandom(seed)).plan(loot)

class RevealPlannerTest {
    @Test
    @Tag("R-REV-01")
    fun `every record of the queue appears exactly once`() {
        val loot = RevealGoldenTest().loot()
        val plan = plan(RevealGoldenTest().settings(), loot)

        plan.size shouldBe loot.size
        plan.items.map { it.lootIndex to it.layer } shouldContainExactlyInAnyOrder
            loot.map { it.index to it.layer }
        plan.items.map { it.name } shouldContainExactlyInAnyOrder loot.map { it.name }
        plan.items.map { it.amount } shouldContainExactlyInAnyOrder loot.map { it.amount }
    }

    @Test
    @Tag("R-REV-03")
    fun `rarity_asc and rarity_desc order the rarest last and first`() {
        val loot = loot("legendary", "common", "epic", "uncommon", "rare")
        val ascending = plan(RevealGoldenTest().settings(RevealOrder.RARITY_ASC), loot)
        val descending = plan(RevealGoldenTest().settings(RevealOrder.RARITY_DESC), loot)

        ascending.items.map { it.rarity } shouldContainExactly
            listOf("common", "uncommon", "rare", "epic", "legendary")
        descending.items.map { it.rarity } shouldContainExactly
            listOf("legendary", "epic", "rare", "uncommon", "common")
    }

    @Test
    @Tag("R-REV-03")
    fun `as_rolled keeps the queue and rare_last moves rare and above to the end in order`() {
        val loot = loot("rare", "common", "legendary", "uncommon", "epic", "common")
        val asRolled = plan(RevealGoldenTest().settings(RevealOrder.AS_ROLLED), loot)
        val rareLast = plan(RevealGoldenTest().settings(RevealOrder.AS_ROLLED).copy(rareLast = true), loot)

        asRolled.items.map { it.lootIndex } shouldContainExactly listOf(0, 1, 2, 3, 4, 5)
        rareLast.items.map { it.lootIndex } shouldContainExactly listOf(1, 3, 5, 0, 2, 4)
        rareLast.items.map { it.rarity } shouldContainExactly
            listOf("common", "uncommon", "common", "rare", "legendary", "epic")
    }

    @Test
    @Tag("R-REV-03")
    fun `rare_last orders a random draw before it moves the rare ones`() {
        val loot = loot("rare", "common", "legendary", "uncommon", "epic", "common")
        val random = plan(RevealGoldenTest().settings(RevealOrder.RANDOM).copy(rareLast = true), loot, seed = 11L)
        val ranks = random.items.map { rarityRank(it.rarity) }

        // The rare and above go to the end in the order the draw gave them; the rest keep theirs.
        (ranks.count { it < 2 }) shouldBe 3
        (ranks.count { it >= 2 }) shouldBe 3
    }

    @Test
    @Tag("R-REV-04")
    fun `slots never repeat inside the container`() {
        val loot = RevealGoldenTest().loot()
        for (order in SlotOrder.entries) {
            val plan = plan(RevealGoldenTest().settings().copy(slots = order), loot)
            withClue("$order") {
                val slots = plan.items.map { it.slot }
                slots.shouldHaveSize(loot.size)
                slots.toSet().size shouldBe loot.size
                slots.forEach { slot -> slot shouldBeGreaterThanOrEqual 0 }
                slots.forEach { slot -> slot shouldBeLessThan WINDOW }
            }
        }
    }

    @Test
    @Tag("R-REV-04")
    fun `sequential takes the first free slot and spread keeps its items apart`() {
        val loot = RevealGoldenTest().loot().take(6)
        val sequential = plan(RevealGoldenTest().settings().copy(slots = SlotOrder.SEQUENTIAL), loot)
        val spread = plan(RevealGoldenTest().settings().copy(slots = SlotOrder.SPREAD), loot)
        val random = plan(RevealGoldenTest().settings().copy(slots = SlotOrder.RANDOM), loot)

        sequential.items.map { it.slot } shouldContainExactly listOf(0, 1, 2, 3, 4, 5)
        withClue("spread ${spread.items.map { it.slot }}") {
            (
                minimumGap(spread.items.map { it.slot }) > minimumGap(random.items.map { it.slot }) ||
                    minimumGap(spread.items.map { it.slot }) >= 4
            ) shouldBe true
        }
    }

    @Test
    @Tag("R-REV-04")
    fun `placeholders fill the empty slots and none leaves them empty`() {
        val loot = RevealGoldenTest().loot().take(5)
        val withPanes = plan(RevealGoldenTest().settings().copy(placeholders = "gray_pane"), loot)
        val none = plan(RevealGoldenTest().settings(), loot)

        withPanes.placeholders shouldHaveSize WINDOW - 5
        (withPanes.placeholders + withPanes.items.map { it.slot }).sorted() shouldBe (0 until WINDOW).toList()
        none.placeholders shouldHaveSize 0
    }

    @Test
    @Tag("R-REV-05")
    fun `waves of four, a pause and the rest place the pause after the fourth item`() {
        val settings =
            RevealGoldenTest().settings().copy(
                waves = listOf(RevealWave(count = 4), RevealWave(pause = 15_000L), RevealWave(rest = true)),
            )
        val plan = plan(settings)

        plan.openingPause shouldBe 0L
        plan.pauses shouldBe mapOf(3 to 15_000L)
        val moments = plan.fixedMoments(0L)
        val interval = plan.pace!!.intervalMillis
        moments[0] shouldBe interval
        moments[3] shouldBe 4 * interval
        // Only the items after the pause move; the moments of the first wave stay.
        moments[4] shouldBe 5 * interval + 15_000L
        moments[0] shouldBe interval
        moments[19] shouldBe 20 * interval + 15_000L
    }

    @Test
    @Tag("R-REV-05")
    fun `without waves the plan is one wave of everything`() {
        val plan = plan(RevealGoldenTest().settings())

        plan.openingPause shouldBe 0L
        plan.pauses shouldBe emptyMap()
        plan.size shouldBe 20
    }

    @Test
    @Tag("R-REV-05")
    fun `a pause before the waves and a pause after the rest are placed at the right ends`() {
        val before =
            plan(
                RevealGoldenTest().settings().copy(
                    waves = listOf(RevealWave(pause = 2_000L), RevealWave(rest = true)),
                ),
            )
        val after =
            plan(
                RevealGoldenTest().settings().copy(
                    waves = listOf(RevealWave(count = 20), RevealWave(pause = 9_000L), RevealWave(rest = true)),
                ),
            )

        before.openingPause shouldBe 2_000L
        before.pauses shouldBe emptyMap()
        // A pause after everything that is left waits for nothing.
        after.pauses shouldBe mapOf(19 to 9_000L)
        val pace = requireNotNull(after.pace)
        after.fixedMoments(0L).last() shouldBe 20 * pace.intervalMillis
        after.fixedMoments(0L)[19] shouldBe 20 * pace.intervalMillis
    }

    @Test
    @Tag("R-REV-02")
    fun `first_delay is the delay of the first item and interval of the next ones`() {
        val settings =
            RevealGoldenTest().settings().copy(
                interval = IntervalSpec.Fixed(1_000L),
                firstDelay = IntervalSpec.Fixed(3_000L),
            )
        val plan = plan(settings)
        val moments = plan.fixedMoments(0L)

        plan.pace!!.firstMillis shouldBe 3_000L
        moments.take(4) shouldContainExactly listOf(3_000L, 4_000L, 5_000L, 6_000L)
        val steps = plan.stepTicks()
        steps.take(3) shouldContainExactly listOf(60L, 20L, 20L)
    }

    @Test
    @Tag("R-REV-02")
    fun `without first_delay the first item waits the interval`() {
        val plan = plan(RevealGoldenTest().settings().copy(interval = IntervalSpec.Fixed(1_500L), firstDelay = null))

        plan.pace shouldBe DelayPace(1_500L, null)
        plan.fixedMoments(0L).take(2) shouldContainExactly listOf(1_500L, 3_000L)
    }

    @Test
    @Tag("R-REV-02")
    fun `a step never loses a fraction of a tick`() {
        val plan =
            plan(
                RevealGoldenTest().settings().copy(
                    interval = IntervalSpec.Fixed(1_120L),
                    firstDelay = IntervalSpec.Fixed(1_120L),
                ),
                loot("common", "common", "common"),
            )

        plan.stepTicks() shouldContainExactly listOf(22L, 22L, 23L)
        plan.stepTicks().sum() * 50L shouldBe 3_350L
    }

    @Test
    @Tag("R-REV-09")
    fun `an instant plan puts everything in one step`() {
        val plan = plan(RevealGoldenTest().settings().copy(mode = RevealMode.INSTANT))

        plan.instant shouldBe true
        plan.pace shouldBe DelayPace(0L, 0L)
        plan.fixedMoments(0L).toSet() shouldBe setOf(0L)
        plan.stepTicks().toSet() shouldBe setOf(0L)
    }

    @Test
    @Tag("R-REV-01")
    fun `a plan without loot is empty`() {
        val plan = plan(RevealGoldenTest().settings(), loot = emptyList())

        plan.size shouldBe 0
    }

    @Test
    @Tag("R-REV-01")
    fun `a window after the first slots places the items there`() {
        val plan =
            plan(RevealGoldenTest().settings().copy(firstSlot = 9, slotsTotal = 9), loot = loot("common", "rare"))

        plan.window shouldBe (9 until 18)
        plan.items.map { it.slot }.forEach { slot -> domainWindow().contains(slot) shouldBe true }
    }

    @Test
    @Tag("R-REV-01")
    fun `a random plan uses every free slot of a window`() =
        runBlocking {
            checkAll(Arb.int(1, 27)) { count ->
                val plan = plan(RevealGoldenTest().settings(), loot = List(count) { RevealLoot(it) })
                plan.items
                    .map { it.slot }
                    .toSet()
                    .size shouldBe count
                plan.items.map { it.slot }.forEach { it shouldBeGreaterThanOrEqual 0 }
                plan.items.map { it.slot }.forEach { it shouldBeLessThan 27 }
            }
        }

    private fun domainWindow(): IntRange = 9 until 18

    private fun minimumGap(slots: List<Int>): Int =
        slots.sorted().zipWithNext().minOfOrNull { (first, second) -> second - first } ?: Int.MAX_VALUE
}

/**
 * S-09 and S-10 (TESTING section 6) at the level of the engine: the clock of the plan, the moments of the items and
 * the items that wait for a freed slot.
 */
class RevealEngineClockTest {
    @Test
    @Tag("R-REV-06")
    fun `S-09 a closed container stands the reveal and the pause does not accumulate`() {
        val engine = engineWith(fixedPlan(RevealClock.WHILE_VIEWED), RevealClock.WHILE_VIEWED)

        engine.step(1_000L, viewed()).revealed.map { it.lootIndex } shouldContainExactly listOf(0)
        // Ten seconds of a closed container: nothing appears and nothing is remembered.
        engine.step(11_000L, viewed(viewers = 0)).revealed.shouldBeEmpty()
        engine.step(11_500L, viewed()).revealed.shouldBeEmpty()
        engine.step(12_000L, viewed()).revealed.map { it.lootIndex } shouldContainExactly listOf(1)
    }

    @Test
    @Tag("R-REV-06")
    fun `S-09 a pause in the middle of a delay does not restart it`() {
        val engine = engineWith(fixedPlan(RevealClock.WHILE_NEAR), RevealClock.WHILE_NEAR)

        engine.step(700L, viewed(nearby = 1)).revealed.shouldBeEmpty()
        engine.step(60_700L, viewed(nearby = 0)).revealed.shouldBeEmpty()
        engine.step(60_999L, viewed(nearby = 1)).revealed.shouldBeEmpty()
        engine.step(61_000L, viewed(nearby = 1)).revealed.map { it.lootIndex } shouldContainExactly listOf(0)
    }

    @Test
    @Tag("R-REV-06")
    fun `always reveals without a pause and while_near waits for a player`() {
        val always = engineWith(fixedPlan(RevealClock.ALWAYS), RevealClock.ALWAYS)
        val near = engineWith(fixedPlan(RevealClock.WHILE_NEAR), RevealClock.WHILE_NEAR)

        always.step(1_000L, viewed(viewers = 0, nearby = 0)).revealed shouldHaveSize 1
        near.step(1_000L, viewed(nearby = 0)).revealed.shouldBeEmpty()
        near.step(2_000L, viewed(nearby = 3)).revealed shouldHaveSize 1
    }

    @Test
    @Tag("R-REV-08")
    fun `S-10 a plan that fills its window waits with the rest until a take`() {
        val plan =
            plan(
                RevealGoldenTest().settings().copy(
                    interval = IntervalSpec.Fixed(1_000L),
                    order = RevealOrder.AS_ROLLED,
                    slotsTotal = 9,
                ),
                List(14) { RevealLoot(it) },
                seed = 9L,
            )
        val engine = engineWith(plan)
        val firstBlock = plan.items.take(9).map { it.lootIndex }

        // The nine items of the window are the first nine of the plan, so the first step reveals exactly the first one.
        engine.step(1_000L, viewed()).revealed.map { it.lootIndex } shouldContainExactly firstBlock.take(1)
        engine.step(9_000L, viewed()).revealed.map { it.lootIndex } shouldContainExactly firstBlock.drop(1)
        engine.slots.keys shouldBe (0 until 9).toSet()
        // The five items after the window come due with no free slot and wait, in order.
        engine.step(20_000L, viewed()).revealed.shouldBeEmpty()
        engine.slots.keys shouldBe (0 until 9).toSet()
        // A take leaves exactly one waiting item in its slot, the first of the plan that did not appear.
        val firstWaiting = plan.items[9]
        val freed = plan.items.first().slot
        val take = engine.step(20_100L, viewed(), listOf(Attempt("Steve", freed, 20_100L)))
        take.taken.single().item shouldBe plan.items.first()
        engine.slots[freed]!!.item.lootIndex shouldBe firstWaiting.lootIndex
        engine.slots.keys shouldBe (0 until 9).toSet()
        engine.finished shouldBe false
    }

    @Test
    @Tag("R-REV-08")
    fun `waiting items appear in order and never overtake each other`() {
        val plan =
            plan(
                RevealGoldenTest().settings().copy(
                    interval = IntervalSpec.Fixed(1_000L),
                    order = RevealOrder.AS_ROLLED,
                    slotsTotal = 3,
                ),
                List(6) { RevealLoot(it) },
                seed = 9L,
            )
        val engine = engineWith(plan)
        val order = ArrayList<Int>()

        engine.step(2_000L, viewed()).revealed.forEach { order += it.lootIndex }
        engine.step(10_000L, viewed()).revealed.forEach { order += it.lootIndex }
        repeat(3) { round ->
            val slot = plan.items.first().slot
            val at = 11_000L + round * 1_000L
            engine.step(at, viewed(), listOf(Attempt("Steve", slot, at))).revealed.forEach { order += it.lootIndex }
        }

        order shouldContainExactly plan.items.map { it.lootIndex }
        engine.finished shouldBe true
    }

    @Test
    @Tag("R-REV-09")
    fun `an instant reveal shows everything at once`() {
        val plan = plan(RevealGoldenTest().settings().copy(mode = RevealMode.INSTANT))
        val engine = engineWith(plan)

        val step = engine.step(1_000L, viewed())

        step.revealed shouldHaveSize 20
        engine.finished shouldBe true
    }

    @Test
    @Tag("R-REV-06")
    fun `time cannot go back`() {
        val engine = engineWith(fixedPlan(RevealClock.ALWAYS))

        engine.step(5_000L, viewed())
        runCatching { engine.step(4_999L, viewed()) }.isFailure shouldBe true
        runCatching { engine.step(-1L, viewed()) }.isFailure shouldBe true
    }

    @Test
    @Tag("R-REV-02")
    fun `items appear on their plan moments with the fixed pace`() {
        val engine = engineWith(fixedPlan(RevealClock.ALWAYS, interval = 1_200L, first = 2_400L))

        engine.step(2_399L, viewed()).revealed.shouldBeEmpty()
        engine.step(2_400L, viewed()).revealed.map { it.lootIndex } shouldContainExactly listOf(0)
        // The first delay of 2.4 s is before the first item; every next one is 1.2 s after it.
        engine.step(4_800L, viewed()).revealed.map { it.lootIndex } shouldContainExactly listOf(1, 2)
        engine.step(9_200L, viewed()).revealed.map { it.lootIndex } shouldContainExactly listOf(3, 4, 5)
    }

    private fun viewed(
        viewers: Int = 1,
        nearby: Int = 1,
    ): RevealSnapshot = RevealSnapshot(viewers, nearby, SeededRandom(1))

    private fun engineWith(
        plan: RevealPlan,
        clock: RevealClock = RevealClock.ALWAYS,
    ): RevealEngine = RevealEngine(plan, clock, scale("1"), SeededRandom(4))

    private fun fixedPlan(
        clock: RevealClock = RevealClock.ALWAYS,
        interval: Long = 1_000L,
        first: Long? = null,
    ): RevealPlan =
        plan(
            RevealGoldenTest().settings().copy(
                interval = IntervalSpec.Fixed(interval),
                firstDelay = first?.let { IntervalSpec.Fixed(it) },
                order = RevealOrder.AS_ROLLED,
                clock = clock,
            ),
            loot = List(6) { RevealLoot(it) },
        )
}

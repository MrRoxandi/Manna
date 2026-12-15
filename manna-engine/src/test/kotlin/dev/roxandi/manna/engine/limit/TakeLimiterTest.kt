// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.limit

import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.long
import io.kotest.property.checkAll
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

class TakeLimiterTest {
    @Test
    @Tag("R-PROT-05")
    fun `a player takes three items at once and then waits for the bucket`() {
        val limiter = TakeLimiter(TakeLimit(perSecond = 3, minInterval = 0, minReaction = 0))

        val first = List(3) { limiter.take("Steve", 0L, 0L) }
        val fourth = limiter.take("Steve", 0L, 0L)

        first.all { it == TakeDecision.Allow } shouldBe true
        fourth shouldBe TakeDecision.Deny(DenyReason.RATE)
        limiter.total("Steve") shouldBe 3
        // A third of a second brings one token back.
        // A third of a second brings a token back, and the next take of that moment finds the bucket empty again.
        limiter.take("Steve", 334L, 0L) shouldBe TakeDecision.Allow
        limiter.take("Steve", 334L, 0L) shouldBe TakeDecision.Deny(DenyReason.RATE)
    }

    @Test
    @Tag("R-PROT-05")
    fun `min_interval refuses a take sooner than 150 ms after the last one`() {
        val limiter = TakeLimiter(TakeLimit(perSecond = 100, minInterval = 150, minReaction = 0))

        limiter.take("Steve", 1_000L, 0L) shouldBe TakeDecision.Allow
        limiter.take("Steve", 1_149L, 0L) shouldBe TakeDecision.Deny(DenyReason.INTERVAL)
        // A refused take does not move the last one.
        limiter.take("Steve", 1_150L, 0L) shouldBe TakeDecision.Allow
        limiter.total("Steve") shouldBe 2
    }

    @Test
    @Tag("R-PROT-05")
    fun `min_reaction refuses a take sooner than 120 ms after the item appeared`() {
        val limiter = TakeLimiter(TakeLimit(perSecond = 100, minInterval = 0, minReaction = 120))

        limiter.take("Steve", 10_000L, 9_881L) shouldBe TakeDecision.Deny(DenyReason.REACTION)
        limiter.take("Steve", 10_000L, 9_880L) shouldBe TakeDecision.Allow
        limiter.total("Steve") shouldBe 1
    }

    @Test
    @Tag("R-PROT-05")
    fun `per_player stops the fourth take of the draft`() {
        val limiter = TakeLimiter(TakeLimit(perSecond = 100, minInterval = 1_000, minReaction = 0, perPlayer = 4))
        val decisions = (0 until 5).map { index -> limiter.take("Alex", index * 1_000L, 0L) }

        decisions.take(4).all { it == TakeDecision.Allow } shouldBe true
        decisions.last() shouldBe TakeDecision.Deny(DenyReason.PER_PLAYER)
    }

    @Test
    @Tag("R-PROT-05")
    fun `the first check that fails names the reason`() {
        val limiter = TakeLimiter(TakeLimit(perSecond = 1, minInterval = 1_000, minReaction = 1_000, perPlayer = 1))
        limiter.take("Steve", 1_000L, 0L) shouldBe TakeDecision.Allow

        // Everything fails at once: the per-player total comes first.
        limiter.check("Steve", 1_010L, 1_000L) shouldBe TakeDecision.Deny(DenyReason.PER_PLAYER)
        val fast = TakeLimiter(TakeLimit(perSecond = 1, minInterval = 1_000, minReaction = 1_000))
        fast.take("Steve", 1_000L, 0L) shouldBe TakeDecision.Allow
        fast.check("Steve", 1_010L, 1_000L) shouldBe TakeDecision.Deny(DenyReason.RATE)
        val interval = TakeLimiter(TakeLimit(perSecond = 100, minInterval = 1_000, minReaction = 1_000))
        interval.take("Steve", 1_000L, 0L) shouldBe TakeDecision.Allow
        interval.check("Steve", 1_010L, 1_000L) shouldBe TakeDecision.Deny(DenyReason.INTERVAL)
    }

    @Test
    @Tag("R-PROT-05")
    fun `players have their own buckets and totals`() {
        val limiter = TakeLimiter(TakeLimit(perSecond = 1, minInterval = 0, minReaction = 0))

        limiter.take("Steve", 0L, 0L) shouldBe TakeDecision.Allow
        limiter.take("Steve", 0L, 0L) shouldBe TakeDecision.Deny(DenyReason.RATE)
        limiter.take("Alex", 0L, 0L) shouldBe TakeDecision.Allow
        limiter.total("Steve") shouldBe 1
        limiter.total("Alex") shouldBe 1
        limiter.total("Nobody") shouldBe 0
    }

    @Test
    @Tag("R-PROT-05")
    fun `tokens never pass the bucket and record counts a take`() {
        val limiter = TakeLimiter(TakeLimit(perSecond = 3, minInterval = 0, minReaction = 0))

        limiter.tokens("Steve", 0L) shouldBe 3.0
        limiter.record("Steve", 0L)
        limiter.tokens("Steve", 0L) shouldBe 2.0
        limiter.tokens("Steve", 60_000L) shouldBe 3.0
        limiter.total("Steve") shouldBe 1
        limiter.check("Steve", 60_000L, 0L) shouldBe TakeDecision.Allow
    }

    @Test
    @Tag("R-PROT-05")
    fun `no window of a second ever holds more takes than per_second`() =
        kotlinx.coroutines.runBlocking {
            checkAll(Arb.int(1, 10), Arb.long(30L, 400L)) { perSecond, interval ->
                val limiter = TakeLimiter(TakeLimit(perSecond = perSecond, minInterval = 0, minReaction = 0))
                val times = List(200) { index -> index * interval }
                val allowed = times.filter { at -> limiter.take("Steve", at, 0L) == TakeDecision.Allow }

                withClue("per_second $perSecond, every $interval ms: ${allowed.size} takes") {
                    allowed.indices.forEach { index ->
                        val inWindow = allowed.count { it > allowed[index] - 1_000L && it <= allowed[index] }
                        inWindow shouldBeLessThanOrEqual (perSecond + 1)
                        withClue("the second after ${allowed[index]} holds $inWindow takes") {
                            inWindow shouldBeLessThanOrEqual index + 1
                        }
                    }
                }
            }
        }

    @Test
    @Tag("R-PROT-05")
    fun `a period of a thousand over per_second between takes is always enough`() =
        kotlinx.coroutines.runBlocking {
            checkAll(Arb.int(1, 10)) { perSecond ->
                val period = Math.ceil(1_000.0 / perSecond).toLong()
                val limiter = TakeLimiter(TakeLimit(perSecond = perSecond, minInterval = 0, minReaction = 0))
                val results = List(20) { index -> limiter.take("Steve", index * period, 0L) }

                withClue("per_second $perSecond, every $period ms") {
                    results.all { it == TakeDecision.Allow } shouldBe true
                }
            }
        }

    @Test
    @Tag("R-PROT-05")
    fun `the draft limits are three a second, 150 ms apart and 120 ms of reaction`() {
        val limit = TakeLimit()

        limit shouldBe TakeLimit(perSecond = 3, minInterval = 150L, perPlayer = null, minReaction = 120L)
        limit.perSecond shouldBe 3
        limit.perPlayer shouldBe null
    }
}

class AnomalyDetectorTest {
    private val detector = AnomalyDetector()

    private companion object {
        /** Two ticks at 50 ms each (R-TIME-03). */
        const val TWO_TICKS = 100L
    }

    @Test
    @Tag("R-AUD-02")
    @Tag("R-PROT-05")
    fun `S-06 a bot that clicks every two ticks after the last take is refused and flagged`() {
        val limiter = TakeLimiter(TakeLimit(perSecond = 1, minInterval = 0, minReaction = 0))
        var history = PlayerHistory()
        val flags = LinkedHashSet<AnomalyFlag>()
        val reasons = ArrayList<DenyReason>()
        var shown = 10_000L
        var at = 0L

        // Twenty clicks of a bot that clicks the moment the next item appears, two ticks after the last click.
        repeat(20) {
            at = maxOf(at, shown) + TWO_TICKS
            when (val decision = limiter.take("Bot", at, shown)) {
                TakeDecision.Allow -> {
                    history = detector.take(history, TakeEvent(at, at - shown))
                }

                is TakeDecision.Deny -> {
                    reasons += decision.reason
                    history = detector.denied(history)
                }
            }
            flags += history.flags - flags
            shown = at
        }

        // The bucket of three is spent by the first three clicks; ten clicks a second cannot refill it.
        limiter.total("Bot") shouldBe 2
        reasons.size shouldBe 18
        reasons.toSet() shouldBe setOf(DenyReason.RATE)
        flags shouldContainExactly listOf(AnomalyFlag.RATE_LIMITED)
        // The two takes that the bucket allowed were quick, but fewer than `fast_count`.
        history.fastTakes shouldBe 2
        history.denials shouldBe 18
    }

    @Test
    @Tag("R-AUD-02")
    @Tag("R-PROT-05")
    fun `a bot that waits the reaction but clicks the moment a slot is free is flagged fast`() {
        var history = PlayerHistory()
        val flags = LinkedHashSet<AnomalyFlag>()
        var at = 10_000L

        // One click a second, each 150 ms after the item appeared: inside the limits, faster than 180 ms.
        repeat(8) {
            at += 1_000L
            val next = detector.take(history, TakeEvent(at, 150L))
            flags += next.flags - history.flags
            history = next
        }

        // Eight clicks exactly a second apart are also a rhythm, which R-AUD-02 reports on its own.
        flags shouldContainExactly listOf(AnomalyFlag.FAST_REACTION, AnomalyFlag.STEADY_RHYTHM)
        history.fastTakes shouldBe 8
    }

    @Test
    @Tag("R-AUD-02")
    fun `steady_rhythm needs six takes with gaps of almost one size`() {
        var history = PlayerHistory()
        val flags = ArrayList<AnomalyFlag>()
        val takes = (0..5).map { 1_000L + it * 250L }

        for ((index, at) in takes.withIndex()) {
            val before = history.flags
            history = detector.take(history, TakeEvent(at, 300L))
            flags += history.flags - before
            if (index < 4) history.flags.shouldBeEmpty()
        }

        flags shouldContainExactly listOf(AnomalyFlag.STEADY_RHYTHM)
        history.takes shouldHaveSize 6
    }

    @Test
    @Tag("R-AUD-02")
    fun `a rhythm over the threshold is not steady`() {
        // Gaps of 250, 400, 230, 500 and 240 ms are far apart: the standard deviation is about 104 ms.
        var wide = PlayerHistory()
        var at = 1_000L
        for (gap in listOf(0L, 250L, 400L, 230L, 500L, 240L)) {
            at += gap
            wide = detector.take(wide, TakeEvent(at, 300L))
        }
        wide.takes shouldHaveSize 6
        wide.flags shouldBe emptySet()

        // The same fixed gaps under a threshold of 15 ms are a rhythm the default would accept.
        var even = PlayerHistory()
        for (index in 0..5) {
            even = detector.take(even, TakeEvent(1_000L + index * 300L, 300L))
        }
        even.flags shouldBe setOf(AnomalyFlag.STEADY_RHYTHM)

        // Even a threshold of a millisecond finds no rhythm in gaps a person made: these are never the same.
        val strict = AnomalyDetector(AnomalySettings(rhythmMs = 1L))
        var human = PlayerHistory()
        val humanGaps = listOf(0L, 310L, 240L, 360L, 280L, 330L, 260L, 290L, 340L, 250L)
        var moment = 1_000L
        for (gap in humanGaps) {
            moment += gap
            human = strict.take(human, TakeEvent(moment, 300L))
        }
        human.takes shouldHaveSize 10
        human.flags shouldBe emptySet()
    }

    @Test
    @Tag("R-AUD-02")
    fun `five refusals by the limits flag rate_limited`() {
        var history = PlayerHistory()

        repeat(4) {
            history = detector.denied(history)
            history.flags shouldBe emptySet()
        }
        history = detector.denied(history)

        history.flags shouldBe setOf(AnomalyFlag.RATE_LIMITED)
        history.denials shouldBe 5
    }

    @Test
    @Tag("R-AUD-02")
    fun `three fast takes out of many flag fast_reaction`() {
        var history = PlayerHistory()
        history = detector.take(history, TakeEvent(1_000L, 179L))
        history = detector.take(history, TakeEvent(3_000L, 400L))
        history.flags shouldBe emptySet()
        history = detector.take(history, TakeEvent(5_000L, 0L))
        history.flags shouldBe emptySet()
        history = detector.take(history, TakeEvent(9_000L, 180L))
        history.flags shouldBe emptySet()
        history = detector.take(history, TakeEvent(12_000L, 5L))

        history.flags shouldBe setOf(AnomalyFlag.FAST_REACTION)
        history.fastTakes shouldBe 3
    }

    @Test
    @Tag("R-AUD-02")
    fun `a human with a random reaction of 250 to 600 ms is not flagged`() {
        val random = java.util.Random(20_261_211L)
        var history = PlayerHistory()
        var at = 0L
        repeat(200) {
            at += 1_000L + random.nextLong(2_500L)
            history = detector.take(history, TakeEvent(at, 250L + random.nextLong(351L)))
        }

        history.flags shouldBe emptySet()
        history.fastTakes shouldBe 0
    }

    @Test
    @Tag("R-AUD-02")
    fun `flags are counted and new flags are the difference`() {
        var history = PlayerHistory()
        repeat(5) { history = detector.denied(history) }
        detector.flags(history) shouldBe setOf(AnomalyFlag.RATE_LIMITED)
        history = detector.take(history, TakeEvent(1_000L, 1L))

        detector.flags(history) shouldBe setOf(AnomalyFlag.RATE_LIMITED)
        history.denials shouldBe 5
        history.fastTakes shouldBe 1
    }

    @Test
    @Tag("R-AUD-02")
    fun `the thresholds of the draft are refused when empty`() {
        runCatching { AnomalySettings(fastCount = 0) }.isFailure shouldBe true
        runCatching { AnomalySettings(deniedCount = 0) }.isFailure shouldBe true
        runCatching { AnomalySettings(fastMs = -1) }.isFailure shouldBe true
        runCatching { AnomalySettings(rhythmMs = -1) }.isFailure shouldBe true
        runCatching { TakeLimit(perSecond = 0) }.isFailure shouldBe true
        runCatching { TakeLimit(perPlayer = 0) }.isFailure shouldBe true
        runCatching { TakeLimit(minReaction = -1) }.isFailure shouldBe true
    }
}

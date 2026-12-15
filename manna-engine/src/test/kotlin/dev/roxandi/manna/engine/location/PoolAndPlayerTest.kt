// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.location

import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds

class PoolAndPlayerTest {
    @Test
    @Tag("R-LOC-04")
    fun `weighted picks by the weight of each point and random picks any point`() {
        val harness = Harness()
        val points = listOf(point(0, 0, weight = 9), point(500, 0, weight = 1))
        val weighted = List(1_000) { harness.sample(pool(PoolPick.WEIGHTED), pool = points).at().x }
        val share = weighted.count { it == 0 }.toDouble() / weighted.size
        withClue("the first point has weight 9 of 10: $share") { (share in 0.85..0.95).shouldBe(true) }

        val random = List(400) { harness.sample(pool(PoolPick.RANDOM), pool = points).at().x }.toSet()
        random shouldBe setOf(0, 500)
    }

    @Test
    @Tag("R-LOC-04")
    fun `round robin uses the points in turn`() {
        val harness = Harness()
        val points = listOf(point(0, 0), point(500, 0), point(900, 0))

        val picked = List(4) { harness.sample(pool(PoolPick.ROUND_ROBIN), pool = points).at().x }
        picked shouldBe listOf(0, 500, 900, 0)
    }

    @Test
    @Tag("R-LOC-04")
    fun `a used point rests for its cooldown`() {
        val harness = Harness()
        val point = PoolPoint(RecordingTerrain.WORLD, x = 0, y = 80, z = 0, weight = 1, cooldownMillis = 60_000)
        harness.sample(pool(PoolPick.ROUND_ROBIN), pool = listOf(point)) shouldBe
            SamplingOutcome.Found(
                SampledLocation(RecordingTerrain.WORLD, 0, 80, 0, "minecraft:plains"),
            )
        harness.sampler.resting() shouldBe listOf(PoolCooldown(RecordingTerrain.WORLD, 0, 0, 60_000))

        withClue("the only point is resting") {
            harness
                .sample(pool(PoolPick.ROUND_ROBIN), pool = listOf(point))
                .shouldBeInstanceOf<SamplingOutcome.Failed>()
                .report.counters[RejectionReason.POOL_EXHAUSTED] shouldBe 1
        }

        harness.clock.advance(61.seconds)
        harness.sample(pool(PoolPick.ROUND_ROBIN), pool = listOf(point)).shouldBeInstanceOf<SamplingOutcome.Found>()
        harness.sampler.resting() shouldBe listOf(PoolCooldown(RecordingTerrain.WORLD, 0, 0, 121_000))
    }

    @Test
    @Tag("R-LOC-04")
    fun `a stored cooldown keeps a point out until it ends`() {
        val harness = Harness()
        val point = point(0, 0)
        val stored = SamplerState(poolCooldowns = listOf(PoolCooldown(RecordingTerrain.WORLD, 0, 0, 60_000)))

        harness
            .sample(pool(PoolPick.ROUND_ROBIN), state = stored, pool = listOf(point))
            .shouldBeInstanceOf<SamplingOutcome.Failed>()

        harness.clock.advance(60.seconds)
        harness
            .sample(pool(PoolPick.ROUND_ROBIN), state = stored, pool = listOf(point))
            .shouldBeInstanceOf<SamplingOutcome.Found>()
    }

    @Test
    @Tag("R-LOC-04")
    fun `a point that fails a check is out and the next one is tried, without the relief checks`() {
        val harness = Harness()
        harness.terrain.fluidAt(0, 0, "water")
        harness.terrain.heights[0 to 1] = 100
        val points = listOf(point(0, 0), point(0, 1))

        val found =
            harness
                .sample(
                    pool(PoolPick.ROUND_ROBIN),
                    pool = points,
                ).shouldBeInstanceOf<SamplingOutcome.Found>()
        found.location shouldBe SampledLocation(RecordingTerrain.WORLD, 0, 80, 1, "minecraft:plains")
    }

    @Test
    @Tag("R-LOC-04")
    fun `a disabled point or a point of another world is never used`() {
        val harness = Harness()
        harness.terrain.fluidAt(0, 0, "water")
        val points =
            listOf(
                PoolPoint(RecordingTerrain.WORLD, 0, 80, 0, 1, enabled = false),
                PoolPoint("nether", 0, 80, 0, 1),
                point(0, 0),
            )

        val failed =
            harness
                .sample(
                    pool(PoolPick.ROUND_ROBIN),
                    pool = points,
                ).shouldBeInstanceOf<SamplingOutcome.Failed>()
        failed.report.counters[RejectionReason.BLOCK] shouldBe 1
        failed.report.counters[RejectionReason.POOL_EXHAUSTED] shouldBe 1
        failed.report.counters.total shouldBe 2
    }

    @Test
    @Tag("R-LOC-04")
    fun `a pool without weights draws at random`() {
        val harness = Harness()
        val points = listOf(point(0, 0, weight = 0), point(500, 0, weight = 0))

        val picked = List(50) { harness.sample(pool(PoolPick.WEIGHTED), pool = points).at().x }.toSet()
        picked shouldBe setOf(0, 500)
    }

    @Test
    @Tag("R-LOC-05")
    fun `near player draws inside the ring around the chosen player`() {
        val harness = Harness()
        harness.terrain.players += PlayerPosition("alex", Position(RecordingTerrain.WORLD, 1_000, null, 2_000))
        val rules =
            SamplerRequest(
                name = "near",
                provider = LocationProvider.NEAR_PLAYER,
                worlds = listOf(RecordingTerrain.WORLD),
                select = PlayerSelect.MOST_PLAYERS_AROUND,
                ring = Range(200, 600),
            )

        val found = harness.sample(rules).shouldBeInstanceOf<SamplingOutcome.Found>()
        val distance = Math.hypot((found.location.x - 1_000).toDouble(), (found.location.z - 2_000).toDouble())
        (distance in 200.0..601.0).shouldBe(true)
    }

    @Test
    @Tag("R-LOC-05")
    fun `select picks the player with the most players around or the fewest recent drops`() {
        val harness = Harness()
        harness.terrain.players +=
            listOf(
                PlayerPosition(
                    "alex",
                    Position(RecordingTerrain.WORLD, 10_000, null, 10_000),
                    playersAround = 1,
                    recentDrops = 4,
                ),
                PlayerPosition(
                    "steve",
                    Position(RecordingTerrain.WORLD, -10_000, null, -10_000),
                    playersAround = 7,
                    recentDrops = 0,
                ),
            )

        harness.sample(near(PlayerSelect.MOST_PLAYERS_AROUND))
        withClue("steve has the most players around") {
            harness.drawn
                .toSet()
                .all { (x, z) -> Math.hypot(x + 10_000.0, z + 10_000.0) < 700 }
                .shouldBe(true)
        }

        harness.reset()
        harness.sample(near(PlayerSelect.FEWEST_RECENT_DROPS))
        withClue("steve has the fewest recent drops") {
            harness.drawn
                .toSet()
                .all { (x, z) -> Math.hypot(x + 10_000.0, z + 10_000.0) < 700 }
                .shouldBe(true)
        }
    }

    @Test
    @Tag("R-LOC-05")
    fun `random select centers on the caller when there is one`() {
        val harness = Harness()
        harness.terrain.players += PlayerPosition("alex", Position(RecordingTerrain.WORLD, 10_000, null, 10_000))
        val caller = Position(RecordingTerrain.WORLD, -5_000, 90, -5_000)

        harness.sample(near(PlayerSelect.RANDOM), caller = caller).shouldBeInstanceOf<SamplingOutcome.Found>()
        harness.drawn.toSet().all { (x, z) -> Math.hypot(x + 5_000.0, z + 5_000.0) < 700 } shouldBe true
    }

    @Test
    @Tag("R-LOC-05")
    fun `a player of another world of the filter is drawn at random`() {
        val harness = Harness()
        harness.terrain.players +=
            listOf(
                PlayerPosition("alex", Position(RecordingTerrain.WORLD, 10_000, null, 0)),
                PlayerPosition("steve", Position(RecordingTerrain.WORLD, -10_000, null, 0)),
            )

        harness.sample(near(PlayerSelect.RANDOM)).shouldBeInstanceOf<SamplingOutcome.Found>()
        val aroundAlex = harness.drawn.all { (x, z) -> Math.hypot(x - 10_000.0, z.toDouble()) < 700 }
        val aroundSteve = harness.drawn.all { (x, z) -> Math.hypot(x + 10_000.0, z.toDouble()) < 700 }
        (aroundAlex || aroundSteve).shouldBe(true)
    }

    @Test
    @Tag("R-LOC-05")
    fun `without a player near player fails with its own reason`() {
        val harness = Harness()

        val failed =
            harness
                .sample(
                    near(PlayerSelect.RANDOM),
                    caller = null,
                ).shouldBeInstanceOf<SamplingOutcome.Failed>()
        failed.report.counters[RejectionReason.NO_PLAYER] shouldBe 1
        failed.report.reasons shouldBe "no_player 1"
    }

    @Test
    @Tag("R-LOC-05")
    fun `a compiled permission and the worlds of the provider reach the world query`() {
        val harness = Harness()
        harness.terrain.players +=
            PlayerPosition("alex", Position(RecordingTerrain.WORLD, 10_000, null, 0), setOf("manna.flare"))
        val definition =
            compiled(provider = "near_player").copy(permission = "manna.flare", worlds = listOf("world", "wilds"))

        withClue("the request carries the permission of the definition") {
            samplerRequestOf(definition).permission shouldBe "manna.flare"
        }
        harness.sample(samplerRequestOf(definition)).shouldBeInstanceOf<SamplingOutcome.Found>()
        harness.terrain.nearQueries shouldBe listOf("manna.flare" to listOf("world", "wilds"))
    }

    @Test
    @Tag("R-LOC-05")
    fun `only the players of a world of the provider are centered on`() {
        val harness = Harness()
        harness.terrain.players += PlayerPosition("alex", Position("nether", 10_000, null, 0))
        harness.terrain.players += PlayerPosition("steve", Position(RecordingTerrain.WORLD, -10_000, null, 0))
        val rules = near(PlayerSelect.RANDOM).copy(worlds = listOf(RecordingTerrain.WORLD))

        repeat(10) {
            harness.sample(rules).shouldBeInstanceOf<SamplingOutcome.Found>()
            val (x, z) = harness.drawn.first()
            withClue("the search centered on $x, $z, not on the player of the nether") {
                (Math.hypot(x + 10_000.0, z.toDouble()) < 700.0).shouldBe(true)
            }
        }
    }

    @Test
    @Tag("R-LOC-05")
    fun `a player without the permission is not offered`() {
        val harness = Harness()
        harness.terrain.players +=
            PlayerPosition("alex", Position(RecordingTerrain.WORLD, 10_000, null, 0), setOf("other.perm"))
        val rules = near(PlayerSelect.RANDOM).copy(permission = "manna.flare")

        harness
            .sample(rules)
            .shouldBeInstanceOf<SamplingOutcome.Failed>()
            .report
            .counters[RejectionReason.NO_PLAYER] shouldBe 1
    }

    @Test
    @Tag("R-LOC-05")
    fun `the select modes compile from the document`() {
        PlayerSelect.of("most_players_around") shouldBe PlayerSelect.MOST_PLAYERS_AROUND
        PlayerSelect.of("fewest_recent_drops") shouldBe PlayerSelect.FEWEST_RECENT_DROPS
    }

    @Test
    @Tag("R-LOC-06")
    fun `caller without an offset is the caller column`() {
        val harness = Harness()
        val caller = Position(RecordingTerrain.WORLD, 3, 120, -4)
        val rules = callerAt(offset = Range(0, 0))

        harness.sample(rules, caller = caller) shouldBe
            SamplingOutcome.Found(
                SampledLocation(RecordingTerrain.WORLD, 3, 65, -4, "minecraft:plains"),
            )
    }

    @Test
    @Tag("R-LOC-06")
    fun `caller with an offset stays inside the offset range`() {
        val harness = Harness()
        val caller = Position(RecordingTerrain.WORLD, 3, 120, -4)
        repeat(20) {
            harness.sample(callerAt(offset = Range(5, 40)), caller = caller)
            val (x, z) = harness.drawn.first()
            val distance = Math.hypot((x - 3).toDouble(), (z + 4).toDouble())
            (distance in 0.0..41.0).shouldBe(true)
        }
    }

    @Test
    @Tag("R-LOC-06")
    fun `caller without a position fails and the flare is not spent`() {
        val harness = Harness()

        val failed = harness.sample(callerAt(offset = Range(0, 0))).shouldBeInstanceOf<SamplingOutcome.Failed>()
        failed.report.counters[RejectionReason.NO_CALLER] shouldBe 1
        harness.terrain.asked shouldBe emptyList()
    }

    private fun point(
        x: Int,
        z: Int,
        weight: Int = 1,
    ): PoolPoint = PoolPoint(RecordingTerrain.WORLD, x, y = 80, z, weight)

    private fun pool(pick: PoolPick): SamplerRequest =
        SamplerRequest(
            name = "points",
            provider = LocationProvider.POOL,
            worlds = listOf(RecordingTerrain.WORLD),
            pick = pick,
        )

    private fun near(select: PlayerSelect): SamplerRequest =
        SamplerRequest(
            name = "near",
            provider = LocationProvider.NEAR_PLAYER,
            worlds = listOf(RecordingTerrain.WORLD),
            select = select,
        )

    private fun callerAt(offset: Range): SamplerRequest =
        SamplerRequest(
            name = "here",
            provider = LocationProvider.CALLER,
            worlds = listOf(RecordingTerrain.WORLD),
            offset = offset,
        )

    private fun SamplingOutcome.at(): SampledLocation = shouldBeInstanceOf<SamplingOutcome.Found>().location
}

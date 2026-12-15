// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.location

import dev.roxandi.quill.core.value.QRange
import dev.roxandi.quill.testkit.SeededRandom
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.util.concurrent.CompletableFuture

/** The narrow branches of the location package: refusals of the rules, failed queries and provider tails. */
class LocationEdgeTest {
    @Test
    @Tag("R-LOC-01")
    fun `the rules refuse a provider without a world or with no attempts`() {
        runCatching { SamplerRequest("wilds", LocationProvider.RANDOM_AREA, emptyList()) }.isFailure shouldBe true
        runCatching { rules(attempts = 0) }.isFailure shouldBe true
    }

    @Test
    @Tag("R-LOC-01")
    fun `an empty range is refused`() {
        runCatching { Range(5, 1) }.isFailure shouldBe true
    }

    @Test
    @Tag("R-LOC-01")
    fun `a pool or select key that names no mode takes the default`() {
        PoolPick.of("round_robin") shouldBe PoolPick.ROUND_ROBIN
        PoolPick.of("unknown") shouldBe PoolPick.WEIGHTED
        PlayerSelect.of("most_players_around") shouldBe PlayerSelect.MOST_PLAYERS_AROUND
        PlayerSelect.of("fewest_recent_drops") shouldBe PlayerSelect.FEWEST_RECENT_DROPS
        PlayerSelect.of("unknown") shouldBe PlayerSelect.RANDOM
    }

    @Test
    @Tag("R-LOC-01")
    fun `a compiled rectangle a reversed ring and the flags of the document become the rules`() {
        val rectangle = compiled(radius = 0).copy(minX = 10, minZ = 20, maxX = 30, maxZ = 40)
        samplerRequestOf(rectangle).area shouldBe AreaShape.Rectangle(10, 20, 30, 40)

        val rings =
            samplerRequestOf(
                compiled().copy(ring = QRange(600.0, 200.0), requireSky = null, biomes = listOf("minecraft:desert")),
            )
        rings.ring shouldBe Range(200, 600)
        rings.requireSky shouldBe true
        rings.biomes shouldBe setOf("minecraft:desert")

        samplerRequestOf(compiled(attempts = 0)).attempts shouldBe 1
        samplerRequestOf(compiled(id = null)).name shouldBe "random_area"
    }

    @Test
    @Tag("R-LOC-02")
    fun `a column at or above the sky height passes without a block query`() {
        val harness = Harness()
        harness.terrain.sky = 65

        harness.sample(harness.area(radius = 0, change = { copy(attempts = 1) })) shouldBe
            SamplingOutcome.Found(SampledLocation(RecordingTerrain.WORLD, 0, 65, 0, "minecraft:plains"))
        harness.terrain.asked.contains("block") shouldBe false
    }

    @Test
    @Tag("R-LOC-02")
    fun `a corner whose chunk did not load takes the height of the candidate`() {
        val harness = Harness()
        (0 to 0).neighbours().forEach { (x, z) -> harness.terrain.heights[x to z] = 64 }

        harness
            .sample(harness.area(radius = 0, change = { copy(attempts = 1) }))
            .shouldBeInstanceOf<SamplingOutcome.Found>()
    }

    @Test
    @Tag("R-LOC-02")
    fun `a relief above flat is rejected when a corner rises`() {
        val harness = Harness()
        harness.terrain.heights[1 to 0] = 100

        harness
            .sample(harness.area(radius = 0, change = { copy(attempts = 1) }))
            .shouldBeInstanceOf<SamplingOutcome.Failed>()
            .report.counters[RejectionReason.FLAT] shouldBe 1
    }

    @Test
    @Tag("R-LOC-02")
    fun `a candidate that fails several checks reports the first one in the order of the document`() {
        val harness = Harness()
        harness.terrain.fluidAt(0, 0, "water")
        harness.terrain.playersAround = { _, _ -> 5 }
        val rules =
            harness.area(
                radius = 0,
                change = {
                    copy(
                        attempts = 1,
                        playersMin = 4,
                        biomesExclude = setOf("minecraft:plains"),
                        avoidClaims = false,
                    )
                },
            )

        withClue("the players_min check comes before the chunk, the biome and the block of the column") {
            harness
                .sample(rules)
                .shouldBeInstanceOf<SamplingOutcome.Failed>()
                .report
                .reasons shouldBe "players 1"
        }
    }

    @Test
    @Tag("R-LOC-02")
    fun `the separation is reported before any check of the column`() {
        val harness = Harness()
        harness.terrain.fluidAt(0, 0, "water")
        val rules = harness.area(radius = 0, change = { copy(attempts = 1) })

        withClue("an active drop close by is rejected before the chunk loads") {
            harness
                .sample(rules, state = SamplerState(activeDrops = listOf(ActiveDrop(RecordingTerrain.WORLD, 0, 0))))
                .shouldBeInstanceOf<SamplingOutcome.Failed>()
                .report
                .reasons shouldBe "separation 1"
        }
    }

    @Test
    @Tag("R-LOC-02")
    fun `the biome is reported before the block and the relief`() {
        val harness = Harness()
        harness.terrain.fluidAt(0, 0, "water")
        harness.terrain.heights[1 to 0] = 100
        val rules = harness.area(radius = 0, change = { copy(attempts = 1, biomesExclude = setOf("minecraft:plains")) })

        withClue("the biome comes before the relief and the block of the column") {
            harness
                .sample(rules)
                .shouldBeInstanceOf<SamplingOutcome.Failed>()
                .report
                .reasons shouldBe "biome 1"
        }
    }

    @Test
    @Tag("R-LOC-02")
    fun `a query that fails is a lost chunk and never a rule of the column`() {
        listOf("world", "border", "spawn", "players", "block", "claim").forEach { query ->
            val harness = Harness()
            harness.terrain.failures += query
            val rules = harness.area(radius = 0, change = { copy(attempts = 1, playersMin = 4) })

            withClue("the $query query failed") {
                harness
                    .sample(rules)
                    .shouldBeInstanceOf<SamplingOutcome.Failed>()
                    .report
                    .counters[RejectionReason.CHUNK] shouldBe 1
            }
        }
    }

    @Test
    @Tag("R-LOC-03")
    fun `a rectangle draws inside its corners`() {
        val harness = Harness()
        harness.terrain.height = null
        val rules = harness.area(change = { copy(attempts = 1, area = AreaShape.Rectangle(10, 20, 30, 40)) })

        repeat(20) { harness.sample(rules) }
        harness.drawn.size shouldBe 20
        harness.drawn.all { (x, z) -> x in 10..30 && z in 20..40 } shouldBe true
    }

    @Test
    @Tag("R-LOC-03")
    fun `a report without a rejected candidate has no reasons`() {
        val report = FailureReport.of("wilds", 0, RejectionCounters())

        report.reasons shouldBe ""
        report.message shouldBe "provider wilds found no point in 0 attempts"
    }

    @Test
    @Tag("R-LOC-04")
    fun `a weighted or random pool whose points are unusable fails as exhausted`() {
        val points =
            listOf(
                PoolPoint("nether", 0, 80, 0, 1),
                PoolPoint(RecordingTerrain.WORLD, 0, 80, 0, 1, enabled = false),
            )
        listOf(PoolPick.WEIGHTED, PoolPick.RANDOM).forEach { pick ->
            val harness = Harness()

            harness
                .sample(
                    SamplerRequest("points", LocationProvider.POOL, listOf(RecordingTerrain.WORLD), pick = pick),
                    pool = points,
                ).shouldBeInstanceOf<SamplingOutcome.Failed>()
                .report.counters[RejectionReason.POOL_EXHAUSTED] shouldBe 1
        }
    }

    @Test
    @Tag("R-LOC-04")
    fun `a cooldown that has not ended keeps the used point at rest`() {
        val harness = Harness()
        val point = PoolPoint(RecordingTerrain.WORLD, x = 0, y = 80, z = 0, weight = 1, cooldownMillis = 60_000)
        val rules = SamplerRequest("points", LocationProvider.POOL, listOf(RecordingTerrain.WORLD))

        harness.sample(rules, pool = listOf(point)).shouldBeInstanceOf<SamplingOutcome.Found>()
        harness.sampler.resting() shouldBe listOf(PoolCooldown(RecordingTerrain.WORLD, 0, 0, 60_000))
        harness
            .sample(rules, pool = listOf(point))
            .shouldBeInstanceOf<SamplingOutcome.Failed>()
            .report.counters[RejectionReason.POOL_EXHAUSTED] shouldBe 1
    }

    @Test
    @Tag("R-LOC-05")
    fun `a world without players fails near player`() {
        val harness = Harness()
        val context = SamplerContext(RecordingTerrain.WORLD)
        val rules = SamplerRequest("near", LocationProvider.NEAR_PLAYER, listOf(RecordingTerrain.WORLD))

        harness.sampler
            .sample(rules, context)
            .join()
            .shouldBeInstanceOf<SamplingOutcome.Failed>()
            .report.counters[RejectionReason.NO_PLAYER] shouldBe 1
    }

    @Test
    @Tag("R-LOC-05")
    fun `a players query of near player that fails is a lost query, not an empty world`() {
        val harness = Harness()
        val context = SamplerContext(RecordingTerrain.WORLD)
        val rules =
            SamplerRequest(
                "near",
                LocationProvider.NEAR_PLAYER,
                listOf(RecordingTerrain.WORLD),
                select = PlayerSelect.FEWEST_RECENT_DROPS,
            )
        val sampler = LocationSampler(FailingPlayers(harness.terrain), harness.clock, SeededRandom(Harness.SEED))

        sampler
            .sample(rules, context)
            .join()
            .let { it as? SamplingOutcome.Failed }
            ?.report
            ?.counters
            ?.get(RejectionReason.CHUNK) shouldBe 1
    }

    @Test
    @Tag("R-LOC-05")
    fun `select draws among the players that share the best value`() {
        val harness = Harness()
        harness.terrain.players +=
            listOf(
                PlayerPosition("alex", Position(RecordingTerrain.WORLD, 10_000, null, 0), playersAround = 0),
                PlayerPosition("steve", Position(RecordingTerrain.WORLD, -10_000, null, 0), playersAround = 0),
                PlayerPosition("gina", Position(RecordingTerrain.WORLD, 0, null, 10_000), playersAround = 3),
            )
        val rules =
            SamplerRequest(
                "near",
                LocationProvider.NEAR_PLAYER,
                listOf(RecordingTerrain.WORLD),
                select = PlayerSelect.MOST_PLAYERS_AROUND,
            )

        List(20) { harness.sample(rules) }.forEach {
            ((it as SamplingOutcome.Found).location.z > 9_000) shouldBe true
        }
    }

    private fun Pair<Int, Int>.neighbours(): List<Pair<Int, Int>> =
        (-1..1).flatMap { dx -> (-1..1).map { dz -> (first + dx) to (second + dz) } }

    private fun rules(attempts: Int): SamplerRequest =
        SamplerRequest(
            "wilds",
            LocationProvider.RANDOM_AREA,
            listOf(RecordingTerrain.WORLD),
            attempts = attempts,
        )

    private class FailingPlayers(
        private val view: TerrainView,
    ) : TerrainView by view {
        override fun playersNear(
            world: String,
            permission: String?,
            worlds: List<String>,
        ): CompletableFuture<List<PlayerPosition>> = CompletableFuture.failedFuture(IllegalStateException("no players"))
    }
}

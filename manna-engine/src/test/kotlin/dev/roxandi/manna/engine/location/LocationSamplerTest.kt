// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.location

import dev.roxandi.manna.engine.domain.LocationDef
import dev.roxandi.quill.core.value.QRange
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

class LocationSamplerTest {
    @Test
    @Tag("R-LOC-01")
    fun `every provider of the document has a sampler and an unknown one is refused`() {
        LocationProvider.of("random_area") shouldBe LocationProvider.RANDOM_AREA
        LocationProvider.of("pool") shouldBe LocationProvider.POOL
        LocationProvider.of("near_player") shouldBe LocationProvider.NEAR_PLAYER
        LocationProvider.of("caller") shouldBe LocationProvider.CALLER
        LocationProvider.of("region") shouldBe null
        LocationProvider.of("pregenerated") shouldBe null
    }

    @Test
    @Tag("R-LOC-01")
    fun `a compiled provider becomes the rules of the sampler`() {
        val request = samplerRequestOf(compiled())
        request.name shouldBe "wilds"
        request.provider shouldBe LocationProvider.RANDOM_AREA
        request.attempts shouldBe 30
        request.area shouldBe AreaShape.Circle(100, -50, 2000)
        request.separation shouldBe 200
        request.flat shouldBe 2
        request.requireSky shouldBe true
        request.avoid shouldBe SamplerRequest.DEFAULT_AVOID
        request.ring shouldBe Range(200, 600)
        request.offset shouldBe Range(0, 0)
    }

    @Test
    @Tag("R-LOC-01")
    fun `a provider this version does not sample cannot become rules`() {
        runCatching { samplerRequestOf(compiled(provider = "region")) }.isFailure shouldBe true
    }

    @Test
    @Tag("R-LOC-02")
    fun `a candidate on open ground passes every check and stands one block above the surface`() {
        val harness = Harness()
        val outcome = harness.sample(harness.area())

        val found = outcome.shouldBeInstanceOf<SamplingOutcome.Found>()
        found.location.y shouldBe 65
        found.location.biome shouldBe "minecraft:plains"
        found.location.world shouldBe RecordingTerrain.WORLD
    }

    @Test
    @Tag("R-LOC-02")
    fun `water lava and leaves under the crate are rejected`() {
        listOf("water", "lava", "powder_snow", "#minecraft:leaves").forEach { block ->
            val harness = Harness()
            harness.terrain.fluidAt(0, 0, block)
            val rules = harness.area(radius = 0, change = { copy(attempts = 1) })

            val failed = harness.sample(rules).shouldBeInstanceOf<SamplingOutcome.Failed>()
            withClue(block) { failed.report.counters[RejectionReason.BLOCK] shouldBe 1 }
        }
    }

    @Test
    @Tag("R-LOC-02")
    fun `relief above flat is rejected and a flat ground passes`() {
        val steep = Harness()
        steep.terrain.heights[1 to 1] = 67
        val rules = steep.area(radius = 0, change = { copy(attempts = 1) })

        withClue("a corner three blocks higher makes a relief of three") {
            steep
                .sample(
                    rules,
                ).shouldBeInstanceOf<SamplingOutcome.Failed>()
                .report.counters[RejectionReason.FLAT] shouldBe
                1
        }
        Harness().sample(rules).shouldBeInstanceOf<SamplingOutcome.Found>()
    }

    @Test
    @Tag("R-LOC-02")
    fun `a candidate closer to an active drop than separation is rejected`() {
        val harness = Harness()
        val active = listOf(ActiveDrop(RecordingTerrain.WORLD, 50, 0))
        val rules = harness.area(radius = 0, change = { copy(attempts = 1) })

        val failed =
            harness
                .sample(
                    rules,
                    state = SamplerState(activeDrops = active),
                ).shouldBeInstanceOf<SamplingOutcome.Failed>()
        failed.report.counters[RejectionReason.SEPARATION] shouldBe 1

        val far = harness.sample(rules, state = SamplerState(activeDrops = listOf(active.first().copy(x = 1_000))))
        far.shouldBeInstanceOf<SamplingOutcome.Found>()
    }

    @Test
    @Tag("R-LOC-02")
    fun `a world that is not loaded is rejected and no other check runs`() {
        val harness = Harness()
        val rules = harness.area(radius = 0, change = { copy(attempts = 5, worlds = listOf("nether")) })

        val failed =
            harness.sampler
                .sample(rules, SamplerContext("nether"))
                .join()
                .shouldBeInstanceOf<SamplingOutcome.Failed>()
        failed.report.counters[RejectionReason.WORLD] shouldBe 5
        harness.terrain.asked.count { it != "world" } shouldBe 0
    }

    @Test
    @Tag("R-LOC-02")
    fun `a column outside the border is rejected`() {
        val harness = Harness()
        harness.terrain.border = 10.0
        val rules = harness.area(radius = 0, change = { copy(attempts = 1, area = AreaShape.Circle(100, 100, 0)) })

        harness
            .sample(
                rules,
            ).shouldBeInstanceOf<SamplingOutcome.Failed>()
            .report.counters[RejectionReason.BORDER] shouldBe
            1
    }

    @Test
    @Tag("R-LOC-02")
    fun `a column closer to the spawn than min_from_spawn is rejected`() {
        val harness = Harness()
        val rules = harness.area(radius = 0, change = { copy(attempts = 1, minFromSpawn = 500) })

        harness
            .sample(
                rules,
            ).shouldBeInstanceOf<SamplingOutcome.Failed>()
            .report.counters[RejectionReason.SPAWN] shouldBe
            1
    }

    @Test
    @Tag("R-LOC-02")
    fun `a biome outside the list or inside the exclusion is rejected`() {
        val harness = Harness()
        val excluded = harness.area(radius = 0, change = { copy(attempts = 1, biomes = setOf("minecraft:desert")) })
        harness
            .sample(
                excluded,
            ).shouldBeInstanceOf<SamplingOutcome.Failed>()
            .report.counters[RejectionReason.BIOME] shouldBe
            1

        harness.terrain.biome = "#minecraft:is_forest"
        val forbidden =
            harness.area(
                radius = 0,
                change = { copy(attempts = 1, biomesExclude = setOf("#minecraft:is_forest")) },
            )
        harness
            .sample(
                forbidden,
            ).shouldBeInstanceOf<SamplingOutcome.Failed>()
            .report.counters[RejectionReason.BIOME] shouldBe
            1
    }

    @Test
    @Tag("R-LOC-02")
    fun `players closer than players_min reject the column`() {
        val harness = Harness()
        harness.terrain.playersAround = { _, _ -> 1 }
        val rules = harness.area(radius = 0, change = { copy(attempts = 1, playersMin = 64) })

        harness
            .sample(
                rules,
            ).shouldBeInstanceOf<SamplingOutcome.Failed>()
            .report.counters[RejectionReason.PLAYERS] shouldBe
            1
    }

    @Test
    @Tag("R-LOC-02")
    fun `a claim rejects the column unless the provider ignores claims`() {
        val harness = Harness()
        harness.terrain.claims += 0 to 0
        val rules = harness.area(radius = 0, change = { copy(attempts = 1) })
        harness
            .sample(
                rules,
            ).shouldBeInstanceOf<SamplingOutcome.Failed>()
            .report.counters[RejectionReason.CLAIM] shouldBe
            1

        harness.sample(rules.copy(avoidClaims = false)).shouldBeInstanceOf<SamplingOutcome.Found>()
    }

    @Test
    @Tag("R-LOC-02")
    fun `a roof above the surface at the sky height rejects the column when the sky is required`() {
        val harness = Harness()
        harness.terrain.sky = 70
        harness.terrain.blocks[Triple(0, 69, 0)] = "minecraft:stone"
        val rules = harness.area(radius = 0, change = { copy(attempts = 1) })

        harness
            .sample(rules)
            .shouldBeInstanceOf<SamplingOutcome.Failed>()
            .report.counters[RejectionReason.SKY] shouldBe
            1
        harness.sample(rules.copy(requireSky = false)).shouldBeInstanceOf<SamplingOutcome.Found>()
    }

    @Test
    @Tag("R-LOC-02")
    @Tag("R-LOC-07")
    fun `a column whose chunk does not load is counted as a chunk rejection`() {
        val harness = Harness()
        harness.terrain.height = null
        val rules = harness.area(radius = 500, change = { copy(attempts = 1) })
        harness.sample(rules) shouldBe
            SamplingOutcome.Failed(1, FailureReport.of("wilds", 1, RejectionCounters().plus(RejectionReason.CHUNK)))
    }

    @Test
    @Tag("R-LOC-03")
    fun `after thirty attempts the report counts every reason in the order of the checks`() {
        val harness = Harness()
        harness.terrain.border = 500.0
        val rules = harness.area(radius = 2_000, change = { copy(attempts = 30, requireSky = false) })

        val failed = harness.sample(rules).shouldBeInstanceOf<SamplingOutcome.Failed>()
        failed.attempts shouldBe 30
        failed.report.code shouldBe "MN-LOC-001"
        failed.report.counters.total shouldBe 30
        failed.report.counters[RejectionReason.BORDER] shouldBe 30
        failed.report.message shouldBe "provider wilds found no point in 30 attempts: border 30"
    }

    @Test
    @Tag("R-LOC-03")
    fun `the counters name each reason that rejected a candidate`() {
        val counters =
            RejectionCounters()
                .plus(RejectionReason.FLAT)
                .plus(RejectionReason.CHUNK)
                .plus(RejectionReason.FLAT)
        val report = FailureReport.of("wilds", 3, counters)

        report.reasons shouldBe "chunk 1, flat 2"
        report.message shouldBe "provider wilds found no point in 3 attempts: chunk 1, flat 2"
    }

    @Test
    @Tag("R-LOC-03")
    fun `a circle draws points uniformly by area`() {
        val harness = Harness()
        val rules = harness.area(radius = RADIUS.toInt(), change = { copy(attempts = 1) })
        val points =
            List(COUNT) {
                harness.reset()
                harness.sample(rules)
                harness.drawn.first()
            }
        val inside = points.count { (x, z) -> Math.hypot(x.toDouble(), z.toDouble()) <= RADIUS }
        inside shouldBe COUNT

        // Uniform by area: each of the equal sectors holds the same share of the points.
        val wedges = (0 until WEDGES).map { 0 }
        val observed = points.groupingBy { (x, z) -> wedge(x, z) }.eachCount()
        val perWedge = COUNT.toDouble() / WEDGES
        val chiSquare =
            (0 until WEDGES).sumOf { wedge ->
                val seen = (observed[wedge] ?: 0).toDouble()
                (seen - perWedge) * (seen - perWedge) / perWedge
            }
        withClue("chi-square $chiSquare over $WEDGES wedges of $COUNT points: $wedges $observed") {
            (chiSquare < CRITICAL).shouldBe(true)
        }

        // Uniform by area: the outer half of the radius holds three quarters of the points.
        val outer = points.count { (x, z) -> Math.hypot(x.toDouble(), z.toDouble()) > RADIUS / 2.0 }
        val share = outer.toDouble() / COUNT
        withClue("the share of the outer half is $share") { (share in 0.72..0.78).shouldBe(true) }
    }

    /** The wedge of [WEDGES] equal sectors that holds the column; the angle is measured from the positive x axis. */
    private fun wedge(
        x: Int,
        z: Int,
    ): Int {
        val angle = Math.atan2(z.toDouble(), x.toDouble()) + Math.PI
        return (angle / (2 * Math.PI / WEDGES)).toInt().coerceIn(0, WEDGES - 1)
    }

    private companion object {
        const val COUNT = 10_000
        const val RADIUS = 1_000.0
        const val WEDGES = 12
        const val CRITICAL = 26.2
    }
}

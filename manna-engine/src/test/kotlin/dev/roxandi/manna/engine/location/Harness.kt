// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.location

import dev.roxandi.quill.testkit.SeededRandom
import dev.roxandi.quill.testkit.VirtualClock
import java.util.concurrent.CompletableFuture

/**
 * A sampler over [terrain] with a fixed seed and a clock that only a test moves, and the columns the sampler drew.
 */
internal class Harness(
    val terrain: RecordingTerrain = RecordingTerrain(),
) {
    init {
        // Every test has its own world: a terrain provider carries the columns it answered, so sharing one would
        // break the deduplication of the sampler.
        terrain.heights[0 to 0] = DEFAULT_HEIGHT
    }

    val clock = VirtualClock()
    val sampler = LocationSampler(terrain, clock, SeededRandom(SEED))

    /** The world of every search; a test that needs another world asks the [sampler] itself. */
    val world: String = RecordingTerrain.WORLD

    /** Every column the sampler asked the terrain for since the last [reset]. */
    val drawn: MutableList<Pair<Int, Int>> = ArrayList()

    /** Samples [request] in the world, with the caller, the state and the pool the test gives. */
    fun sample(
        request: SamplerRequest,
        caller: Position? = null,
        state: SamplerState = SamplerState(),
        pool: List<PoolPoint> = emptyList(),
    ): SamplingOutcome {
        val outcome = start(request, caller, state, pool).join()
        drawn += terrain.surfaces.toList()
        return outcome
    }

    /** Starts the search of [request] without waiting for it, for a world that has not answered yet. */
    fun start(
        request: SamplerRequest,
        caller: Position? = null,
        state: SamplerState = SamplerState(),
        pool: List<PoolPoint> = emptyList(),
    ): CompletableFuture<SamplingOutcome> {
        terrain.surfaces.clear()
        return sampler.sample(request, SamplerContext(world, caller), state, pool)
    }

    /** Forgets the columns drawn so far. */
    fun reset() {
        drawn.clear()
        terrain.surfaces.clear()
    }

    /** The rules of a `random_area` circle of [radius] around the center of the world. */
    fun area(
        radius: Int = 100,
        change: SamplerRequest.() -> SamplerRequest = { this },
    ): SamplerRequest = areaRequest(radius).change()

    private fun areaRequest(radius: Int): SamplerRequest =
        SamplerRequest(
            name = "wilds",
            provider = LocationProvider.RANDOM_AREA,
            worlds = listOf(world),
            area = AreaShape.Circle(0, 0, radius),
        )

    companion object {
        const val SEED: Long = 42L
        const val DEFAULT_HEIGHT: Int = 64
    }
}

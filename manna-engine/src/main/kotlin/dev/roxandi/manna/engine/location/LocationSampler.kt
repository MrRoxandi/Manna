package dev.roxandi.manna.engine.location

import dev.roxandi.quill.core.Clock
import dev.roxandi.quill.core.RandomSource
import java.util.concurrent.CompletableFuture

/**
 * The chooser of points of DSL section 7 (R-LOC-01…07). Every candidate passes the checks of R-LOC-02, cheapest first;
 * each rejection counts under the check that rejected it, so a failed search says why it found nothing
 * ([FailureReport], `MN-LOC-001`).
 *
 * A sampler is bound to one world; a location channel that names several worlds uses one sampler per world. It keeps
 * what outlives a search — the round robin of every pool and the used pool points with their cooldown (R-LOC-04) — and
 * reads players, active drops and stored cooldowns through [terrain] and the arguments of [sample].
 */
public class LocationSampler(
    private val terrain: TerrainView,
    private val clock: Clock,
    private val random: RandomSource,
) {
    private val picker = PointPicker(random)
    private val turns = HashMap<String, Int>()
    private val rest = HashMap<PoolKey, Long>()

    /**
     * Searches a point of [request] in the world of [context]. [state] adds the active drops and the pool cooldowns
     * the store knows; [pool] holds the points of the pool [request] names, if it is one.
     */
    public fun sample(
        request: SamplerRequest,
        context: SamplerContext,
        state: SamplerState = SamplerState(),
        pool: List<PoolPoint> = emptyList(),
    ): CompletableFuture<SamplingOutcome> {
        expire()
        val now = clock.nowMillis
        val check = TerrainCheck(terrain, request, request.avoid.toSet(), state.activeDrops)
        val players = if (request.provider == LocationProvider.NEAR_PLAYER) offered(request, context) else null
        val poolPath = PoolPath(picker, request, now, turns, rest, state.poolCooldowns, pool)
        val sampler = Sampler(check, picker, request, context, poolPath, players)
        return CompletableFuture.completedFuture(sampler.run())
    }

    /** The cooldowns the sampler holds for the pool points it used (R-LOC-04). */
    public fun resting(): List<PoolCooldown> = rest.map { (key, until) -> PoolCooldown(key.world, key.x, key.z, until) }

    private fun offered(
        request: SamplerRequest,
        context: SamplerContext,
    ): List<PlayerPosition>? = terrain.playersNear(context.world, request.permission).guard().join()

    private fun expire() {
        val now = clock.nowMillis
        rest.entries.removeIf { it.value <= now }
    }
}

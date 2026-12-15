// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.location

/**
 * The `pool` provider of R-LOC-04: the points usable right now, the pick of [PointPicker], and what a used point leaves
 * behind — the round robin turn of its pool and its cooldown. A rejected point is out for the rest of the search.
 *
 * The turns and the cooldowns live in the [LocationSampler] and may be reached by two searches at once, so they are
 * asked for by key and never iterated here.
 */
internal class PoolPath(
    private val pick: PointPicker,
    private val request: SamplerRequest,
    private val now: Long,
    private val turns: MutableMap<String, Int>,
    private val rest: MutableMap<PoolKey, Long>,
    private val cooldowns: List<PoolCooldown>,
    private val points: List<PoolPoint>,
) {
    /** The points usable right now: switched on, in an allowed world, not resting (R-LOC-04). */
    fun usable(): List<PoolPoint> {
        val stored =
            cooldowns.filter { it.untilMillis > now }.map { PoolCooldown(it.world, it.x, it.z, it.untilMillis) }
        val resting = (stored + points.mapNotNull { resting(it) }).map { PoolKey(it.world, it.x, it.z) }.toSet()
        return points.filter { point ->
            point.enabled && point.world in request.worlds && PoolKey(point.world, point.x, point.z) !in resting
        }
    }

    private fun resting(point: PoolPoint): PoolCooldown? {
        val until = rest[PoolKey(point.world, point.x, point.z)] ?: return null
        return PoolCooldown(point.world, point.x, point.z, until).takeIf { until > now }
    }

    /** The index of a point of [usable] by `pick` and the point itself. */
    fun pick(usable: List<PoolPoint>): Pair<Int, PoolPoint> =
        when (request.pick) {
            PoolPick.WEIGHTED -> usable.indexOf(pick.weighted(usable)).let { index -> index to usable[index] }
            PoolPick.RANDOM -> pick.between(0, usable.lastIndex).let { index -> index to usable[index] }
            PoolPick.ROUND_ROBIN -> ((turns[request.name] ?: 0) % usable.size).let { index -> index to usable[index] }
        }

    /** The point was used: the round robin moves on and the point rests for its cooldown (R-LOC-04). */
    fun use(point: PoolPoint) {
        turns.compute(request.name) { _, turn -> (turn ?: 0) + 1 }
        if (point.cooldownMillis > 0) rest[PoolKey(point.world, point.x, point.z)] = now + point.cooldownMillis
    }
}

/** The key of a pool point in the cooldowns. */
internal data class PoolKey(
    val world: String,
    val x: Int,
    val z: Int,
)

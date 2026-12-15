// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.location

import dev.roxandi.quill.core.RandomSource
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Draws candidates from a circle, a ring, a rectangle and a pool (R-LOC-03, R-LOC-04, R-LOC-05, R-LOC-06) from one
 * [RandomSource], so a seed fixes the whole search. Every draw is uniform by the area it draws from.
 */
internal class PointPicker(
    private val random: RandomSource,
) {
    /** A column of [area]. */
    fun inArea(area: AreaShape): Rectangle =
        when (area) {
            is AreaShape.Circle -> {
                inRing(area.centerX, area.centerZ, Range(0, maxOf(area.radius, 0)))
            }

            is AreaShape.Rectangle -> {
                Rectangle(between(area.minX, area.maxX), between(area.minZ, area.maxZ))
            }
        }

    /** A column of the ring `min..max` around the center, uniform by the ring area; `0..0` is the center. */
    fun inRing(
        centerX: Int,
        centerZ: Int,
        ring: Range,
    ): Rectangle {
        val angle = random.nextDouble() * FULL_TURN
        val inner = ring.min.toDouble() * ring.min
        val outer = ring.max.toDouble() * ring.max
        val distance = sqrt((inner + random.nextDouble() * (outer - inner)).coerceAtLeast(0.0))
        return Rectangle(centerX + (distance * cos(angle)).toInt(), centerZ + (distance * sin(angle)).toInt())
    }

    /** An integer in `min..max`, both ends included. */
    fun between(
        min: Int,
        max: Int,
    ): Int =
        min +
            random.nextInt(
                (max - min)
                    .toLong()
                    .plus(1)
                    .coerceAtMost(Int.MAX_VALUE.toLong())
                    .toInt(),
            )

    /** A point of a weighted pool (R-LOC-04); a pool without weights draws at random. */
    fun weighted(points: List<PoolPoint>): PoolPoint {
        val weights = points.map { maxOf(it.weight, 0) }
        val total = weights.sum()
        if (total <= 0) {
            return points[between(0, points.lastIndex)]
        }
        var rest = between(0, total - 1)
        val chosen = weights.indexOfFirst { weight -> (rest - weight).also { rest -= weight } < 0 }
        return points[chosen.coerceAtLeast(0)]
    }

    /** A column of the world, before it belongs to any world. */
    data class Rectangle(
        val x: Int,
        val z: Int,
    )

    private companion object {
        val FULL_TURN = 2 * Math.PI
    }
}

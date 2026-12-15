// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.reveal

import dev.roxandi.quill.core.RandomSource
import dev.roxandi.quill.core.value.Distribution

// A normal draw further than this many deviations from its mean would make the plan absurd; it is clamped instead.
private const val MAX_DEVIATIONS = 6.0

/**
 * Draws a delay of an [IntervalSpec] (R-REV-02). A draw is never negative and a range is both ends included, so the
 * same seed always gives the same delay (R-LOOT-01, R-TIME-03).
 */
internal fun sampleInterval(
    spec: IntervalSpec,
    random: RandomSource,
): Long =
    when (spec) {
        is IntervalSpec.Fixed -> {
            spec.millis
        }

        is IntervalSpec.Between -> {
            val from = minOf(spec.from, spec.to)
            val to = maxOf(spec.from, spec.to)
            // One draw for a single value keeps a plan of equal delays from consuming the stream.
            if (to == from) from else from + (random.nextDouble() * (to - from + 1)).toLong().coerceAtMost(to - from)
        }

        is IntervalSpec.Distributed -> {
            sampleDistribution(spec.distribution, random)
        }
    }

private fun sampleDistribution(
    distribution: Distribution,
    random: RandomSource,
): Long =
    when (distribution) {
        is Distribution.Normal -> {
            val deviation = distribution.deviation.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
            val spread = gaussian(random).coerceIn(-MAX_DEVIATIONS, MAX_DEVIATIONS)
            roundPositive(distribution.mean + spread * deviation)
        }

        is Distribution.Uniform -> {
            val from = minOf(distribution.from, distribution.to)
            val to = maxOf(distribution.from, distribution.to)
            if (to == from) roundPositive(from) else roundPositive(from + random.nextDouble() * (to - from))
        }

        is Distribution.Weighted -> {
            val choices = distribution.weights.filterValues { it > 0.0 }
            val total = choices.values.sum()
            var point = random.nextDouble() * total
            val picked =
                choices.entries.firstOrNull { entry ->
                    point -= entry.value
                    point < 0.0
                } ?: choices.entries.last()
            picked.key.toLongOrNull()?.coerceAtLeast(0L) ?: error("a delay is not a whole number of ms: ${picked.key}")
        }
    }

private fun roundPositive(value: Double): Long = if (!value.isFinite()) 0L else Math.round(value).coerceAtLeast(0L)

// Box-Muller; a result is never exactly zero or one, so the logarithm is safe.
private fun gaussian(random: RandomSource): Double {
    val first = 1.0 - random.nextDouble()
    val second = random.nextDouble()
    val magnitude = StrictMath.sqrt(-2.0 * StrictMath.log(first))
    return magnitude * StrictMath.cos(2.0 * StrictMath.PI * second)
}

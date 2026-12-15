// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.location

import dev.roxandi.quill.core.value.QRange

/**
 * The rules of a compiled provider (DSL section 7) as the sampler reads them (R-LOC-01).
 *
 * @throws IllegalArgumentException when the provider is one this version does not sample
 */
public fun samplerRequestOf(definition: dev.roxandi.manna.engine.domain.LocationDef): SamplerRequest {
    val provider =
        LocationProvider.of(definition.provider)
            ?: throw IllegalArgumentException("the provider ${definition.provider} has no sampler")
    return SamplerRequest(
        name = definition.id ?: definition.provider,
        provider = provider,
        worlds = definition.worlds,
        attempts = definition.attempts.coerceAtLeast(1),
        minFromSpawn = definition.minFromSpawn,
        separation = definition.separation,
        playersMin = definition.playersMin,
        biomes = definition.biomes?.toSet(),
        biomesExclude = definition.biomesExclude.toSet(),
        flat = definition.flat,
        avoid = definition.avoid,
        requireSky = definition.requireSky ?: true,
        avoidClaims = definition.avoidClaims,
        area = area(definition),
        pick = PoolPick.of(definition.pick),
        select = PlayerSelect.of(definition.select),
        ring = definition.ring?.let(::range) ?: SamplerRequest.DEFAULT_NEAR_PLAYER_RING,
        permission = definition.permission,
        offset = range(definition.offset),
    )
}

private fun area(definition: dev.roxandi.manna.engine.domain.LocationDef): AreaShape =
    when {
        definition.radius > 0 -> AreaShape.Circle(definition.centerX, definition.centerZ, definition.radius)
        else -> AreaShape.Rectangle(definition.minX, definition.minZ, definition.maxX, definition.maxZ)
    }

private fun range(range: QRange<Double>): Range {
    val low = range.from.toInt()
    val high = range.to.toInt()
    return Range(minOf(low, high), maxOf(low, high))
}

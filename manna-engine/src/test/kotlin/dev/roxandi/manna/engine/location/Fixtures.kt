// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.location

import dev.roxandi.manna.engine.domain.LocationDef
import dev.roxandi.quill.core.value.QRange

/** A compiled `random_area` provider with the defaults of the document, as the content compiler emits it. */
internal fun compiled(
    id: String? = "wilds",
    provider: String = "random_area",
    worlds: List<String> = listOf(RecordingTerrain.WORLD),
    radius: Int = 2000,
    attempts: Int = 30,
): LocationDef =
    LocationDef(
        id = id,
        provider = provider,
        worlds = worlds,
        centerX = 100,
        centerZ = -50,
        radius = radius,
        minX = 0,
        minZ = 0,
        maxX = 0,
        maxZ = 0,
        pool = null,
        pick = "weighted",
        select = "random",
        ring = QRange(200.0, 600.0),
        permission = null,
        offset = QRange(0.0, 0.0),
        region = null,
        buffer = 5,
        source = null,
        attempts = attempts,
        minFromSpawn = 0,
        separation = 200,
        playersMin = 0,
        biomes = null,
        biomesExclude = emptyList(),
        flat = 2,
        avoid = listOf("water", "lava", "powder_snow", "#minecraft:leaves"),
        requireSky = null,
        avoidClaims = true,
    )

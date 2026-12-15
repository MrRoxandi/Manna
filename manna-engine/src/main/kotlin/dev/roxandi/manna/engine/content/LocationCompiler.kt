// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

// Defaults of the DSL are numbers as the document writes them.
@file:Suppress("MagicNumber")

package dev.roxandi.manna.engine.content

import dev.roxandi.manna.engine.domain.LocationDef
import dev.roxandi.quill.core.MapNode
import dev.roxandi.quill.core.RawNode
import dev.roxandi.quill.core.value.QRange

/** Turns the tree of a point provider (DSL section 7) into a [LocationDef]. */
internal class LocationCompiler(
    private val reader: NodeReader,
) {
    /** Compiles [tree]; a reference to another provider is resolved by [resolve]. */
    fun compile(
        id: String?,
        tree: MapNode,
        resolve: (String) -> LocationDef?,
    ): LocationDef {
        val sourceNode = reader.child(tree, "source")
        val source =
            when {
                sourceNode == null -> null
                else -> reference(sourceNode, resolve)
            }
        return LocationDef(
            id = id,
            provider = reader.requiredText(tree["provider"]),
            worlds = reader.list(tree["worlds"]).mapNotNull(reader::text).ifEmpty { listOf("world") },
            centerX = reader.requiredInt(reader.child(tree["center"], "x")),
            centerZ = reader.requiredInt(reader.child(tree["center"], "z")),
            radius = reader.requiredInt(tree["radius"]),
            minX = reader.requiredInt(reader.child(tree["min"], "x")),
            minZ = reader.requiredInt(reader.child(tree["min"], "z")),
            maxX = reader.requiredInt(reader.child(tree["max"], "x")),
            maxZ = reader.requiredInt(reader.child(tree["max"], "z")),
            pool = reader.text(tree["pool"]),
            pick = reader.requiredText(tree["pick"]),
            select = reader.requiredText(tree["select"]),
            ring = reader.requiredRange(tree["ring"]),
            permission = reader.text(tree["permission"]),
            offset = reader.requiredRange(tree["offset"]),
            region = reader.text(tree["region"]),
            buffer = reader.requiredInt(tree["buffer"]),
            source = source,
            attempts = reader.requiredInt(tree["attempts"]),
            minFromSpawn = reader.requiredInt(tree["min_from_spawn"]),
            separation = reader.requiredInt(tree["separation"]),
            playersMin = reader.requiredInt(tree["players_min"]),
            biomes = reader.list(tree["biomes"]).mapNotNull(reader::text).ifEmpty { null },
            biomesExclude = reader.list(tree["biomes_exclude"]).mapNotNull(reader::text),
            flat = reader.requiredInt(tree["flat"]),
            avoid = reader.list(tree["avoid"]).mapNotNull(reader::text),
            requireSky = reader.child(tree, "require_sky")?.let { reader.requiredBool(it) },
            avoidClaims = reader.requiredBool(tree["avoid_claims"]),
        )
    }

    /** The provider of a flare without its own `locations`: `{provider: caller}` (DSL section 17). */
    fun caller(): LocationDef =
        LocationDef(
            id = null,
            provider = "caller",
            worlds = listOf("world"),
            centerX = 0,
            centerZ = 0,
            radius = 2000,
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
            attempts = 30,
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

    private fun reference(
        node: RawNode,
        resolve: (String) -> LocationDef?,
    ): LocationDef? =
        when (val tree = node as? MapNode) {
            null -> reader.text(node)?.let(resolve)
            else -> compile(null, tree, resolve)
        }
}

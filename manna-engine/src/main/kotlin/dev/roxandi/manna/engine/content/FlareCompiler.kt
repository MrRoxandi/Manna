// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

// Defaults of the DSL are numbers as the document writes them.
@file:Suppress("MagicNumber")

package dev.roxandi.manna.engine.content

import dev.roxandi.manna.engine.domain.DropType
import dev.roxandi.manna.engine.domain.FlareDef
import dev.roxandi.manna.engine.domain.LocationDef
import dev.roxandi.quill.core.MapNode
import dev.roxandi.quill.core.value.QDuration

/** Turns a flare (DSL section 17) into a [FlareDef], with its drop and points resolved. */
internal class FlareCompiler(
    private val reader: NodeReader,
    private val drops: Map<String, DropType>,
    private val locations: Map<String, LocationDef>,
    private val locationCompiler: LocationCompiler,
) {
    fun compile(
        id: String,
        tree: MapNode,
    ): FlareDef {
        val locationsNode = tree["locations"]
        val points =
            when (val inline = reader.map(locationsNode)) {
                null -> reader.text(locationsNode)?.let(locations::get) ?: locationCompiler.caller()
                else -> locationCompiler.compile(null, inline) { locations[it] }
            }
        return FlareDef(
            price = reader.requiredNumber(tree["price"]),
            id = id,
            item = reader.requiredId(tree["item"]),
            name = reader.text(tree["name"]),
            lore = reader.list(tree["lore"]).mapNotNull(reader::text),
            drop = drops.getValue(reader.text(tree["drop"], "")),
            locations = points,
            cooldown = reader.requiredDuration(tree["cooldown"]),
            worlds = reader.list(tree["worlds"]).mapNotNull(reader::text).ifEmpty { null },
            conditions = reader.list(tree["conditions"]).mapNotNull(reader::text),
            announce = reader.announce(tree["announce"], QDuration.ofMillis(120_000)),
            tree = tree,
        )
    }
}

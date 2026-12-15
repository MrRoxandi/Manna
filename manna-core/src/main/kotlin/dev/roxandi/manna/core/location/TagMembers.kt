// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.location

import io.papermc.paper.registry.RegistryAccess
import io.papermc.paper.registry.RegistryKey
import io.papermc.paper.registry.tag.TagKey
import net.kyori.adventure.key.Key
import org.bukkit.Keyed

/** The members of a block or biome tag, or null when the server has no such tag. */
internal fun interface TagMembers {
    fun of(
        biome: Boolean,
        tag: String,
    ): Collection<String>?
}

/**
 * The ids of `avoid`, `biomes` and `biomes_exclude` as the terrain names them: with their namespace, and each `#tag`
 * replaced by its members (R-LOC-02).
 */
internal fun terrainIds(
    values: Collection<String>,
    biome: Boolean,
    tags: TagMembers,
): List<String> =
    values.flatMap { value ->
        if (value.startsWith("#")) {
            tags.of(biome, value.removePrefix("#")).orEmpty()
        } else {
            listOf(if (':' in value) value else "minecraft:$value")
        }
    }

internal val SERVER_TAGS =
    TagMembers { biome, tag ->
        runCatching {
            if (biome) members(RegistryKey.BIOME, tag) else members(RegistryKey.BLOCK, tag)
        }.getOrNull()
    }

private fun <T : Keyed> members(
    registry: RegistryKey<T>,
    tag: String,
): List<String> =
    RegistryAccess
        .registryAccess()
        .getRegistry(registry)
        .getTag(TagKey.create(registry, Key.key(tag)))
        .values()
        .map { it.key().asString() }

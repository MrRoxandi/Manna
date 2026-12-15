// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.content

import dev.roxandi.quill.core.ContentSnapshot
import dev.roxandi.quill.core.ContentSource
import dev.roxandi.quill.core.ListNode
import dev.roxandi.quill.core.MapNode
import dev.roxandi.quill.core.RawNode
import dev.roxandi.quill.core.ScalarNode

/** Qualify Manna references once, before both lint and domain compilation. Quill chooses the file (R-CFG-03). */
internal fun resolvePackReferences(
    content: ContentSnapshot,
    source: ContentSource,
): ContentSnapshot {
    if (source.packs.isEmpty()) return content
    return ContentSnapshot(
        content.objects.map { obj ->
            val pack = obj.pack ?: return@map obj
            val refs = PackReferences(source, pack)
            obj.copy(tree = refs.resolve(obj.tree))
        },
    )
}

private class PackReferences(
    private val source: ContentSource,
    private val pack: String,
) {
    fun resolve(tree: MapNode): MapNode =
        tree.copy(
            entries =
                tree.entries.mapValues { (key, entry) ->
                    entry.copy(value = resolve(key, entry.value))
                },
        )

    private fun resolve(
        key: String,
        node: RawNode,
    ): RawNode =
        when {
            key == "pick" && node is MapNode -> {
                val entries = node.entries.values.map { it.copy(key = qualify(MannaCategories.DROPS, it.key)) }
                node.copy(entries = entries.associateBy { it.key.value })
            }

            key in SECTIONS && node is MapNode -> {
                resolve(node)
            }

            key in LISTS && node is ListNode -> {
                node.copy(items = node.items.map { if (it is MapNode) resolve(it) else it })
            }

            node is ScalarNode -> {
                REFERENCES[key]?.let { qualify(it, node) } ?: node
            }

            else -> {
                node
            }
        }

    private fun qualify(
        category: String,
        node: ScalarNode,
    ): ScalarNode = source.find(category, node.value, pack)?.let { node.copy(value = it.id) } ?: node

    private companion object {
        val SECTIONS = setOf("loot", "locations", "source")
        val LISTS = setOf("pools", "guaranteed", "entries")
        val REFERENCES =
            mapOf(
                "drop" to MannaCategories.DROPS,
                "loot" to MannaCategories.LOOT,
                "reveal" to MannaCategories.REVEALS,
                "locations" to MannaCategories.LOCATIONS,
                "source" to MannaCategories.LOCATIONS,
            )
    }
}

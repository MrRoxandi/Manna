// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.content

import dev.roxandi.manna.engine.domain.MannaSnapshot
import dev.roxandi.quill.core.ListNode
import dev.roxandi.quill.core.MapNode
import dev.roxandi.quill.core.RawNode
import dev.roxandi.quill.core.ScalarNode
import dev.roxandi.quill.core.ScalarType

/**
 * A normalized JSON of the compiled trees: the shape without the positions, numbers as numbers, a flow map and a
 * block map written the same way. The golden test of `docs/examples` compares it, so a change of a schema, a default
 * or a merge result is visible in the diff.
 */
public object MannaJson {
    /** The whole snapshot: `config.yml` first, then every category file, by its path. */
    public fun document(snapshot: MannaSnapshot): String {
        val root = LinkedHashMap<String, Any?>()
        snapshot.trees.forEach { (category, objects) ->
            objects.forEach { (id, tree) ->
                root[path(category, id)] = normalize(tree)
            }
        }
        return write(root)
    }

    private fun path(
        category: String,
        id: String,
    ): String = if (category == MannaCategories.CONFIG) id else "$category/$id.yml"

    private fun normalize(node: RawNode): Any? =
        when (node) {
            is ScalarNode -> {
                when (node.type) {
                    ScalarType.NULL -> null
                    ScalarType.BOOL -> node.value.toBooleanStrictOrNull()
                    ScalarType.INT -> node.value.toLongOrNull() ?: node.value
                    ScalarType.FLOAT -> node.value.toDoubleOrNull() ?: node.value
                    ScalarType.STRING -> node.value
                }
            }

            is ListNode -> {
                node.items.map(::normalize)
            }

            is MapNode -> {
                node.entries.mapValuesTo(LinkedHashMap()) { (_, entry) -> normalize(entry.value) }
            }
        }

    private fun write(value: Any?): String = buildString { append(value, "") }.trimEnd() + "\n"

    private fun StringBuilder.append(
        value: Any?,
        indent: String,
    ) {
        when (value) {
            null -> append("null")
            is Map<*, *> -> appendMap(value, indent)
            is List<*> -> appendList(value, indent)
            is String -> append(quoted(value))
            else -> append(value.toString())
        }
    }

    private fun StringBuilder.appendMap(
        map: Map<*, *>,
        indent: String,
    ) {
        if (map.isEmpty()) {
            append("{}")
            return
        }
        val inner = "$indent  "
        append("{\n")
        map.entries.forEachIndexed { index, (key, value) ->
            append(inner).append(quoted(key as String)).append(": ")
            append(value, inner)
            if (index != map.size - 1) append(',')
            append('\n')
        }
        append(indent).append('}')
    }

    private fun StringBuilder.appendList(
        list: List<*>,
        indent: String,
    ) {
        if (list.isEmpty()) {
            append("[]")
            return
        }
        val inner = "$indent  "
        append("[\n")
        list.forEachIndexed { index, value ->
            append(inner)
            append(value, inner)
            if (index != list.size - 1) append(',')
            append('\n')
        }
        append(indent).append(']')
    }

    private fun quoted(text: String): String =
        text.asIterable().joinToString("", "\"", "\"") {
            when {
                it == '"' || it == '\\' -> "\\$it"
                it == '\n' -> "\\n"
                it == '\r' -> "\\r"
                it == '\t' -> "\\t"
                it < ' ' -> "\\u%04x".format(it.code)
                else -> it.toString()
            }
        }
}

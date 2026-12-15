// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.action

import dev.roxandi.manna.engine.machine.DropPhase
import dev.roxandi.quill.core.MapNode
import dev.roxandi.quill.core.ScalarNode
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * The language files of `lang/` (R-NTF-01): a text argument is a key of the file of the player's language, else of
 * `config.yml → language`, else MiniMessage as written. A missing key warns once as `MN-NTF-001` and shows the key.
 */
internal class Lang(
    trees: Map<String, MapNode>,
    private val language: String,
    private val warn: (String) -> Unit,
) {
    private val texts: Map<String, Map<String, String>> = trees.mapValues { (_, tree) -> flatten(tree) }
    private val warned = ConcurrentHashMap.newKeySet<String>()

    fun text(
        value: String,
        locale: Locale? = null,
    ): String {
        val found = locale?.language?.let { texts[it]?.get(value) } ?: texts[language]?.get(value)
        if (found != null) return found
        if (KEY.matches(value) && warned.add(value)) warn("MN-NTF-001: the key $value is not in lang/$language.yml")
        return value
    }

    /** The text of [key] in the server language, or null: for the optional texts that need no warning. */
    fun find(key: String): String? = texts[language]?.get(key)

    fun label(
        phase: DropPhase,
        locale: Locale? = null,
    ): String =
        texts[locale?.language]?.get("phase.${phase.key}.label") ?: texts[language]?.get("phase.${phase.key}.label")
            ?: phase.key

    private fun flatten(
        tree: MapNode,
        prefix: String = "",
    ): Map<String, String> =
        tree.entries
            .flatMap { (key, entry) ->
                when (val value = entry.value) {
                    is ScalarNode -> listOf("$prefix$key" to value.value)
                    is MapNode -> flatten(value, "$prefix$key.").toList()
                    else -> emptyList()
                }
            }.toMap()

    private companion object {
        /** A word with a dot and nothing else, as `manna.announce`: a key, not a text. */
        val KEY = Regex("""[a-z0-9_]+(\.[a-z0-9_]+)+""")
    }
}

// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.runtime

import dev.roxandi.manna.engine.machine.DropPhase
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.MiniMessage

/**
 * The substitutions of a drop in a text that players see (DSL section 12) that need no language file: the hologram and
 * the title of the container. The rest arrives with the in-game notifications (P1-08); an unknown one stays as written.
 */
internal object DropText {
    private val placeholder = Regex("""\{([a-z_.]+)}""")
    private const val SECONDS_PER_MINUTE = 60
    private const val MILLIS_PER_SECOND = 1000

    fun render(
        template: String,
        drop: ActiveDrop,
        now: Long,
        label: (DropPhase) -> String = { it.key },
    ): Component {
        val left = drop.state.deadline?.let { (it - now).coerceAtLeast(0) }
        val values =
            mapOf(
                "drop.id" to drop.id.value,
                "drop.name" to drop.type.name,
                "drop.type" to drop.type.id,
                "drop.tier" to drop.type.tier,
                "phase" to drop.state.phase.key,
                "phase.label" to label(drop.state.phase),
                "phase.left" to (left?.let(::clockText) ?: ""),
            )
        val filled = placeholder.replace(template) { values[it.groupValues[1]] ?: it.value }
        return MiniMessage.miniMessage().deserialize(filled)
    }

    private fun clockText(millis: Long): String {
        val seconds = (millis + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND
        return "%02d:%02d".format(seconds / SECONDS_PER_MINUTE, seconds % SECONDS_PER_MINUTE)
    }
}

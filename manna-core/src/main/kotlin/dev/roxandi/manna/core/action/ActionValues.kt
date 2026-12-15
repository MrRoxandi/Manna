// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.action

import dev.roxandi.manna.core.runtime.ActiveDrop
import dev.roxandi.quill.core.RandomSource
import dev.roxandi.quill.expr.ExprContext

/**
 * The values of one run of a handler (DSL sections 11 and 12): the substitutions of the drop first, then the variables
 * of the event, then the drop context of the conditions.
 */
internal class ActionValues(
    val drop: ActiveDrop,
    val vars: Map<String, Any>,
    private val conditions: ExprContext,
    /** Computed at every read: a bar that stays shows the time left now. */
    private val substitutions: () -> Map<String, Any>,
) : ExprContext {
    override val random: RandomSource get() = conditions.random

    override fun value(
        name: String,
        args: List<Any>,
    ): Any? =
        if (args.isEmpty()) {
            substitutions()[name] ?: vars[name] ?: conditions.value(name, args)
        } else {
            conditions.value(name, args)
        }

    /** The `{…}` of a text from the language file, which Quill has not seen. */
    fun fill(text: String): String =
        PLACEHOLDER.replace(text) {
            value(it.groupValues[1], emptyList())?.toString()
                ?: it.value
        }

    private companion object {
        val PLACEHOLDER = Regex("""(?<!\$)\{([A-Za-z_][A-Za-z0-9_.]*)}""")
    }
}

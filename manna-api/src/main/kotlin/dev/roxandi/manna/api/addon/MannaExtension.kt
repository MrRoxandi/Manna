// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api.addon

import dev.roxandi.manna.api.provider.CarrierType
import dev.roxandi.quill.actions.ActionRegistry
import dev.roxandi.quill.expr.ExprScope

/**
 * The vocabulary an addon adds to the content of Manna: its own condition function, mechanic, targeter or event.
 *
 * An addon adds the extension to the [MannaVocabulary] service while its own plugin loads, before Manna compiles the
 * content. `actions` and `expressions` take part in that compilation; [value] and [run] answer the words at runtime.
 */
public interface MannaExtension {
    /** The carriers this extension adds, by the id that `carrier.type` uses (DSL section 3.1). */
    public val carriers: Map<String, CarrierType> get() = emptyMap()

    /** Adds mechanics, targeters and events that `on:` blocks may call (DSL section 13). */
    public fun actions(registry: ActionRegistry) {}

    /** Declares variables and functions that conditions, weights and substitutions may read (DSL section 10). */
    public fun expressions(scope: ExprScope) {}

    /**
     * The value of the function [name] with the evaluated [args]; null when this extension does not answer it.
     *
     * Called on the thread that evaluates the condition, so it must read only what it is given.
     */
    public fun value(
        name: String,
        args: List<Any>,
    ): Any? = null

    /**
     * Runs the mechanic [name] with its [args] on the [targets] the action names.
     *
     * The arguments are already of the types declared in [actions]. Returns true when this extension handled the
     * mechanic; the runtime has no other handler for it. Called where the action runs, which the host chooses.
     */
    public fun run(
        mechanic: String,
        args: Map<String, Any>,
        targets: List<Any>,
    ): Boolean = false
}

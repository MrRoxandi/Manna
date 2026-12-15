// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.runtime

import dev.roxandi.manna.engine.machine.Intent
import java.util.logging.Level
import java.util.logging.Logger

/**
 * Carries out the intents of a step in the region of the drop (ARCHITECTURE section 4). The drop manager handles
 * persistence and the end itself; carriers, containers and notifications plug in with their tasks (P1-03…P1-08).
 */
internal fun interface IntentApplier {
    fun apply(
        drop: ActiveDrop,
        intents: List<Intent>,
    )

    companion object {
        /** Writes every intent to the debug log; what nothing applies yet still leaves a trace. */
        fun logging(logger: Logger): IntentApplier =
            IntentApplier { drop, intents ->
                if (logger.isLoggable(Level.FINE)) intents.forEach { logger.fine("drop ${drop.id}: $it") }
            }
    }
}

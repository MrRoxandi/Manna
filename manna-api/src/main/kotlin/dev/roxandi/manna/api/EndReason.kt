// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.api

/**
 * Why a drop ended (R-DROP-10): one of the fixed reasons, or `despawn:<rule>` for a despawn rule.
 *
 * [key] is the text used by storage, `{reason}` and the `end` event. Reasons are equal when their
 * keys are equal, so the type is cheap to compare and to persist.
 */
@JvmInline
public value class EndReason private constructor(
    public val key: String,
) {
    /** The fixed reasons of R-DROP-10 and the factory for parameterised despawn reasons. */
    public companion object {
        /** Every loot entry was taken (R-DROP-08). */
        public val LOOTED: EndReason = EndReason("looted")

        /** The drop waited too long, for example `max_wait` in `landed` (R-DROP-05). */
        public val EXPIRED: EndReason = EndReason("expired")

        /** The type conditions became false during the announcement (R-DROP-03). */
        public val CONDITIONS_LOST: EndReason = EndReason("conditions_lost")

        /** A command or the API stopped the drop (R-DROP-10). */
        public val CANCELLED: EndReason = EndReason("cancelled")

        /** The server stopped and the type does not persist (R-PERS-05). */
        public val SERVER_STOP: EndReason = EndReason("server_stop")

        /** The drop failed with an internal error. */
        public val ERROR: EndReason = EndReason("error")

        /**
         * A despawn rule fired (R-DESP-01).
         *
         * @param rule the rule `reason`, or the rule type when it has none.
         */
        public fun despawn(rule: String): EndReason = EndReason("despawn:$rule")

        /** Parses a built-in or custom reason as stored and emitted by the drop runtime. */
        public fun of(key: String): EndReason {
            require(key.isNotBlank()) { "An end reason must not be blank" }
            return EndReason(key)
        }
    }
}

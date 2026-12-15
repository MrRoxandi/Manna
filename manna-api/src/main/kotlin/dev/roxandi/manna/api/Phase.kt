// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api

/**
 * The lifecycle phase of a drop, declared in the fixed order of R-DROP-01.
 *
 * [key] is the text used by configs, storage and `{phase}` placeholders.
 */
public enum class Phase(
    public val key: String,
) {
    /** The point is chosen and the drop exists; nothing is shown yet (R-DROP-03). */
    SCHEDULED("scheduled"),

    /** The drop is announced with a countdown (R-DROP-02). */
    ANNOUNCED("announced"),

    /** The carrier falls towards its landing point (R-DROP-04). */
    FALLING("falling"),

    /** The carrier has landed and the container waits for its lock to end (R-DROP-05). */
    LANDED("landed"),

    /** Players hold or click the carrier open (R-OPEN-01, R-OPEN-02, R-OPEN-05). */
    OPENING("opening"),

    /** Loot appears step by step from the reveal plan (R-REV-01). */
    REVEALING("revealing"),

    /** Everything is revealed and the remaining loot can be taken (R-DROP-08). */
    OPEN("open"),

    /** The drop is over; the carrier is cleaned up (R-DROP-10). */
    ENDED("ended"),
}

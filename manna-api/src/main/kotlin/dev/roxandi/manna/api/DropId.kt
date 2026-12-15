// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api

/**
 * Identifies one drop instance: a short base36 id that survives restarts and storage (DOMAIN section 1).
 *
 * A value class, so comparing, hashing and storing a drop id costs a single string.
 */
@JvmInline
public value class DropId(
    public val value: String,
) {
    init {
        require(value.isNotBlank()) { "A drop id must not be blank" }
    }

    override fun toString(): String = value
}

// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api

/**
 * Identifies a drop type: the id of its `drops/<id>.yml` file, for example `templates/sky_crate`
 * (DSL section 1).
 *
 * A value class, so comparing, hashing and storing a type id costs a single string.
 */
@JvmInline
public value class DropTypeId(
    public val value: String,
) {
    init {
        require(value.isNotBlank()) { "A drop type id must not be blank" }
    }

    override fun toString(): String = value
}

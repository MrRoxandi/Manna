// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api.registry

/**
 * A registry of extension points by id.
 *
 * Registration is add-only: a duplicate id is rejected and the first registration stays, so the
 * bootstrap order cannot silently replace a built-in entry.
 *
 * @param kind names the registered type in error messages, for example `carrier`.
 */
public open class Registry<T>(
    public val kind: String,
) {
    private val entries = LinkedHashMap<String, T>()

    /** Returns the value registered under [id], or null when nothing is registered there. */
    public operator fun get(id: String): T? = entries[id]

    /**
     * Registers [value] under [id].
     *
     * @throws IllegalArgumentException when [id] is blank or already taken.
     */
    public fun register(
        id: String,
        value: T,
    ) {
        require(id.isNotBlank()) { "A $kind id must not be blank" }
        val previous = entries.putIfAbsent(id, value)
        require(previous == null) { "Duplicate $kind id '$id'" }
    }
}

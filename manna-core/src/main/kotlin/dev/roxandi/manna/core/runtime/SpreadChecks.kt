// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.runtime

/**
 * The periodic checks of the drops (players near, despawn), spread over a period of [period] ticks by
 * `hash(id) % period` (ARCHITECTURE section 6): each tick checks about one drop in [period].
 */
internal class SpreadChecks<K : Any>(
    private val period: Int,
) {
    init {
        require(period > 0) { "A check period must be at least one tick" }
    }

    private val slots = Array(period) { LinkedHashSet<K>() }

    fun add(key: K) {
        slots[slotOf(key)].add(key)
    }

    fun remove(key: K) {
        slots[slotOf(key)].remove(key)
    }

    /** The keys checked on [tick]: a copy, so a check may remove its own key. */
    fun dueAt(tick: Long): List<K> = slots[Math.floorMod(tick, period.toLong()).toInt()].toList()

    fun slotOf(key: K): Int = Math.floorMod(key.hashCode(), period)
}

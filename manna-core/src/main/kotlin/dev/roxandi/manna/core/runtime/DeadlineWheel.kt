// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.runtime

import java.util.TreeMap

/**
 * The deadlines of the drops (ARCHITECTURE section 6, R-PERF-03): a drop waits here until its `nextWakeAt`, and a
 * tick takes out only the keys whose deadline has come, so a drop that waits costs nothing on an ordinary tick.
 */
internal class DeadlineWheel<K : Any> {
    // A sorted map, O(log n) per deadline; a hashed timing wheel only if thousands of drops ever wait.
    private val byTime = TreeMap<Long, MutableSet<K>>()
    private val timeOf = HashMap<K, Long>()

    val size: Int get() = timeOf.size

    /** The deadline of [key], or null when it waits for an input. */
    fun deadlineOf(key: K): Long? = timeOf[key]

    /** Sets the deadline of [key], replacing an earlier one; null removes it. */
    fun schedule(
        key: K,
        at: Long?,
    ) {
        cancel(key)
        if (at == null) return
        timeOf[key] = at
        byTime.getOrPut(at) { LinkedHashSet() }.add(key)
    }

    fun cancel(key: K) {
        val at = timeOf.remove(key) ?: return
        val keys = byTime.getValue(at)
        keys.remove(key)
        if (keys.isEmpty()) byTime.remove(at)
    }

    /** Takes out every key whose deadline is at or before [now], earliest first. */
    fun due(now: Long): List<K> {
        val head = byTime.headMap(now, true)
        if (head.isEmpty()) return emptyList()
        val keys = head.values.flatten()
        keys.forEach(timeOf::remove)
        head.clear()
        return keys
    }
}

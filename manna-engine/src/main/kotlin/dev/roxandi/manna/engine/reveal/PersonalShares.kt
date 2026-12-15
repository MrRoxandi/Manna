// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.reveal

import dev.roxandi.quill.core.RandomSource

/** R-REV-21: deal whole entries in shuffled rounds, including a random partial round. */
public fun personalShares(
    size: Int,
    players: Collection<String>,
    random: RandomSource,
): List<String> {
    val ids = players.distinct().sorted().toMutableList()
    if (ids.isEmpty()) return emptyList()
    return List(size) { index ->
        val next = index % ids.size
        val pick = next + random.nextInt(ids.size - next)
        val owner = ids[pick]
        ids[pick] = ids[next]
        ids[next] = owner
        owner
    }
}

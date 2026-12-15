// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.runtime

import dev.roxandi.manna.engine.domain.MannaConfig
import dev.roxandi.quill.core.Clock
import dev.roxandi.quill.core.RandomSource
import dev.roxandi.quill.core.SeededRandom
import dev.roxandi.quill.core.SystemClock
import java.security.SecureRandom
import java.time.ZoneId

/**
 * The clock of the server in the zone of `timezone`, or of the machine when it is absent. A zone Java does not know
 * falls back to the machine's and is reported through [warn].
 */
internal fun serverClock(
    config: MannaConfig,
    warn: (String) -> Unit,
): Clock {
    val zone =
        config.timezone?.let { id ->
            runCatching { ZoneId.of(id) }
                .onFailure { warn("timezone '$id' is not a known zone; schedules use ${ZoneId.systemDefault()}") }
                .getOrNull()
        }
    return SystemClock(zone ?: ZoneId.systemDefault())
}

/**
 * The root stream of the server: a fresh seed each start. Every drop forks its own stream from its seed (R-TIME-03),
 * so this one only feeds what is random by nature, such as `random()` in a snapshot.
 */
internal fun serverRandom(seed: Long = SecureRandom().nextLong()): RandomSource = SeededRandom(seed)

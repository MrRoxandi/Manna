// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.schedule

import dev.roxandi.quill.core.RandomSource

/** The counters and the stream of one snapshot of the world (DSL section 10 "always", R-COND-01…04). */
public interface WorldSnapshot {
    /** Players online. */
    public val online: Int

    public val maxPlayers: Int

    /** The average ticks per second of the last minute (R-COND-05). */
    public val tps: Double

    /** The average milliseconds per tick of the last minute (R-COND-05). */
    public val mspt: Double

    /** Milliseconds since the server started. */
    public val uptime: Long

    /** Active drops. */
    public val activeTotal: Int

    /** The worlds of `defaults.worlds`; the per-world limits and the weather facts read them. */
    public val worlds: List<String>

    /** The stream of `random()`; a source with a fixed seed gives a fixed snapshot. */
    public val random: RandomSource
}

/** The questions of a snapshot that read the drops and the players of a schedule (R-SCH-06). */
public interface WorldChecks {
    /** Active drops of [type]. */
    public fun active(type: String): Int

    /** Active drops in [world]. */
    public fun activeIn(world: String): Int

    /** Milliseconds from the end of the last drop of [type] ([WorldFacts.NEVER] when there was none). */
    public fun sinceLast(type: String): Long

    /** Drops that ended with `looted` today, of [type] or of every type, in the zone of the clock. */
    public fun lootedToday(type: String? = null): Int

    /** Whether the clock's local time lies in [window], such as `18:00-23:00`; a wrap over midnight works too. */
    public fun timeIn(window: String): Boolean

    /** Whether the clock's day, once the windows of R-SCH-03 have moved the moment, is in [list] such as `MON-FRI`. */
    public fun dayIn(list: String): Boolean

    public fun playersInWorld(world: String): Int
}

/** The questions of a snapshot that read the server and the world (R-COND-01…05). */
public interface WorldServer {
    public fun permissionCount(permission: String): Int

    /** `day`, `dusk`, `night` or `dawn`. */
    public fun gameTime(world: String): String

    /** `clear`, `rain` or `thunder`. */
    public fun weather(world: String): String

    /** `full`, `waning_gibbous`, …, `new`. */
    public fun moonPhase(world: String): String

    /** Whether a restart is known to happen within [within] (R-COND-04); with no announced restart it is false. */
    public fun restartSoon(within: Long): Boolean
}

/**
 * The snapshot of the world that the conditions of a schedule read (DSL section 10 "always", R-COND-01…04). The
 * runtime collects it on the main or the region thread; the engine only asks it questions and never touches Paper.
 */
public interface WorldFacts :
    WorldSnapshot,
    WorldChecks,
    WorldServer {
    public companion object {
        /** `since_last` of a type that never ended: a hundred years, read as "long ago". */
        public const val NEVER: Long = 100L * 365L * 24L * 60L * 60L * 1_000L
    }
}

/**
 * What a successful firing asks the runtime to create (R-SCH-05; the point is chosen after, by R-LOC). [caller] is
 * `schedule:<id>` and [at] the moment of the firing, which also seeds the drop (R-TIME-03).
 */
public data class SpawnRequest(
    public val typeId: String,
    public val caller: String,
    public val at: Long,
)

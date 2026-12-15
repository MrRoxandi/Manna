// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.runtime

import dev.roxandi.manna.engine.schedule.Recurrence
import dev.roxandi.manna.engine.schedule.ScheduleDef
import dev.roxandi.manna.engine.schedule.WorldFacts
import dev.roxandi.quill.core.Clock
import dev.roxandi.quill.core.RandomSource
import org.bukkit.Server
import java.lang.management.ManagementFactory
import java.time.Instant
import java.time.ZonedDateTime

/** The counters of the drops a snapshot reads; the drop manager fills them (P1-02). */
internal data class DropCounts(
    val activeByType: Map<String, Int> = emptyMap(),
    val activeByWorld: Map<String, Int> = emptyMap(),
    /** The epoch millisecond of the last `ended` of each type. */
    val lastEndedAt: Map<String, Long> = emptyMap(),
    /** Drops of each type that ended `looted` today, in the zone of the clock. */
    val lootedToday: Map<String, Int> = emptyMap(),
)

/** One world at the moment of the snapshot. */
internal data class WorldState(
    val time: Long,
    val fullTime: Long,
    val storm: Boolean,
    val thunder: Boolean,
    val players: Int,
)

/** One online player at the moment of the snapshot: where they stand for the spawn context, and their permissions. */
internal data class PlayerFact(
    val name: String,
    val world: String,
    val x: Double,
    val y: Double,
    val z: Double,
    val permissions: Set<String>,
)

/**
 * An immutable snapshot of the server for the contexts "always" and "spawn" (DSL section 10). It is collected on the
 * main thread and may be read from any thread after (R-COND-03).
 */
@Suppress("TooManyFunctions") // one function per question of WorldFacts
internal data class ServerFacts(
    override val online: Int,
    override val maxPlayers: Int,
    override val tps: Double,
    override val mspt: Double,
    override val uptime: Long,
    override val worlds: List<String>,
    override val random: RandomSource,
    val now: ZonedDateTime,
    /** The epoch millisecond of the announced restart (R-COND-04). */
    val restartAt: Long?,
    val drops: DropCounts,
    val worldStates: Map<String, WorldState>,
    val players: List<PlayerFact>,
) : WorldFacts {
    private val nowMillis = now.toInstant().toEpochMilli()

    override val activeTotal: Int get() = drops.activeByType.values.sum()

    override fun active(type: String): Int = drops.activeByType[type] ?: 0

    override fun activeIn(world: String): Int = drops.activeByWorld[world] ?: 0

    override fun sinceLast(type: String): Long = drops.lastEndedAt[type]?.let { nowMillis - it } ?: WorldFacts.NEVER

    override fun lootedToday(type: String?): Int =
        if (type == null) drops.lootedToday.values.sum() else drops.lootedToday[type] ?: 0

    override fun timeIn(window: String): Boolean = ScheduleDef.window(window)?.contains(now.toLocalTime()) == true

    override fun dayIn(list: String): Boolean = now.dayOfWeek in Recurrence.daysOf(list)

    override fun playersInWorld(world: String): Int = worldStates[world]?.players ?: 0

    override fun permissionCount(permission: String): Int = players.count { permission in it.permissions }

    override fun gameTime(world: String): String {
        val time = worldStates[world]?.time ?: return ""
        return when {
            time < DUSK -> "day"
            time < NIGHT -> "dusk"
            time < DAWN -> "night"
            else -> "dawn"
        }
    }

    override fun weather(world: String): String {
        val state = worldStates[world] ?: return ""
        return when {
            state.thunder -> "thunder"
            state.storm -> "rain"
            else -> "clear"
        }
    }

    override fun moonPhase(world: String): String {
        val fullTime = worldStates[world]?.fullTime ?: return ""
        return MOON_PHASES[Math.floorMod(fullTime / TICKS_PER_DAY, MOON_PHASES.size.toLong()).toInt()]
    }

    override fun restartSoon(within: Long): Boolean = restartAt?.let { it - nowMillis in 0 until within } == true

    private companion object {
        const val TICKS_PER_DAY = 24_000L

        // The vanilla bounds: sunset (12000), the hour beds work (13000) and sunrise (23000).
        const val DUSK = 12_000L
        const val NIGHT = 13_000L
        const val DAWN = 23_000L

        /** The vanilla order: day 0 of a world is a full moon. */
        val MOON_PHASES =
            listOf(
                "full",
                "waning_gibbous",
                "last_quarter",
                "waning_crescent",
                "new",
                "waxing_crescent",
                "first_quarter",
                "waxing_gibbous",
            )
    }
}

/**
 * The load of the server for `tps` and `mspt` (R-COND-05): [tps] is Paper's average of the last minute, and [mspt]
 * averages a minute of samples of Paper's 100-tick average, taken by the runtime every [SAMPLE_EVERY_TICKS] ticks.
 */
internal class LoadMeter(
    private val minuteTps: () -> Double,
    private val averageTickTime: () -> Double,
) {
    private val samples = ArrayDeque<Double>()

    val tps: Double get() = minuteTps()

    /** The average of the last minute; before the first sample, Paper's current one. */
    val mspt: Double get() = if (samples.isEmpty()) averageTickTime() else samples.average()

    fun sample() {
        samples.addLast(averageTickTime())
        if (samples.size > SAMPLES) samples.removeFirst()
    }

    companion object {
        const val SAMPLE_EVERY_TICKS = 100L

        /** Twelve samples of a hundred ticks: one minute. */
        const val SAMPLES = 12

        /** The load Paper reports for [server]. */
        fun of(server: Server): LoadMeter = LoadMeter({ server.tps.first() }, server::getAverageTickTime)
    }
}

/** Collects [ServerFacts] on the main thread. */
internal class FactsCollector(
    private val server: Server,
    private val clock: Clock,
    private val random: RandomSource,
    private val load: LoadMeter,
    private val restartAt: () -> Instant?,
) {
    @Volatile
    var sample: List<PlayerFact>? = null
        private set

    fun refresh(scheduler: RuntimeScheduler): java.util.concurrent.CompletableFuture<Void> {
        if (sample == null) sample = emptyList()
        return scheduler.readPlayers(::snapshot).thenAccept { sample = it }
    }

    private fun snapshot(player: org.bukkit.entity.Player): PlayerFact {
        val at = player.location
        return PlayerFact(
            name = player.name,
            world = at.world.name,
            x = at.x,
            y = at.y,
            z = at.z,
            permissions = player.effectivePermissions.filter { it.value }.mapTo(HashSet()) { it.permission },
        )
    }

    fun collect(
        drops: DropCounts = DropCounts(),
        worlds: List<String> = server.worlds.map { it.name },
    ): ServerFacts {
        val now = clock.nowMillis
        val players = sample ?: server.onlinePlayers.map(::snapshot)
        val perWorld = players.groupingBy { it.world }.eachCount()
        return ServerFacts(
            online = players.size,
            maxPlayers = server.maxPlayers,
            tps = load.tps,
            mspt = load.mspt,
            uptime = ManagementFactory.getRuntimeMXBean().uptime,
            worlds = worlds,
            random = random.fork(now),
            now = Instant.ofEpochMilli(now).atZone(clock.zone),
            restartAt = restartAt()?.toEpochMilli(),
            drops = drops,
            worldStates =
                server.worlds.associate { world ->
                    world.name to
                        WorldState(
                            time = world.time,
                            fullTime = world.fullTime,
                            storm = world.hasStorm(),
                            thunder = world.isThundering,
                            players = perWorld[world.name] ?: 0,
                        )
                },
            players = players,
        )
    }
}

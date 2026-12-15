// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.schedule

import dev.roxandi.quill.core.RandomSource
import dev.roxandi.quill.core.value.CronExpr
import dev.roxandi.quill.testkit.SeededRandom
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

/** A schedule context a test fills in by hand; `random` is seeded and `timeIn` reads the digits of the window. */
class FakeFacts(
    var source: RandomSource,
) : WorldFacts {
    override var online: Int = 10
    override var maxPlayers: Int = 100
    override var tps: Double = 20.0
    override var mspt: Double = 5.0
    override var uptime: Long = 3_600_000
    override var activeTotal: Int = 0
    override var worlds: List<String> = listOf("world")
    var perWorld: MutableMap<String, Int> = mutableMapOf()
    var perType: MutableMap<String, Int> = mutableMapOf()
    var lastEnded: MutableMap<String, Long> = mutableMapOf()
    var looted: MutableMap<String, Int> = mutableMapOf()
    var now: Long = 0L
    var clockZoned: ZonedDateTime = ZonedDateTime.parse("2025-06-06T12:00:00Z[UTC]")
    var restartWithin: Long? = null
    var gameTimeOf: String = "day"
    var weatherOf: String = "clear"
    var moonOf: String = "full"

    override val random: RandomSource get() = source

    override fun active(type: String): Int = perType[type] ?: 0

    override fun activeIn(world: String): Int = perWorld[world] ?: 0

    override fun sinceLast(type: String): Long = lastEnded[type]?.let { now - it } ?: WorldFacts.NEVER

    override fun lootedToday(type: String?): Int = looted[type ?: "total"] ?: 0

    override fun timeIn(window: String): Boolean {
        val bounds = ScheduleDef.window(window) ?: return false
        return bounds.contains(clockZoned.toLocalTime())
    }

    override fun dayIn(list: String): Boolean = clockZoned.dayOfWeek in Recurrence.daysOf(list)

    override fun playersInWorld(world: String): Int = if (world == worlds.firstOrNull()) online else 0

    var permission: String = "manna.use"
    var permissionTotal: Int = 0

    override fun permissionCount(permission: String): Int = if (permission == this.permission) permissionTotal else 0

    override fun gameTime(world: String): String = gameTimeOf

    override fun weather(world: String): String = weatherOf

    override fun moonPhase(world: String): String = moonOf

    override fun restartSoon(within: Long): Boolean = restartWithin?.let { it < within } == true
}

/** A source that gives the same number every time, so a drawn moment is predictable. */
class FixedRandom(
    private val value: Double,
) : RandomSource {
    override fun nextDouble(): Double = value

    override fun nextInt(bound: Int): Int = (value * bound).toInt().coerceIn(0, bound - 1)

    override fun fork(key: Long): RandomSource = this
}

internal fun minutes(n: Long): Long = n * 60 * 1_000

internal fun seconds(n: Long): Long = n * 1_000

internal fun hours(n: Long): Long = n * 60 * 60 * 1_000

/** A duration of the DSL as `t`, `m` and `h` read it; a test value, never the compile path. */
internal fun dur(text: String): dev.roxandi.quill.core.value.QDuration {
    val unit = text.takeLast(1)
    val amount = text.dropLast(1).toLong()
    val ticks =
        when (unit) {
            "t" -> amount
            "s" -> amount * 20
            "m" -> amount * 20 * 60
            "h" -> amount * 20 * 60 * 60
            else -> error("not a duration: $text")
        }
    return dev.roxandi.quill.core.value
        .QDuration(ticks)
}

internal fun interval(
    from: String,
    to: String = from,
): dev.roxandi.manna.engine.domain.Interval =
    if (from == to) {
        dev.roxandi.manna.engine.domain.Interval
            .Fixed(dur(from))
    } else {
        dev.roxandi.manna.engine.domain.Interval
            .Between(dur(from), dur(to))
    }

/** A window `HH:mm-HH:mm`, parsed like the DSL does. */
internal fun window(text: String): dev.roxandi.quill.core.value.TimeWindow =
    checkNotNull(ScheduleDef.window(text)) { "not a window: $text" }

internal fun cron(text: String): CronExpr =
    checkNotNull(
        CronExpr.parse(
            text,
            dev.roxandi.quill.core
                .SourcePos("test", 1, 1),
            dev.roxandi.quill.core
                .DiagnosticSink(),
        ),
    )

private fun namesZone(text: String): Boolean = '[' in text || 'Z' in text || '+' in text || text.count { it == '-' } > 2

/** The moment of an ISO text in UTC, or in the zone the text names. */
internal fun local(text: String): Long =
    if (namesZone(text)) {
        ZonedDateTime.parse(text).toInstant().toEpochMilli()
    } else {
        ZonedDateTime.parse("${text}Z").toInstant().toEpochMilli()
    }

internal fun Long.local(zone: ZoneId): ZonedDateTime = Instant.ofEpochMilli(this).atZone(zone)

internal fun hoursBetween(
    from: Instant,
    to: Instant,
): Double = Duration.between(from, to).toMillis() / 60_000.0

internal fun hoursBetween(
    from: Long,
    to: Long,
): Double = hoursBetween(Instant.ofEpochMilli(from), Instant.ofEpochMilli(to))

/** The evening schedule of the examples: every 40m..70m inside 18:00-23:30. */
internal fun eveningSchedule(): ScheduleDef =
    ScheduleDef(
        id = "evening",
        every = interval("40m", "70m"),
        windows = listOf(window("18:00-23:30")),
        pick = mapOf("common" to PickWeight.Fixed(50.0), "rare" to PickWeight.Fixed(30.0)),
        limits = ScheduleLimits(activeTotal = 3, activePerWorld = 2),
    )

/** The Friday schedule of the examples: cron 0 18 * * FRI, wait_until_true(30m), priority 10. */
internal fun fridaySchedule(): ScheduleDef =
    ScheduleDef(
        id = "friday",
        cron = cron("0 18 * * FRI"),
        pick = mapOf("legendary" to PickWeight.Fixed(1.0)),
        onFail = OnFail.WaitUntilTrue(duration = minutes(30), poll = ScheduleDef.DEFAULT_POLL),
        priority = 10,
    )

internal fun seeded(seed: Long = 42): RandomSource = SeededRandom(seed)

internal val UTC: ZoneOffset = ZoneOffset.UTC
internal val BERLIN: ZoneId = ZoneId.of("Europe/Berlin")

internal val ALL_DAYS: Set<DayOfWeek> = emptySet()

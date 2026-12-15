// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.schedule

import dev.roxandi.quill.core.Clock
import dev.roxandi.quill.core.RandomSource
import dev.roxandi.quill.core.value.TimeWindow

/**
 * The outcome of the checks of one firing (R-SCH-05): the limits, the conditions of the schedule and the conditions
 * of the types of `pick`. The caller evaluates the expressions on the [WorldFacts] and says which hold.
 */
public fun interface FiringChecks {
    /** The reason the firing fails, or null when every limit and condition holds. */
    public fun failure(
        def: ScheduleDef,
        attempt: Int,
        facts: WorldFacts,
    ): String?

    public companion object {
        /** Every check holds. */
        public val NONE: FiringChecks = FiringChecks { _, _, _ -> null }
    }
}

/** The result of one [ScheduleEngine.tick]. */
public data class TickResult(
    public val state: ScheduleState,
    /** The request to spawn, when the firing succeeded; the caller then picks the point (R-LOC). */
    public val request: SpawnRequest? = null,
    /** The moment the state reports as the next one, for a log line: `next`, a retry or an expiry. */
    public val note: String? = null,
) {
    public val spawned: Boolean get() = request != null
}

/**
 * Runs schedules on a [Clock] and returns a [SpawnRequest] instead of touching a server (P0-07). The engine keeps no
 * mutable state: each call takes a [ScheduleState] and returns the next one, the way
 * [dev.roxandi.manna.engine.machine.DropMachine] does. Time is real (R-TIME-01) and randomness comes only from the
 * `schedule:<id>` stream of the [RandomSource] (R-SCH-02).
 *
 * The order of a firing is R-SCH-05; a failure follows R-SCH-07; a pause and a skip are R-SCH-08; a moment that
 * passed while the plugin was off is caught up by R-SCH-09; several schedules fire by R-SCH-10.
 *
 * @param poll `checks.schedule_poll`, the step of `wait_until_true` when a schedule names none
 * @param checks the limits and the conditions of a firing; [FiringChecks.NONE] in a test without expressions
 */
public class ScheduleEngine(
    private val clock: Clock,
    private val random: RandomSource,
    private val poll: Long = ScheduleDef.DEFAULT_POLL,
    private val checks: FiringChecks = FiringChecks.NONE,
) {
    private val pickStream: RandomSource = random.fork(PICK_KEY)

    /** The moments of [def] in the zone of [clock] (R-TIME-02). */
    public fun recurrence(def: ScheduleDef): Recurrence = Recurrence(def, clock.zone)

    /**
     * The state of [def] after a start at [now]. A stored moment that has not come is kept. A moment in the past is
     * caught up by R-SCH-09: `skip` recalculates from [now], `run_once` is due at once when the next firing after
     * the missed one has also passed, and only then does the first next [tick] spawn.
     */
    public fun start(
        def: ScheduleDef,
        state: ScheduleState,
        now: Long = clock.nowMillis,
    ): ScheduleState {
        val stored = state.nextAt
        if (stored != null && stored >= now) return state
        val recurrence = recurrence(def)
        val calls = scheduleStream(random, def.id)
        val caughtUp =
            if (stored != null && def.catchUp == CatchUp.RUN_ONCE) {
                val afterMissed =
                    if (def.every != null) {
                        recurrence.nthAfter(stored, 1, calls)
                    } else {
                        recurrence.nextAfter(stored, calls)
                    }
                afterMissed.takeIf { it <= now }
            } else {
                null
            }
        return if (caughtUp != null) {
            state.copy(nextAt = caughtUp, pending = null, retries = 0, lastAt = stored)
        } else {
            state.copy(nextAt = recurrence.nextAfter(now, calls), pending = null, retries = 0)
        }
    }

    /**
     * Whether [def] needs a [tick] at [now]: its moment has come or it waits for the deadline of a retry or of
     * `wait_until_true`. A pause stops the firing (R-SCH-08).
     */
    public fun isDue(
        def: ScheduleDef,
        state: ScheduleState,
        now: Long = clock.nowMillis,
    ): Boolean {
        if (state.isPaused) return false
        val pending = state.pending
        return if (pending != null) now >= pending.deadline else state.nextAt?.let { now >= it } == true
    }

    /** The first of [due] that fires at [now], or null when none is due. */
    public fun nextDue(
        due: List<Pair<ScheduleDef, ScheduleState>>,
        now: Long = clock.nowMillis,
    ): Pair<ScheduleDef, ScheduleState>? = due.filter { (def, state) -> isDue(def, state, now) }.minWithOrNull(ORDER)

    /**
     * One due of [def] at [now]: the firing, a retry, or its expiry. Success gives the request with the caller
     * `schedule:<id>` and moves the state to the following moment, drawn anew (R-SCH-02). Failure applies `on_fail`
     * (R-SCH-07); a moment that passed while the plugin was off fires once and the following moment counts from [now]
     * (R-SCH-09).
     */
    public fun tick(
        def: ScheduleDef,
        state: ScheduleState,
        facts: WorldFacts,
        now: Long = clock.nowMillis,
    ): TickResult {
        val pending = state.pending
        return when {
            pending != null && now < pending.deadline -> {
                TickResult(state, note = "waiting until ${pending.deadline} for ${pending.cause}")
            }

            pending != null -> {
                retry(def, state, pending, facts, now)
            }

            else -> {
                nextTick(def, state, now, facts)
            }
        }
    }

    private fun nextTick(
        def: ScheduleDef,
        state: ScheduleState,
        now: Long,
        facts: WorldFacts,
    ): TickResult =
        state.nextAt?.let { moment ->
            when {
                state.isPaused && state.pausedWhenDue && moment < now -> {
                    val next = recurrence(def).nextAfter(now, scheduleStream(random, def.id))
                    TickResult(state.copy(nextAt = next, pausedWhenDue = false), note = "paused, skipped one firing")
                }

                state.isPaused -> {
                    TickResult(state, note = "paused")
                }

                now < moment -> {
                    TickResult(state, note = "early")
                }

                state.skipNext -> {
                    val next = recurrence(def).nextAfter(now, scheduleStream(random, def.id))
                    TickResult(state.copy(nextAt = next, skipNext = false), note = "skipped")
                }

                else -> {
                    fire(
                        def,
                        state,
                        moment,
                        attempt = 0,
                        facts,
                        now,
                        catchUp = state.lastAt?.let { moment < it } == true,
                    )
                }
            }
        } ?: TickResult(
            state.copy(nextAt = recurrence(def).nextAfter(now, scheduleStream(random, def.id))),
            note = "scheduled",
        )

    private fun fire(
        def: ScheduleDef,
        state: ScheduleState,
        moment: Long,
        attempt: Int,
        facts: WorldFacts,
        now: Long,
        catchUp: Boolean,
    ): TickResult {
        val failure = checks.failure(def, attempt, facts)
        if (failure == null) {
            val type = choosePick(def, facts, pickStream.nextDouble())
            if (type != null) {
                // A catch-up that fires at once starts the series from now, like an ordinary firing.
                return spawn(def, state, if (catchUp) now else moment, type, attempt, facts, now)
            }
        }
        return fail(def, state, moment, attempt, failure ?: "no type of pick has a positive weight", facts, now)
    }

    private fun spawn(
        def: ScheduleDef,
        state: ScheduleState,
        moment: Long,
        type: String,
        attempt: Int,
        facts: WorldFacts,
        now: Long,
    ): TickResult {
        val calls = scheduleStream(random, def.id)
        val recurrence = recurrence(def)
        val next =
            when (val rule = def.onFail) {
                // A retry that succeeded came after the moment, which the failed attempt spent: count from it.
                is OnFail.Retry -> {
                    if (attempt == 0) recurrence.nextAfter(now, calls) else recurrence.nextAfter(moment, calls)
                }

                else -> {
                    recurrence.nextAfter(now, calls)
                }
            }
        return TickResult(
            state.copy(
                nextAt = next,
                lastAt = moment,
                retries = 0,
                lastPicked = type,
                skipNext = false,
                pausedWhenDue = false,
                pending = null,
            ),
            request = SpawnRequest(type, CALLER + def.id, moment),
        )
    }

    private fun retry(
        def: ScheduleDef,
        state: ScheduleState,
        pending: ScheduleState.Pending,
        facts: WorldFacts,
        now: Long,
    ): TickResult {
        val moment = state.lastAt ?: now
        val attempt = state.retries + 1
        val failure = checks.failure(def, attempt, facts)
        if (failure == null) {
            val type = choosePick(def, facts, pickStream.nextDouble())
            if (type != null) return spawn(def, state, moment, type, attempt, facts, now)
        }
        return fail(def, state, moment, attempt, failure ?: "no type of pick has a positive weight", facts, now)
    }

    private fun fail(
        def: ScheduleDef,
        state: ScheduleState,
        moment: Long,
        attempt: Int,
        cause: String,
        facts: WorldFacts,
        now: Long,
    ): TickResult {
        val calls = scheduleStream(random, def.id)
        return when (val rule = def.onFail) {
            is OnFail.Retry -> {
                if (attempt <= rule.times) {
                    val deadline = now + rule.interval.coerceAtLeast(MIN_INTERVAL)
                    TickResult(
                        state.copy(pending = ScheduleState.Pending(deadline, cause), retries = attempt),
                        note = cause,
                    )
                } else {
                    TickResult(expire(def, state, now, calls), note = "$cause; giving up after $attempt retries")
                }
            }

            is OnFail.WaitUntilTrue -> {
                val deadline = moment + rule.duration.coerceAtLeast(0)
                if (now < deadline) {
                    val poll = rule.poll.coerceAtLeast(MIN_INTERVAL)
                    TickResult(
                        state.copy(
                            pending = ScheduleState.Pending(now + poll, cause),
                            lastAt = moment,
                            retries = attempt,
                        ),
                        note = cause,
                    )
                } else {
                    TickResult(expire(def, state, now, calls), note = "$cause; wait_until_true expired")
                }
            }

            OnFail.Skip -> {
                TickResult(expire(def, state, now, calls), note = "$cause; skipped")
            }
        }
    }

    // The following moment after a failed series counts from now, so a long failure leaves no moment to catch up.
    private fun expire(
        def: ScheduleDef,
        state: ScheduleState,
        now: Long,
        calls: RandomSource,
    ): ScheduleState =
        state.copy(
            nextAt = recurrence(def).nextAfter(now, calls),
            pending = null,
            retries = 0,
            pausedWhenDue = false,
        )

    public companion object {
        public const val CALLER: String = "schedule:"
        private const val MIN_INTERVAL = 1L
        private const val PICK_KEY = 0x51C4L

        internal val ORDER = compareBy<Pair<ScheduleDef, ScheduleState>> { it.first.priority }.thenBy { it.first.id }

        /** The 64-bit FNV-1a hash of a key, a stable stream key on every run and platform. */
        public fun fnv1a(key: String): Long {
            var hash = FNV_OFFSET
            key.forEach { hash = (hash xor it.code.toLong()) * FNV_PRIME }
            return hash
        }

        private const val FNV_OFFSET = -0x340d631b7bdddcdbL
        private const val FNV_PRIME = 0x100000001b3L
    }
}

// R-SCH-05: a weighted draw over the types with a positive weight on the snapshot; formula weights come from the
// caller through [PickWeight.Formula].
private fun choosePick(
    def: ScheduleDef,
    facts: WorldFacts,
    ticket: Double,
): String? {
    val weighted =
        def.pick.mapNotNull { (type, weight) ->
            val value: Double =
                when (weight) {
                    is PickWeight.Fixed -> weight.value
                    is PickWeight.Formula -> weight.evaluate(facts).takeIf { it.isFinite() && it > 0.0 } ?: 0.0
                }
            if (value > 0.0) type to value else null
        }
    val picked = Recurrence.pick(weighted.toMap(), ticket)
    return picked.ifEmpty { null }
}

/** The stream of a schedule: derived from the id, so a restart gives the same series (R-SCH-02, R-TIME-03). */
private fun scheduleStream(
    random: RandomSource,
    id: String,
): RandomSource = random.fork(ScheduleEngine.fnv1a(id))

/**
 * The due schedules in the order they fire at one moment (R-SCH-10): the lower [ScheduleDef.priority] first and then
 * the lower id. Schedules keep their own state, so the order changes nothing for them.
 */
public fun ScheduleEngine.dueOrder(
    due: List<Pair<ScheduleDef, ScheduleState>>,
): List<Pair<ScheduleDef, ScheduleState>> = due.sortedWith(ScheduleEngine.ORDER)

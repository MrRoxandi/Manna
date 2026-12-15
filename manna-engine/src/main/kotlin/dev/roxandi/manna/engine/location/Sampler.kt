// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.location

import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletableFuture.completedFuture

/**
 * Runs one search for a point (R-LOC-01…07) for one provider, one world and its state.
 *
 * The world answers through [TerrainView] futures, and the search is a chain of them: every attempt waits for the
 * answer of the check before the next candidate is drawn, and the caller gets a future that completes when the search
 * ends. Nothing in the search waits on a thread: a query the server has not answered yet only keeps the future pending.
 *
 * The counters and the pool path belong to this search, so two searches never share them.
 *
 * @param players the players the world offers to `near_player`, once the world has answered them
 */
internal class Sampler(
    private val check: TerrainCheck,
    private val pick: PointPicker,
    private val request: SamplerRequest,
    private val context: SamplerContext,
    private val pool: PoolPath,
    private val players: CompletableFuture<List<PlayerPosition>?>,
) {
    private var counters = RejectionCounters()

    /** The point of the provider, or why there is none (R-LOC-03). */
    fun run(): CompletableFuture<SamplingOutcome> =
        when (request.provider) {
            LocationProvider.POOL -> poolOutcome()
            LocationProvider.CALLER -> callerOutcome()
            LocationProvider.RANDOM_AREA -> areaOutcome()
            LocationProvider.NEAR_PLAYER -> nearPlayerOutcome()
        }

    /** R-LOC-06: the caller with the offset of `caller`, or a failure when the caller gave no position. */
    private fun callerOutcome(): CompletableFuture<SamplingOutcome> {
        val caller = context.caller ?: return completedFuture(failure(RejectionReason.NO_CALLER))
        return attempt(
            {
                val offset = pick.inRing(0, 0, request.offset)
                Candidate(caller.world, caller.x + offset.x, caller.z + offset.z)
            },
            request.attempts,
        )
    }

    /** R-LOC-05: the player of the select, then the ring around them. */
    private fun nearPlayerOutcome(): CompletableFuture<SamplingOutcome> =
        players.thenCompose { offered ->
            if (offered == null && context.caller == null) {
                return@thenCompose completedFuture(failure(RejectionReason.CHUNK))
            }
            val player =
                selectedPlayer(offered)
                    ?: return@thenCompose completedFuture(failure(RejectionReason.NO_PLAYER))
            attempt(
                {
                    val ring = pick.inRing(player.position.x, player.position.z, request.ring)
                    Candidate(context.world, ring.x, ring.z)
                },
                request.attempts,
            )
        }

    private fun attempt(
        draw: () -> Candidate,
        left: Int,
    ): CompletableFuture<SamplingOutcome> {
        if (left <= 0) return completedFuture(failure(null))
        return check.check(draw(), flat = true).thenCompose { answer ->
            if (answer is CheckResult.Rejected) {
                counters = counters.plus(answer.reason)
                attempt(draw, left - 1)
            } else {
                completedFuture(SamplingOutcome.Found((answer as CheckResult.Passed).location))
            }
        }
    }

    /** R-LOC-03: a column of the circle or the rectangle of `random_area`. */
    private fun areaOutcome(): CompletableFuture<SamplingOutcome> =
        attempt(
            {
                val column = pick.inArea(request.area)
                Candidate(context.world, column.x, column.z)
            },
            request.attempts,
        )

    /**
     * The player of `near_player` (R-LOC-05). With `select: random` the caller is the player when there is one, so a
     * command runs around the player who typed it; otherwise the world offers the players.
     */
    private fun selectedPlayer(offered: List<PlayerPosition>?): PlayerPosition? {
        val caller = context.caller
        val players = offered?.takeIf { it.isNotEmpty() }
        return when {
            request.select == PlayerSelect.RANDOM && caller != null -> PlayerPosition("", caller)
            players == null -> null
            else -> pickPlayer(players)
        }
    }

    private fun pickPlayer(offered: List<PlayerPosition>): PlayerPosition {
        if (request.select == PlayerSelect.RANDOM) return offered[pick.between(0, offered.lastIndex)]
        val most = request.select == PlayerSelect.MOST_PLAYERS_AROUND
        val key: (PlayerPosition) -> Int = if (most) PlayerPosition::playersAround else PlayerPosition::recentDrops
        val best = if (most) offered.maxOf(key) else offered.minOf(key)
        val candidates = offered.filter { key(it) == best }
        return candidates[pick.between(0, candidates.lastIndex)]
    }

    /** R-LOC-04: the point of the pool by `pick` without the relief checks; a rejected point is out, then the next. */
    private fun poolOutcome(): CompletableFuture<SamplingOutcome> = poolAttempt(pool.usable())

    private fun poolAttempt(usable: List<PoolPoint>): CompletableFuture<SamplingOutcome> {
        if (usable.isEmpty()) return completedFuture(failure(RejectionReason.POOL_EXHAUSTED))
        val (index, point) = pool.pick(usable)
        return check.check(Candidate(point.world, point.x, point.z), flat = false).thenCompose { answer ->
            if (answer is CheckResult.Rejected) {
                counters = counters.plus(answer.reason)
                poolAttempt(usable.filterIndexed { at, _ -> at != index })
            } else {
                pool.use(point)
                completedFuture(SamplingOutcome.Found((answer as CheckResult.Passed).location.copy(y = point.y)))
            }
        }
    }

    private fun failure(reason: RejectionReason?): SamplingOutcome {
        counters = reason?.let(counters::plus) ?: counters
        return SamplingOutcome.Failed(request.attempts, FailureReport.of(request.name, request.attempts, counters))
    }
}

package dev.roxandi.manna.engine.location

/**
 * Runs one search for a point (R-LOC-01…07) for one provider, one world and its state.
 *
 * The world answers through [TerrainView] futures; the sampler answers every query the server has already settled
 * without a wait, so a search started at a moment when the answers are at hand never blocks its caller. The search
 * itself is a loop over the attempts of the provider, and the first point that passes the checks of R-LOC-02 is the
 * answer.
 *
 * @param players the players the world offers to `near_player`, read once when the search starts
 */
internal class Sampler(
    private val check: TerrainCheck,
    private val pick: PointPicker,
    private val request: SamplerRequest,
    private val context: SamplerContext,
    private val pool: PoolPath,
    private val players: List<PlayerPosition>?,
) {
    private var counters = RejectionCounters()

    /** The point of the provider, or why there is none (R-LOC-03). */
    fun run(): SamplingOutcome =
        when (request.provider) {
            LocationProvider.POOL -> poolOutcome()
            LocationProvider.CALLER -> callerOutcome()
            LocationProvider.RANDOM_AREA -> areaOutcome()
            LocationProvider.NEAR_PLAYER -> nearPlayerOutcome()
        }

    /** R-LOC-06: the caller with the offset of `caller`, or a failure when the caller gave no position. */
    private fun callerOutcome(): SamplingOutcome {
        val caller = context.caller ?: return fail(RejectionReason.NO_CALLER)
        return attempts { offsetOf(caller) }
    }

    /** R-LOC-05: the player of the select, then the ring around them. */
    private fun nearPlayerOutcome(): SamplingOutcome {
        val player = selectedPlayer() ?: return fail(RejectionReason.NO_PLAYER)
        return attempts { nearPlayer(player) }
    }

    /** The attempts of the provider, until one candidate passes the checks of R-LOC-02 (R-LOC-03). */
    private fun attempts(draw: () -> Candidate): SamplingOutcome {
        repeat(request.attempts) {
            when (val answer: CheckResult = check.check(draw(), flat = true).join()) {
                is CheckResult.Passed -> return SamplingOutcome.Found(answer.location)
                is CheckResult.Rejected -> counters = counters.plus(answer.reason)
            }
        }
        return fail(null)
    }

    /** R-LOC-03: a column of the circle or the rectangle of `random_area`. */
    private fun areaOutcome(): SamplingOutcome =
        attempts {
            val column = pick.inArea(request.area)
            Candidate(context.world, column.x, column.z)
        }

    private fun offsetOf(caller: Position): Candidate {
        val offset = pick.inRing(0, 0, request.offset)
        return Candidate(caller.world, caller.x + offset.x, caller.z + offset.z)
    }

    private fun nearPlayer(player: PlayerPosition): Candidate {
        val ring = pick.inRing(player.position.x, player.position.z, request.ring)
        return Candidate(context.world, ring.x, ring.z)
    }

    /**
     * The player of `near_player` (R-LOC-05). With `select: random` the caller is the player when there is one, so a
     * command runs around the player who typed it; otherwise the world offers the players.
     */
    private fun selectedPlayer(): PlayerPosition? {
        val caller = context.caller
        val offered = players?.takeIf { it.isNotEmpty() }
        return when {
            request.select == PlayerSelect.RANDOM && caller != null -> PlayerPosition("", caller)
            offered == null -> null
            else -> pickPlayer(offered)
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

    /** R-LOC-04: a point of the pool by `pick` without the relief checks; a rejected point is out, then the next. */
    private fun poolOutcome(): SamplingOutcome {
        var usable = pool.usable()
        while (usable.isNotEmpty()) {
            val (index, point) = pool.pick(usable)
            val answer = check.check(Candidate(point.world, point.x, point.z), flat = false).join()
            if (answer is CheckResult.Passed) {
                pool.use(point)
                return SamplingOutcome.Found(answer.location.copy(y = point.y))
            }
            counters = counters.plus((answer as CheckResult.Rejected).reason)
            usable = usable.filterIndexed { at, _ -> at != index }
        }
        return fail(RejectionReason.POOL_EXHAUSTED)
    }

    private fun fail(reason: RejectionReason?): SamplingOutcome {
        counters = reason?.let(counters::plus) ?: counters
        return SamplingOutcome.Failed(request.attempts, FailureReport.of(request.name, request.attempts, counters))
    }
}

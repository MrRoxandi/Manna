// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.engine.machine

import dev.roxandi.manna.engine.domain.CarrierKind
import dev.roxandi.manna.engine.domain.OpeningMode
import dev.roxandi.quill.core.value.QDuration

/**
 * The pure phase machine of ARCHITECTURE section 4: `step(state, input, context)` returns the next immutable state,
 * the intents to apply and the next deadline. It knows nothing about worlds, entities or inventories.
 *
 * The order, the skipped phases and the end reasons are R-DROP-01, R-DROP-02 and R-DROP-10; the opening progress is
 * R-OPEN-01…05; every transition is journaled (R-DROP-11). Durations are real time (R-TIME-01).
 */
@Suppress("TooManyFunctions", "LargeClass")
public object DropMachine {
    /** A drop that has just been created at [at]: the first wake begins its announcement. */
    public fun initial(
        id: String,
        at: Long,
    ): DropState = DropState(id = id, since = at, createdAt = at, deadline = at)

    /**
     * One step: applies [input] and settles every phase that ends immediately. A step on an ended drop is a no-op.
     */
    public fun step(
        state: DropState,
        input: DropInput,
        ctx: MachineContext,
    ): StepResult {
        if (state.isEnded) return StepResult(state, emptyList(), null, emptyList())
        val out = Emitter(input.at)
        val moved = applyInput(state, input, ctx, out)
        val settled = settle(moved, input.at, ctx, out)
        return StepResult(settled, out.intents.toList(), nextWake(settled, ctx), out.journal.toList())
    }

    private fun applyInput(
        state: DropState,
        input: DropInput,
        ctx: MachineContext,
        out: Emitter,
    ): DropState =
        when (input) {
            // R-BRG-05: a wake by the guards, which also ends a lock that waited for them.
            is DropInput.Wake, is DropInput.GuardsDead -> {
                onWake(onGuards(state, input, ctx, out), input.at, ctx, out)
            }

            is DropInput.PlayersNear -> {
                onPlayersNear(state, input.players, input.at, ctx, out)
            }

            is DropInput.HoldProgress -> {
                onHoldProgress(state, input.player, input.deltaTicks, input.at, ctx, out)
            }

            is DropInput.HoldBroken -> {
                onHoldBroken(state, input.player, input.reason, input.at, ctx, out)
            }

            is DropInput.ContainerOpened -> {
                onContainerOpened(state, input.player, input.at, ctx, out)
            }

            is DropInput.ContainerClosed -> {
                state.copy(viewers = state.viewers - input.player)
            }

            is DropInput.TakeAttempt -> {
                onTakeAttempt(state, input, ctx, out)
            }

            is DropInput.ConditionsResult -> {
                onConditionsResult(state, input.id, input.value)
            }

            is DropInput.Command -> {
                if (input.stop) end(state, reasonOf(input.reason), input.at, ctx, out) else state
            }

            is DropInput.ChunkUnloaded -> {
                onChunkUnloaded(state, input.at, ctx, out)
            }

            is DropInput.ServerStopping -> {
                if (ctx.rules.persist) state else end(state, EndReason.SERVER_STOP, input.at, ctx, out)
            }
        }

    private fun reasonOf(reason: String?): EndReason =
        when {
            reason.isNullOrBlank() -> EndReason.CANCELLED
            reason.startsWith("despawn:") -> EndReason(reason)
            else -> EndReason(reason)
        }

    private fun onWake(
        state: DropState,
        now: Long,
        ctx: MachineContext,
        out: Emitter,
    ): DropState = settle(state, now, ctx, out)

    // A phase whose deadline has come changes the phase or ends the drop; the loop settles every immediate skip.
    @Suppress("LongMethod", "ReturnCount")
    private fun settle(
        start: DropState,
        now: Long,
        ctx: MachineContext,
        out: Emitter,
    ): DropState {
        var state = start
        repeat(MAX_SETTLE_STEPS) {
            val next =
                when (state.phase) {
                    DropPhase.SCHEDULED -> {
                        begin(state, now, ctx, out)
                    }

                    DropPhase.ANNOUNCED -> {
                        announceWake(state, now, ctx, out)
                    }

                    DropPhase.FALLING -> {
                        if (reached(state, now)) enterLanded(state, now, ctx, out) else state
                    }

                    DropPhase.LANDED -> {
                        landedWake(state, now, ctx, out)
                    }

                    DropPhase.OPENING -> {
                        if (reached(state, now)) end(state, EndReason.EXPIRED, now, ctx, out) else state
                    }

                    DropPhase.REVEALING -> {
                        revealWake(state, now, ctx, out)
                    }

                    DropPhase.OPEN -> {
                        if (reached(state, now)) end(state, EndReason.EXPIRED, now, ctx, out) else state
                    }

                    DropPhase.ENDED -> {
                        return state
                    }
                }
            if (next == state) return state
            state = next
        }
        return state
    }

    private fun reached(
        state: DropState,
        now: Long,
    ): Boolean = state.deadline != null && now >= state.deadline

    // R-DROP-01: scheduled first, then announce, falling and landed; a skipped phase never fires its events.
    private fun begin(
        state: DropState,
        now: Long,
        ctx: MachineContext,
        out: Emitter,
    ): DropState {
        out.fire("schedule", vars(state, now, ctx), now)
        val rules = ctx.rules
        return when {
            rules.announceEnabled && rules.announced > 0 -> enterAnnounced(state, now, ctx, out)
            rules.carrier == CarrierKind.APPEAR || rules.fall <= 0 -> enterLanded(state, now, ctx, out)
            else -> enterFalling(state, now, ctx, out)
        }
    }

    private fun enterAnnounced(
        state: DropState,
        now: Long,
        ctx: MachineContext,
        out: Emitter,
    ): DropState {
        out.transition(state.phase, DropPhase.ANNOUNCED, now)
        out.fire("announce", vars(state, now, ctx) + ("area" to ctx.facts.area), now)
        return state.copy(phase = DropPhase.ANNOUNCED, since = now, deadline = now + ctx.rules.announced)
    }

    @Suppress("ReturnCount")
    private fun announceWake(
        state: DropState,
        now: Long,
        ctx: MachineContext,
        out: Emitter,
    ): DropState {
        val deadline = state.deadline ?: return state
        val fired = state.countdownsFired.toMutableSet()
        ctx.countdownMarks
            .filter { it in 0L..ctx.rules.announced && it !in fired }
            .sortedDescending()
            .forEach { mark ->
                val due = deadline - mark
                if (now >= due) {
                    out.fire(
                        "countdown",
                        vars(state, now, ctx) + ("left" to (deadline - now).coerceAtLeast(0)),
                        now,
                        mapOf("at" to QDuration.ofMillis(mark)),
                    )
                    fired += mark
                }
            }
        val withCountdowns = state.copy(countdownsFired = fired.toSet())
        if (now < deadline) return withCountdowns
        if (withCountdowns.failedConditions.isNotEmpty()) {
            out.intent(Intent.Notify("cancelled", vars(withCountdowns, now, ctx)), now)
            return end(withCountdowns, EndReason.CONDITIONS_LOST, now, ctx, out)
        }
        return if (ctx.rules.carrier == CarrierKind.APPEAR || ctx.rules.fall <= 0) {
            enterLanded(withCountdowns, now, ctx, out)
        } else {
            enterFalling(withCountdowns, now, ctx, out)
        }
    }

    private fun enterFalling(
        state: DropState,
        now: Long,
        ctx: MachineContext,
        out: Emitter,
    ): DropState {
        out.transition(state.phase, DropPhase.FALLING, now)
        out.intent(Intent.SpawnCarrier, now)
        out.fire("fall_start", vars(state, now, ctx) + ("fall_time" to ctx.rules.fall), now)
        return state.copy(phase = DropPhase.FALLING, since = now, deadline = now + ctx.rules.fall)
    }

    // R-DROP-05: the lock ends first, the wait for an opener is measured from the landing.
    private fun enterLanded(
        state: DropState,
        now: Long,
        ctx: MachineContext,
        out: Emitter,
    ): DropState {
        out.transition(state.phase, DropPhase.LANDED, now)
        if (ctx.rules.carrier == CarrierKind.APPEAR) out.intent(Intent.SpawnCarrier, now)
        out.intent(Intent.Land, now)
        out.fire("land", vars(state, now, ctx) + ("loot_total" to ctx.lootTotal), now)
        val guarded = ctx.rules.lockUntilGuardsDead
        val unlocked = ctx.rules.lock == 0L && !guarded
        val waitEnd = now + ctx.rules.maxWait
        val deadline = if (unlocked || guarded) waitEnd else minOf(now + ctx.rules.lock, waitEnd)
        return state.copy(
            phase = DropPhase.LANDED,
            since = now,
            deadline = deadline,
            unlocked = unlocked,
        )
    }

    @Suppress("ReturnCount")
    private fun landedWake(
        state: DropState,
        now: Long,
        ctx: MachineContext,
        out: Emitter,
    ): DropState {
        val waitEnd = state.since + ctx.rules.maxWait
        if (now >= waitEnd) return end(state, EndReason.EXPIRED, now, ctx, out)
        if (!state.unlocked && !ctx.rules.lockUntilGuardsDead) {
            val lockEnd = state.since + ctx.rules.lock
            if (now >= lockEnd) {
                out.fire("unlock", vars(state, now, ctx), now)
                return state.copy(unlocked = true, deadline = waitEnd)
            }
        }
        return state
    }

    // The lock time still has to pass: the guards may die before it, or not be spawned at all.
    private fun onGuards(
        state: DropState,
        input: DropInput,
        ctx: MachineContext,
        out: Emitter,
    ): DropState {
        val now = input.at
        val waiting = input is DropInput.GuardsDead && state.phase == DropPhase.LANDED && !state.unlocked
        if (!waiting || now < state.since + ctx.rules.lock) return state
        out.fire("unlock", vars(state, now, ctx), now)
        return state.copy(unlocked = true)
    }

    private fun onContainerOpened(
        state: DropState,
        player: String,
        now: Long,
        ctx: MachineContext,
        out: Emitter,
    ): DropState =
        when {
            state.phase == DropPhase.LANDED && state.unlocked -> {
                when (ctx.rules.opening.mode) {
                    OpeningMode.NONE -> enterRevealing(state, player, now, ctx, out)
                    OpeningMode.HOLD -> enterOpening(state, player, now, ctx, out)
                    OpeningMode.CLICKS -> click(enterOpening(state, player, now, ctx, out), player, now, ctx, out)
                }
            }

            state.phase == DropPhase.OPENING && ctx.rules.opening.mode == OpeningMode.CLICKS -> {
                click(state, player, now, ctx, out)
            }

            // R-OPEN-04: with `contest: ignore` another player starts a hold of their own; the first to finish opens.
            state.phase == DropPhase.OPENING &&
                ctx.rules.opening.mode == OpeningMode.HOLD &&
                player !in state.holds -> {
                state.copy(holds = state.holds + (player to 0L))
            }

            state.phase == DropPhase.REVEALING || state.phase == DropPhase.OPEN -> {
                out.intent(Intent.OpenContainerFor(player), now)
                state.copy(viewers = state.viewers + player)
            }

            else -> {
                state
            }
        }

    private fun enterOpening(
        state: DropState,
        player: String,
        now: Long,
        ctx: MachineContext,
        out: Emitter,
    ): DropState {
        out.transition(state.phase, DropPhase.OPENING, now)
        out.fire("open_start", vars(state, now, ctx) + ("player" to player), now)
        val holds = if (ctx.rules.opening.mode == OpeningMode.HOLD) state.holds + (player to 0L) else state.holds
        return state.copy(
            phase = DropPhase.OPENING,
            since = now,
            deadline = now + ctx.rules.maxWait,
            holds = holds,
        )
    }

    @Suppress("ReturnCount")
    private fun onHoldProgress(
        state: DropState,
        player: String,
        deltaTicks: Long,
        now: Long,
        ctx: MachineContext,
        out: Emitter,
    ): DropState {
        if (state.phase != DropPhase.OPENING || ctx.rules.opening.mode != OpeningMode.HOLD) return state
        if (player !in state.holds) return state
        if (ctx.rules.opening.contest == CONTEST_PAUSE && state.nearby.size > 1) return state
        val time =
            ctx.rules.opening.time
                .coerceAtLeast(1)
        val elapsed = deltaTicks.coerceAtLeast(0) * MILLIS_PER_TICK
        val progress = (state.holds.getValue(player) + elapsed).coerceAtMost(time)
        val (withMarks, marks) = fireProgress(state, player, progress, time, now, ctx, out)
        out.intent(Intent.ShowHoldProgress(player, percent(progress, time)), now)
        val next =
            withMarks.copy(
                holds = withMarks.holds + (player to progress),
                progressMarks = withMarks.progressMarks + (player to marks),
            )
        return if (progress >= time) completeOpening(next, player, now, ctx, out) else next
    }

    @Suppress("ReturnCount")
    private fun onHoldBroken(
        state: DropState,
        player: String,
        reason: String,
        now: Long,
        ctx: MachineContext,
        out: Emitter,
    ): DropState {
        if (state.phase != DropPhase.OPENING || ctx.rules.opening.mode != OpeningMode.HOLD) return state
        if (player !in state.holds || reason !in ctx.rules.opening.breakOn) return state
        out.fire("open_break", vars(state, now, ctx) + ("player" to player) + ("reason" to reason), now)
        if (!ctx.rules.opening.reset) return state
        return state.copy(
            holds = state.holds + (player to 0L),
            progressMarks = state.progressMarks - player,
        )
    }

    private fun click(
        state: DropState,
        player: String,
        now: Long,
        ctx: MachineContext,
        out: Emitter,
    ): DropState {
        val opening = ctx.rules.opening
        val last = state.clicks[player]
        if (last != null && now - last.at < opening.minInterval) return state
        val total = opening.clicks.coerceAtLeast(1)
        val count = (last?.count ?: 0) + 1
        val progress = (count.toDouble() / total * opening.time).toLong().coerceAtMost(opening.time)
        val (withMarks, marks) = fireProgress(state, player, progress, opening.time, now, ctx, out)
        out.intent(Intent.ShowHoldProgress(player, percent(progress, opening.time)), now)
        val next =
            withMarks.copy(
                clicks = withMarks.clicks + (player to ClickState(now, count)),
                progressMarks = withMarks.progressMarks + (player to marks),
            )
        return if (count >= total) completeOpening(next, player, now, ctx, out) else next
    }

    private fun fireProgress(
        state: DropState,
        player: String,
        progress: Long,
        total: Long,
        now: Long,
        ctx: MachineContext,
        out: Emitter,
    ): Pair<DropState, Set<Int>> {
        val fired = state.progressMarks[player].orEmpty().toMutableSet()
        PROGRESS_MARKS.forEach { mark ->
            if (mark !in fired && progress.toDouble() * PERCENT >= mark * total.toDouble()) {
                out.fire(
                    "open_progress",
                    vars(state, now, ctx) + ("player" to player) + ("progress" to mark),
                    now,
                    mapOf("pct" to mark),
                )
                fired += mark
            }
        }
        return state to fired
    }

    private fun percent(
        progress: Long,
        total: Long,
    ): Int = (progress.toDouble() * PERCENT / total.coerceAtLeast(1)).toInt().coerceIn(0, PERCENT_MAX)

    private fun completeOpening(
        state: DropState,
        player: String,
        now: Long,
        ctx: MachineContext,
        out: Emitter,
    ): DropState = enterRevealing(state, player, now, ctx, out)

    // R-REV-01: the plan is turned into absolute moments once; every due item becomes a PutItem.
    private fun enterRevealing(
        state: DropState,
        player: String,
        now: Long,
        ctx: MachineContext,
        out: Emitter,
    ): DropState {
        out.transition(state.phase, DropPhase.REVEALING, now)
        out.intent(Intent.OpenContainerFor(player), now)
        out.fire("opened", vars(state, now, ctx) + ("opener" to player), now)
        val due = ctx.revealSteps.sortedBy { it.at }.map { now + it.at }
        val next =
            state.copy(
                phase = DropPhase.REVEALING,
                since = now,
                deadline = due.firstOrNull(),
                opener = player,
                revealDue = due,
                nextStep = 0,
                viewers = state.viewers + player,
            )
        return revealWake(next, now, ctx, out)
    }

    private fun revealWake(
        state: DropState,
        now: Long,
        ctx: MachineContext,
        out: Emitter,
    ): DropState {
        val steps = ctx.revealSteps.sortedBy { it.at }
        var current = state
        while (current.nextStep < steps.size &&
            current.revealDue.getOrElse(current.nextStep) { Long.MAX_VALUE } <= now
        ) {
            val step = steps[current.nextStep]
            out.intent(Intent.PutItem(step.slot, step.itemIndex), now)
            out.fire(
                "reveal",
                vars(current, now, ctx) +
                    ("item.name" to step.itemName) +
                    ("item.amount" to step.amount) +
                    ("item.rarity" to step.rarity) +
                    ("slot" to step.slot),
                now,
            )
            if (step.rarity in ctx.announceRarities) {
                out.fire(
                    "reveal_rare",
                    vars(current, now, ctx) +
                        ("item.name" to step.itemName) +
                        ("item.amount" to step.amount) +
                        ("item.rarity" to step.rarity) +
                        ("slot" to step.slot),
                    now,
                )
            }
            current =
                current.copy(
                    revealed = current.revealed + 1,
                    nextStep = current.nextStep + 1,
                    revealedSlots = current.revealedSlots + (step.slot to RevealedItem(step, now)),
                )
        }
        if (current.nextStep >= steps.size) {
            return when {
                ctx.lootTotal <= 0 -> end(current, EndReason.LOOTED, now, ctx, out)
                current.taken >= ctx.lootTotal -> end(current, EndReason.LOOTED, now, ctx, out)
                else -> enterOpen(current, now, ctx, out)
            }
        }
        current =
            current.copy(
                deadline = current.revealDue.getOrNull(current.nextStep),
            )
        return current
    }

    private fun enterOpen(
        state: DropState,
        now: Long,
        ctx: MachineContext,
        out: Emitter,
    ): DropState {
        out.transition(state.phase, DropPhase.OPEN, now)
        out.intent(Intent.Persist(dirty = true), now)
        return state.copy(phase = DropPhase.OPEN, since = now, deadline = now + ctx.rules.openTimeout)
    }

    @Suppress("ReturnCount")
    private fun onTakeAttempt(
        state: DropState,
        input: DropInput.TakeAttempt,
        ctx: MachineContext,
        out: Emitter,
    ): DropState {
        val player = input.player
        val slot = input.slot
        val now = input.at
        if (state.phase != DropPhase.REVEALING && state.phase != DropPhase.OPEN) {
            return deny(state, player, slot, REASON_LOCKED, now, ctx, out)
        }
        val item =
            state.revealedSlots[slot]
                ?: return deny(state, player, slot, REASON_EMPTY, now, ctx, out)
        // R-PROT-05: the limits are checked by the runtime, which knows the player's clicks; a refusal is a deny here.
        input.refused?.let { return deny(state, player, slot, it, now, ctx, out) }
        out.intent(Intent.AllowTake(player, slot), now)
        val next =
            state.copy(
                revealedSlots = state.revealedSlots - slot,
                taken = state.taken + 1,
                takenBy = state.takenBy + (player to (state.takenBy[player] ?: 0) + 1),
            )
        out.fire(
            "take",
            vars(next, now, ctx) +
                ("taker" to player) +
                ("item.name" to item.step.itemName) +
                ("item.amount" to item.step.amount) +
                ("item.rarity" to item.step.rarity) +
                ("reaction" to (now - item.revealedAt)),
            now,
        )
        return if (ctx.lootTotal > 0 && next.taken >= ctx.lootTotal) {
            end(next, EndReason.LOOTED, now, ctx, out)
        } else {
            next
        }
    }

    private fun deny(
        state: DropState,
        player: String,
        slot: Int,
        reason: String,
        now: Long,
        ctx: MachineContext,
        out: Emitter,
    ): DropState {
        out.intent(Intent.DenyTake(player, slot, reason), now)
        out.fire("deny", vars(state, now, ctx) + ("player" to player) + ("reason" to reason), now)
        return state
    }

    private fun onPlayersNear(
        state: DropState,
        players: Map<String, Double>,
        now: Long,
        ctx: MachineContext,
        out: Emitter,
    ): DropState {
        val radii = LinkedHashMap<Int, Set<String>>()
        ctx.playerRadii.forEach { radius ->
            radii[radius] = players.filterValues { it <= radius }.keys
        }
        ctx.playerRadii.forEach { radius ->
            val before = state.playersInRadii[radius].orEmpty()
            val after = radii[radius].orEmpty()
            (after - before).sorted().forEach { player ->
                out.fire(
                    "player_enter",
                    vars(state, now, ctx) + ("player" to player),
                    now,
                    mapOf("r" to radius),
                )
            }
            (before - after).sorted().forEach { player ->
                out.fire(
                    "player_leave",
                    vars(state, now, ctx) + ("player" to player),
                    now,
                    mapOf("r" to radius),
                )
            }
        }
        return state.copy(nearby = players, playersInRadii = radii)
    }

    private fun onConditionsResult(
        state: DropState,
        id: String,
        value: Boolean,
    ): DropState =
        if (value) {
            state.copy(failedConditions = state.failedConditions - id)
        } else {
            state.copy(failedConditions = state.failedConditions + id)
        }

    private fun onChunkUnloaded(
        state: DropState,
        now: Long,
        ctx: MachineContext,
        out: Emitter,
    ): DropState =
        if (ctx.rules.chunkUnloadDespawns) {
            end(state, EndReason.despawn("on_chunk_unload"), now, ctx, out)
        } else {
            state
        }

    // R-DROP-10: the event `end` always fires; `looted` and `despawn` fire first, cleanup is idempotent.
    private fun end(
        state: DropState,
        reason: EndReason,
        now: Long,
        ctx: MachineContext,
        out: Emitter,
    ): DropState {
        if (state.isEnded) return state
        out.transition(state.phase, DropPhase.ENDED, now)
        if (reason == EndReason.LOOTED) {
            out.fire("looted", vars(state, now, ctx) + ("takers.top3" to topTakers(state)), now)
        }
        if (reason.key.startsWith("despawn:")) {
            out.fire(
                "despawn",
                vars(state, now, ctx) + ("reason" to reason.key.substringAfter("despawn:")),
                now,
            )
        }
        out.fire("end", vars(state, now, ctx) + ("reason" to reason.key), now)
        out.intent(Intent.Cleanup, now)
        out.intent(Intent.End(reason), now)
        return state.copy(phase = DropPhase.ENDED, since = now, deadline = null, endReason = reason)
    }

    private fun topTakers(state: DropState): String =
        state.takenBy.entries
            .sortedByDescending { it.value }
            .take(TOP_TAKERS)
            .joinToString(", ") { "${it.key} (${it.value})" }

    private fun nextWake(
        state: DropState,
        ctx: MachineContext,
    ): Long? =
        when (state.phase) {
            DropPhase.ENDED, DropPhase.OPENING, DropPhase.OPEN, DropPhase.LANDED, DropPhase.FALLING -> {
                state.deadline
            }

            DropPhase.SCHEDULED -> {
                state.deadline
            }

            DropPhase.ANNOUNCED -> {
                val deadline = state.deadline
                if (deadline == null) {
                    null
                } else {
                    val nextCountdown =
                        ctx.countdownMarks
                            .filter { it in 0L..ctx.rules.announced && it !in state.countdownsFired }
                            .minOfOrNull { deadline - it }
                    listOfNotNull(deadline, nextCountdown).minOrNull()
                }
            }

            DropPhase.REVEALING -> {
                state.revealDue.getOrNull(state.nextStep) ?: state.deadline
            }
        }

    /** The variables of the drop context (DSL section 10) that events and substitutions may read. */
    private fun vars(
        state: DropState,
        now: Long,
        ctx: MachineContext,
    ): Map<String, Any> =
        mapOf(
            "drop.id" to state.id,
            "drop.type" to ctx.facts.typeId,
            "drop.tier" to ctx.facts.tier,
            "drop.age" to (now - state.createdAt).coerceAtLeast(0),
            "phase" to state.phase.key,
            "phase_age" to (now - state.since).coerceAtLeast(0),
            "viewers" to state.viewers.size,
            "nearby" to state.nearby.size,
            "loot_total" to ctx.lootTotal,
            "loot_revealed" to state.revealed,
            "loot_left" to (ctx.lootTotal - state.taken).coerceAtLeast(0),
            "opener" to (state.opener ?: ""),
            "caller" to ctx.facts.caller,
            "announce.precise" to ctx.facts.announcePrecise,
            "area" to ctx.facts.area,
        )

    private class Emitter(
        private val at: Long,
    ) {
        val intents: MutableList<Intent> = ArrayList()
        val journal: MutableList<JournalEntry> = ArrayList()

        fun intent(
            intent: Intent,
            at: Long,
        ) {
            intents += intent
            journal += JournalEntry(at, "intent", intent.toString())
        }

        fun fire(
            event: String,
            vars: Map<String, Any>,
            at: Long,
            args: Map<String, Any> = emptyMap(),
        ) {
            intent(Intent.FireEvent(event, vars, args), at)
            journal += JournalEntry(at, "event", event)
        }

        fun transition(
            from: DropPhase,
            to: DropPhase,
            at: Long,
        ) {
            intents += Intent.PhaseChanged(to)
            journal += JournalEntry(at, "phase", "${from.key} -> ${to.key}")
        }
    }

    private const val MAX_SETTLE_STEPS = 32
    private const val MILLIS_PER_TICK = 50L
    private const val TOP_TAKERS = 3
    private const val CONTEST_PAUSE = "pause"
    private const val REASON_LOCKED = "locked"
    private const val REASON_EMPTY = "empty"
    private const val PERCENT = 100.0
    private const val PERCENT_MAX = 100
    private val PROGRESS_MARKS = listOf(25, 50, 75)
}

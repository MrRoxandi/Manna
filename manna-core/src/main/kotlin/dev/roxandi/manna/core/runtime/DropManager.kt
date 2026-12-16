// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.core.runtime

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.core.container.LootItem
import dev.roxandi.manna.core.container.LootPreparer
import dev.roxandi.manna.core.container.PreparedLoot
import dev.roxandi.manna.core.storage.AuditRow
import dev.roxandi.manna.core.storage.Carried
import dev.roxandi.manna.core.storage.DailyStats
import dev.roxandi.manna.core.storage.DropPoint
import dev.roxandi.manna.core.storage.DropStore
import dev.roxandi.manna.core.storage.LootMark
import dev.roxandi.manna.core.storage.StoredDrop
import dev.roxandi.manna.core.storage.Taken
import dev.roxandi.manna.engine.content.MannaDiagnosticCode
import dev.roxandi.manna.engine.domain.DropType
import dev.roxandi.manna.engine.domain.Leftover
import dev.roxandi.manna.engine.machine.DropInput
import dev.roxandi.manna.engine.machine.DropMachine
import dev.roxandi.manna.engine.machine.DropPhase
import dev.roxandi.manna.engine.machine.DropRestore
import dev.roxandi.manna.engine.machine.DropState
import dev.roxandi.manna.engine.machine.EndReason
import dev.roxandi.manna.engine.machine.Intent
import dev.roxandi.manna.engine.machine.MachineContext
import dev.roxandi.manna.engine.machine.RevealStep
import dev.roxandi.manna.engine.machine.RevealedItem
import dev.roxandi.manna.engine.machine.StepResult
import dev.roxandi.manna.engine.schedule.ScheduleEngine
import dev.roxandi.quill.actions.HandlerSet
import dev.roxandi.quill.core.Clock
import java.time.Instant
import java.time.LocalDate
import java.util.logging.Logger

/** One active drop: the compiled type it was born with (R-DROP-09) and its current state. */
internal class ActiveDrop(
    val id: DropId,
    val type: DropType,
    context: MachineContext,
    val typeHash: Long,
    val point: DropPoint,
    val seed: Long,
    val caller: String,
    state: DropState,
) {
    var state: DropState = state
        internal set

    /** The machine's view of the type, with the loot total and the reveal steps once the loot is rolled. */
    var context: MachineContext = context
        internal set

    /** The rolled loot and its plan, null until the drop lands (R-LOOT-01). */
    var loot: PreparedLoot? = null
        private set

    /** Who took each loot index and when (R-PROT-06). */
    val takenBy: MutableMap<Int, Taken> = HashMap()

    /** The reservations in flight, by loot index: a slot has one winner and one delivery (S-05). */
    private val reserved = HashMap<Int, String>()
    private var tokens = 0L

    /** The `on:` handlers of the type the drop was born with; set when a reload hands the drop to a new core. */
    var handlers: HandlerSet? = null

    /** `/manna stop --keep-loot`: the rest carries over whatever the type says (DSL section 16). */
    var keepLoot: Boolean = false

    /** Puts the rolled [prepared] loot in the drop and its machine. */
    fun prepare(prepared: PreparedLoot) {
        loot = prepared
        context = context.copy(lootTotal = prepared.items.size, revealSteps = prepared.steps)
    }

    /** The token of the delivery that reserved [index], or null when it is free. */
    fun reservedBy(index: Int): String? = reserved[index]

    /** Reserves [index] for one delivery; a second request for the same index gets null (S-05). */
    fun reserve(index: Int): String? {
        if (index in takenBy || index in reserved) return null
        val token = "${id.value}:${tokens++}"
        reserved[index] = token
        return token
    }

    /** Applies the one confirmation of [token]; a stale token changes nothing. */
    fun confirm(
        index: Int,
        token: String,
    ): Boolean {
        if (reserved[index] != token) return false
        reserved -= index
        return true
    }

    fun release(
        index: Int,
        token: String,
    ) {
        if (reserved[index] == token) reserved -= index
    }

    /** The reserved entries are still owed to a player: the sweep keeps them out of the leftover. */
    fun pending(): Set<Int> = reserved.keys

    /** Puts [step] back after a delivery that never reached the player (S-05). */
    fun restoreSlot(
        step: RevealStep,
        revealedAt: Long,
        player: String,
    ) {
        state =
            state.copy(
                revealedSlots = state.revealedSlots + (step.slot to RevealedItem(step, revealedAt)),
                taken = (state.taken - 1).coerceAtLeast(0),
                takenBy =
                    (state.takenBy[player] ?: 0).let { count ->
                        if (count <= 1) state.takenBy - player else state.takenBy + (player to count - 1)
                    },
            )
    }

    fun stored(savedAt: Long): StoredDrop =
        StoredDrop(
            state = state,
            typeId = type.id,
            typeHash = typeHash,
            point = point,
            seed = seed,
            caller = caller,
            savedAt = savedAt,
            endedAt = if (state.isEnded) savedAt else null,
            loot = loot?.items,
            takenBy = HashMap(takenBy),
        )
}

/** What [DropManager.create] did. */
internal sealed interface CreateResult {
    data class Created(
        val drop: ActiveDrop,
    ) : CreateResult

    data class Refused(
        val reason: String,
    ) : CreateResult
}

/** What the end of a drop hands to the world and the storage (R-DESP-03, R-DESP-05). */
internal interface DropHooks {
    /** Throws [items] on the ground at the crate (`leftover: drop_ground`). */
    fun ground(
        drop: ActiveDrop,
        items: List<LootItem>,
    ) = Unit

    /** Marks loot rows of ended drops as gone. */
    fun marks(marks: List<LootMark>) = Unit

    fun stats(stats: DailyStats) = Unit

    /** A `when` of the loot of [drop], in the drop context (R-LOOT-03); false without the server. */
    fun condition(
        drop: ActiveDrop,
        text: String,
    ): Boolean = false
}

/** How the manager reaches a compiled type: its machine context and the hash of its tree (R-DROP-09). */
internal interface TypeCatalog {
    fun type(id: String): DropType?

    fun context(type: DropType): MachineContext

    fun hash(type: DropType): Long
}

/**
 * The active drops of the server (ARCHITECTURE section 6): it creates them under `limits.max_active` (R-PERF-02),
 * steps their machines, keeps their deadlines in the [deadlines] wheel and writes them through the [store]. Called on
 * the main thread only.
 */
@Suppress("LongParameterList", "TooManyFunctions") // the one owner of the active drops answers every question on them
internal class DropManager(
    private val clock: Clock,
    private val deadlines: DeadlineWheel<DropId>,
    private val store: DropStore,
    private val catalog: TypeCatalog,
    private val applier: IntentApplier,
    private val maxActive: Int,
    private val logger: Logger,
    private val preparer: LootPreparer = LootPreparer(emptyMap()),
    private val checks: SpreadChecks<DropId>? = null,
    private val hooks: DropHooks = object : DropHooks {},
    /** The single writer check: every entry point that changes a drop must be on the coordinator thread. */
    private val owner: () -> Boolean = { true },
    private val events: PaperDropEvents? = null,
) {
    private val carried = HashMap<String, MutableList<Carried>>()

    private val active = LinkedHashMap<DropId, ActiveDrop>()
    private val lastEnded = HashMap<String, Long>()
    private var lootedDay: LocalDate? = null
    private val lootedToday = HashMap<String, Int>()
    private var lastLimitWarn: Long? = null

    val size: Int get() = active.size

    val drops: Collection<ActiveDrop> get() = active.values

    fun find(id: DropId): ActiveDrop? = active[id]

    /** Creates a drop of [type] at [point] for [caller] and starts it, unless a limit forbids it. */
    fun create(
        type: DropType,
        point: DropPoint,
        caller: String,
        skipAnnounce: Boolean = false,
        pay: () -> Boolean = { true },
    ): CreateResult {
        requireOwner()
        val now = clock.nowMillis
        refusal(type, now)?.let { return CreateResult.Refused(it) }
        val id = newId(type.id, now)
        // R-TIME-03: the stream of a drop comes from its id, so a restart draws the same loot and plan.
        val seed = ScheduleEngine.fnv1a("drop:${id.value}")
        val drop =
            ActiveDrop(
                id = id,
                type = type,
                context =
                    catalog.context(type).let {
                        if (skipAnnounce) it.copy(rules = it.rules.copy(announceEnabled = false)) else it
                    },
                typeHash = catalog.hash(type),
                point = point,
                seed = seed,
                caller = caller,
                state = DropMachine.initial(id.value, now),
            )
        val blocked =
            if (events?.createAllowed(drop) == false) "cancelled by an addon" else refusal(type, now)
        return when {
            blocked != null -> CreateResult.Refused(blocked)
            !pay() -> CreateResult.Refused("payment failed")
            else -> activate(drop, now)
        }
    }

    private fun activate(
        drop: ActiveDrop,
        now: Long,
    ): CreateResult {
        val id = drop.id
        active[id] = drop
        checks?.add(id)
        hooks.stats(DailyStats(day(now), drop.type.id, spawned = 1))
        events?.created(drop)
        if (active[id] === drop) step(drop, DropInput.Wake(now))
        return CreateResult.Created(drop)
    }

    /** The deadline of [id] has come. */
    fun wake(id: DropId) {
        active[id]?.let { step(it, DropInput.Wake(clock.nowMillis)) }
    }

    /** Feeds [input] to the machine of [id]; an unknown or ended drop ignores it. */
    fun input(
        id: DropId,
        input: DropInput,
    ): StepResult? = active[id]?.let { step(it, input) }

    /** Writes [id] now, after a confirmed take (R-PERS-01). */
    fun save(id: DropId) {
        val drop = active[id] ?: return
        store.saveNow(drop.stored(clock.nowMillis))
    }

    /** Ends [id] with [reason], as `/manna stop` does; [keepLoot] carries the rest over. */
    fun stop(
        id: DropId,
        reason: String? = null,
        keepLoot: Boolean = false,
    ): StepResult? {
        active[id]?.keepLoot = keepLoot
        return input(id, DropInput.Command(stop = true, reason = reason, at = clock.nowMillis))
    }

    /** Sees every step of every drop: `/manna debug <id>`. */
    var trace: ((ActiveDrop, DropInput, StepResult) -> Unit)? = null

    /**
     * Brings back the drops stored before a restart (R-PERS-02, R-PERS-03). A drop whose type is gone from the config
     * cannot run and ends with `error`; its loot rows stay in the database.
     */
    fun restore(
        stored: List<StoredDrop>,
        pinned: Map<String, ActiveDrop> = emptyMap(),
    ) {
        requireOwner()
        val now = clock.nowMillis
        stored.forEach { saved ->
            // R-DROP-09: a drop of a reload keeps the type it was born with, even one the content no longer has.
            val pin = pinned[saved.state.id]
            val type = pin?.type ?: catalog.type(saved.typeId)
            if (type == null) {
                logger.warning("drop ${saved.state.id}: type ${saved.typeId} no longer exists; it ends with error")
                val ended = saved.state.copy(phase = DropPhase.ENDED, endReason = EndReason.ERROR)
                store.saveNow(saved.copy(state = ended, savedAt = now, endedAt = now))
                return@forEach
            }
            if (pin == null && catalog.hash(type) != saved.typeHash) {
                logger.info(
                    "drop ${saved.state.id}: type ${type.id} changed while the server was off; it uses the new one",
                )
            }
            val context = pin?.context ?: catalog.context(type)
            val drop =
                ActiveDrop(
                    id = DropId(saved.state.id),
                    type = type,
                    context = context,
                    typeHash = pin?.typeHash ?: catalog.hash(type),
                    point = saved.point,
                    seed = saved.seed,
                    caller = saved.caller,
                    state = DropRestore.restore(saved.state, saved.savedAt, now, context.rules),
                )
            drop.handlers = pin?.handlers
            saved.loot?.let { drop.prepare(preparer.plan(type, drop.seed, it)) }
            drop.takenBy += saved.takenBy
            active[drop.id] = drop
            checks?.add(drop.id)
            // The first tick wakes it, and the machine says when it wants the next wake (countdowns included).
            deadlines.schedule(drop.id, now)
            store.save(drop.stored(now))
        }
    }

    /** The entries left by ended drops of `carry_over` types, read at start (R-DESP-03). */
    fun carry(left: Map<String, List<Carried>>) {
        left.forEach { (typeId, items) ->
            if (catalog.type(typeId)?.leftover == Leftover.CARRY_OVER) carried.getOrPut(typeId) { ArrayList() } += items
        }
    }

    /**
     * The server stops (ARCHITECTURE 3.3): a drop with `persist: false` ends with `server_stop` (R-PERS-05), every
     * other one is written as it is.
     */
    fun stopAll() {
        requireOwner()
        val now = clock.nowMillis
        active.values.toList().forEach { drop ->
            if (drop.type.persist) store.save(drop.stored(now)) else step(drop, DropInput.ServerStopping(now))
        }
        store.flush()
    }

    /** The counters a snapshot of the world reads. */
    fun counts(): DropCounts {
        rollLootedDay()
        return DropCounts(
            activeByType = active.values.groupingBy { it.type.id }.eachCount(),
            activeByWorld = active.values.groupingBy { it.point.world }.eachCount(),
            lastEndedAt = HashMap(lastEnded),
            lootedToday = HashMap(lootedToday),
        )
    }

    private fun refusal(
        type: DropType,
        now: Long,
    ): String? {
        val typeLimit = type.limits.maxActive
        val cooldown = type.limits.cooldown.millis
        val last = lastEnded[type.id]
        return when {
            active.size >= maxActive -> {
                warnLimit(now)
                "${MannaDiagnosticCode.PERF_MAX_ACTIVE.id}: limits.max_active $maxActive reached"
            }

            typeLimit != null && active.values.count { it.type.id == type.id } >= typeLimit -> {
                "limits.max_active $typeLimit of ${type.id} reached"
            }

            cooldown > 0 && last != null && now - last < cooldown -> {
                "the cooldown of ${type.id} is not over"
            }

            else -> {
                null
            }
        }
    }

    private fun warnLimit(now: Long) {
        val last = lastLimitWarn
        if (last != null && now - last < WARN_EVERY_MILLIS) return
        lastLimitWarn = now
        logger.warning(
            "${MannaDiagnosticCode.PERF_MAX_ACTIVE.id}: limits.max_active $maxActive is reached; " +
                "new drops are not created",
        )
    }

    private fun step(
        drop: ActiveDrop,
        input: DropInput,
    ): StepResult {
        requireOwner()
        val previous = drop.state
        val before = previous.phase
        val hadLoot = drop.loot != null
        val planned = DropMachine.step(previous, input, drop.context)
        val veto = Intent.SpawnCarrier in planned.intents && events?.carrierAllowed(drop) == false
        if (drop.state !== previous) return StepResult(drop.state, emptyList(), null, emptyList())
        val result =
            if (veto) {
                DropMachine.step(previous, DropInput.Command(stop = true, reason = null, at = input.at), drop.context)
            } else {
                rollIfLanding(drop, input, planned)
            }
        drop.state = result.state
        applier.apply(drop, result.intents)
        trace?.invoke(drop, input, result)
        val now = input.at
        if (result.state.isEnded) {
            finish(drop, now)
        } else {
            deadlines.schedule(drop.id, result.nextWakeAt)
        }
        if (drop.type.persist) {
            store.audit(result.journal.map { AuditRow(drop.id.value, null, it.kind, it.detail, it.at) })
            val urgent =
                result.state.phase != before || result.intents.any { it is Intent.Persist && it.dirty }
            if (urgent) store.saveNow(drop.stored(now)) else store.save(drop.stored(now))
        }
        if (!hadLoot && drop.loot != null) events?.rolled(drop)
        events?.accepted(drop, result.intents)
        return result
    }

    // R-LOOT-01: the loot is rolled when the drop lands, so `land` sees its total; the machine is pure, so a step that
    // lands is run again with the rolled loot.
    private fun rollIfLanding(
        drop: ActiveDrop,
        input: DropInput,
        result: StepResult,
    ): StepResult {
        val lands = drop.state.phase < DropPhase.LANDED && result.state.phase in DropPhase.LANDED..DropPhase.OPEN
        if (drop.loot != null || !lands) return result
        val rolled = preparer.roll(drop.type, drop.seed, drop.point) { hooks.condition(drop, it) }
        drop.prepare(preparer.plan(drop.type, drop.seed, rolled + carriedInto(drop, rolled.size)))
        return DropMachine.step(drop.state, input, drop.context)
    }

    // R-DESP-03, S-08: the rest of earlier drops joins the queue once; their rows are marked so no start reads them
    // again.
    private fun carriedInto(
        drop: ActiveDrop,
        from: Int,
    ): List<LootItem> {
        val left = carried.remove(drop.type.id).orEmpty().filter { it.item != null }
        if (left.isEmpty()) return emptyList()
        val now = clock.nowMillis
        hooks.marks(left.map { LootMark(it.dropId, it.item!!.index, Taken("$GONE_CARRIED${drop.id.value}", now)) })
        return left.mapIndexed { offset, carried -> carried.item!!.copy(index = from + offset, owner = null) }
    }

    private fun finish(
        drop: ActiveDrop,
        now: Long,
    ) {
        active.remove(drop.id)
        deadlines.cancel(drop.id)
        checks?.remove(drop.id)
        lastEnded[drop.type.id] = now
        val reason = drop.state.endReason
        if (reason == EndReason.LOOTED) {
            rollLootedDay()
            lootedToday.merge(drop.type.id, 1, Int::plus)
        }
        leftover(drop, now)
        hooks.stats(
            DailyStats(
                day = day(now),
                typeId = drop.type.id,
                looted = if (reason == EndReason.LOOTED) 1 else 0,
                expired = if (reason == EndReason.EXPIRED) 1 else 0,
                itemsTaken = drop.takenBy.values.count { !it.player.startsWith(GONE) } + drop.pending().size,
            ),
        )
    }

    // R-DESP-03: what was not taken is discarded, thrown on the ground or kept for the next drop of the type. A drop
    // that ended before it landed has no loot yet (R-DESP-04).
    private fun leftover(
        drop: ActiveDrop,
        now: Long,
    ) {
        val left =
            drop.loot
                ?.items
                .orEmpty()
                .filter { it.index !in drop.takenBy && it.index !in drop.pending() }
        if (left.isEmpty()) return
        when (if (drop.keepLoot) Leftover.CARRY_OVER else drop.type.leftover) {
            Leftover.DISCARD -> {
                left.forEach { drop.takenBy[it.index] = Taken(GONE_DISCARDED, now) }
            }

            Leftover.DROP_GROUND -> {
                hooks.ground(drop, left.filter { it.reward == null }) // a reward is no item to throw
                left.forEach { drop.takenBy[it.index] = Taken(GONE_GROUND, now) }
            }

            Leftover.CARRY_OVER -> {
                carried.getOrPut(drop.type.id) { ArrayList() } += left.map { Carried(drop.id.value, it) }
            }
        }
    }

    private fun day(now: Long): String =
        Instant
            .ofEpochMilli(now)
            .atZone(clock.zone)
            .toLocalDate()
            .toString()

    // The counter of `looted_today` starts again at midnight in the zone of the clock.
    private fun rollLootedDay() {
        val today = Instant.ofEpochMilli(clock.nowMillis).atZone(clock.zone).toLocalDate()
        if (today != lootedDay) {
            lootedDay = today
            lootedToday.clear()
        }
    }

    private fun requireOwner() {
        check(owner()) { "DropManager state must change only on the coordinator thread" }
    }

    private fun newId(
        typeId: String,
        now: Long,
    ): DropId {
        val base = "$typeId-${now.toString(RADIX)}"
        var id = DropId(base)
        var suffix = 1
        while (id in active) id = DropId("$base-${suffix++}")
        return id
    }

    internal companion object {
        const val RADIX = 36
        const val WARN_EVERY_MILLIS = 60_000L

        /** A taker no player can have: the entry left the drop another way. */
        const val GONE = "#"
        const val GONE_DISCARDED = "#discard"
        const val GONE_GROUND = "#ground"
        const val GONE_CARRIED = "#carry:"
    }
}

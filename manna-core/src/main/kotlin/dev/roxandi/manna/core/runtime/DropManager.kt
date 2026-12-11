package dev.roxandi.manna.core.runtime

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.core.container.LootPreparer
import dev.roxandi.manna.core.container.PreparedLoot
import dev.roxandi.manna.core.storage.AuditRow
import dev.roxandi.manna.core.storage.DropPoint
import dev.roxandi.manna.core.storage.DropStore
import dev.roxandi.manna.core.storage.StoredDrop
import dev.roxandi.manna.core.storage.Taken
import dev.roxandi.manna.engine.content.MannaDiagnosticCode
import dev.roxandi.manna.engine.domain.DropType
import dev.roxandi.manna.engine.machine.DropInput
import dev.roxandi.manna.engine.machine.DropMachine
import dev.roxandi.manna.engine.machine.DropPhase
import dev.roxandi.manna.engine.machine.DropRestore
import dev.roxandi.manna.engine.machine.DropState
import dev.roxandi.manna.engine.machine.EndReason
import dev.roxandi.manna.engine.machine.Intent
import dev.roxandi.manna.engine.machine.MachineContext
import dev.roxandi.manna.engine.machine.StepResult
import dev.roxandi.manna.engine.schedule.ScheduleEngine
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

    /** Puts the rolled [prepared] loot in the drop and its machine. */
    fun prepare(prepared: PreparedLoot) {
        loot = prepared
        context = context.copy(lootTotal = prepared.items.size, revealSteps = prepared.steps)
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
) {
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
    ): CreateResult {
        val now = clock.nowMillis
        refusal(type, now)?.let { return CreateResult.Refused(it) }
        val id = newId(type.id, now)
        // R-TIME-03: the stream of a drop comes from its id, so a restart draws the same loot and plan.
        val seed = ScheduleEngine.fnv1a("drop:${id.value}")
        val drop =
            ActiveDrop(
                id = id,
                type = type,
                context = catalog.context(type),
                typeHash = catalog.hash(type),
                point = point,
                seed = seed,
                caller = caller,
                state = DropMachine.initial(id.value, now),
            )
        active[id] = drop
        step(drop, DropInput.Wake(now))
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

    /** Ends [id] with [reason], as `/manna stop` does. */
    fun stop(
        id: DropId,
        reason: String? = null,
    ): StepResult? = input(id, DropInput.Command(stop = true, reason = reason, at = clock.nowMillis))

    /**
     * Brings back the drops stored before a restart (R-PERS-02, R-PERS-03). A drop whose type is gone from the config
     * cannot run and ends with `error`; its loot rows stay in the database.
     */
    fun restore(stored: List<StoredDrop>) {
        val now = clock.nowMillis
        stored.forEach { saved ->
            val type = catalog.type(saved.typeId)
            if (type == null) {
                logger.warning("drop ${saved.state.id}: type ${saved.typeId} no longer exists; it ends with error")
                val ended = saved.state.copy(phase = DropPhase.ENDED, endReason = EndReason.ERROR)
                store.saveNow(saved.copy(state = ended, savedAt = now, endedAt = now))
                return@forEach
            }
            if (catalog.hash(type) != saved.typeHash) {
                logger.info(
                    "drop ${saved.state.id}: type ${type.id} changed while the server was off; it uses the new one",
                )
            }
            val context = catalog.context(type)
            val drop =
                ActiveDrop(
                    id = DropId(saved.state.id),
                    type = type,
                    context = context,
                    typeHash = catalog.hash(type),
                    point = saved.point,
                    seed = saved.seed,
                    caller = saved.caller,
                    state = DropRestore.restore(saved.state, saved.savedAt, now, context.rules),
                )
            saved.loot?.let { drop.prepare(preparer.plan(type, drop.seed, it)) }
            drop.takenBy += saved.takenBy
            active[drop.id] = drop
            // The first tick wakes it, and the machine says when it wants the next wake (countdowns included).
            deadlines.schedule(drop.id, now)
            store.save(drop.stored(now))
        }
    }

    /**
     * The server stops (ARCHITECTURE 3.3): a drop with `persist: false` ends with `server_stop` (R-PERS-05), every
     * other one is written as it is.
     */
    fun stopAll() {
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
        val before = drop.state.phase
        val result = rollIfLanding(drop, input)
        drop.state = result.state
        applier.apply(drop, result.intents)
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
        return result
    }

    // R-LOOT-01: the loot is rolled when the drop lands, so `land` sees its total; the machine is pure, so a step that
    // lands is run again with the rolled loot.
    private fun rollIfLanding(
        drop: ActiveDrop,
        input: DropInput,
    ): StepResult {
        val result = DropMachine.step(drop.state, input, drop.context)
        val lands = drop.state.phase < DropPhase.LANDED && result.state.phase in DropPhase.LANDED..DropPhase.OPEN
        if (drop.loot != null || !lands) return result
        drop.prepare(preparer.plan(drop.type, drop.seed, preparer.roll(drop.type, drop.seed)))
        return DropMachine.step(drop.state, input, drop.context)
    }

    private fun finish(
        drop: ActiveDrop,
        now: Long,
    ) {
        active.remove(drop.id)
        deadlines.cancel(drop.id)
        lastEnded[drop.type.id] = now
        if (drop.state.endReason == EndReason.LOOTED) {
            rollLootedDay()
            lootedToday.merge(drop.type.id, 1, Int::plus)
        }
    }

    // The counter of `looted_today` starts again at midnight in the zone of the clock.
    private fun rollLootedDay() {
        val today = Instant.ofEpochMilli(clock.nowMillis).atZone(clock.zone).toLocalDate()
        if (today != lootedDay) {
            lootedDay = today
            lootedToday.clear()
        }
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

    private companion object {
        const val RADIX = 36
        const val WARN_EVERY_MILLIS = 60_000L
    }
}

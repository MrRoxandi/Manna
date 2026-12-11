package dev.roxandi.manna.core.runtime

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.core.carrier.CarrierWorld
import dev.roxandi.manna.core.carrier.Carriers
import dev.roxandi.manna.core.carrier.PaperCarrierWorld
import dev.roxandi.manna.core.container.ContainerHost
import dev.roxandi.manna.core.container.LootItem
import dev.roxandi.manna.core.container.LootItems
import dev.roxandi.manna.core.container.LootPreparer
import dev.roxandi.manna.core.container.RewardRunner
import dev.roxandi.manna.core.container.VirtualContainers
import dev.roxandi.manna.core.opening.OpeningHost
import dev.roxandi.manna.core.opening.Openings
import dev.roxandi.manna.core.storage.AuditRow
import dev.roxandi.manna.core.storage.Carried
import dev.roxandi.manna.core.storage.DailyStats
import dev.roxandi.manna.core.storage.DropPoint
import dev.roxandi.manna.core.storage.DropStore
import dev.roxandi.manna.core.storage.LootMark
import dev.roxandi.manna.core.storage.MannaDatabase
import dev.roxandi.manna.core.storage.StoredDrop
import dev.roxandi.manna.engine.domain.DropType
import dev.roxandi.manna.engine.domain.MannaSnapshot
import dev.roxandi.manna.engine.machine.DropInput
import dev.roxandi.manna.engine.machine.StepResult
import dev.roxandi.manna.engine.schedule.ScheduleEngine
import dev.roxandi.manna.engine.schedule.ScheduleState
import dev.roxandi.manna.engine.schedule.SpawnRequest
import dev.roxandi.manna.engine.schedule.toEngine
import dev.roxandi.quill.actions.HandlerSet
import dev.roxandi.quill.core.Clock
import dev.roxandi.quill.core.MILLIS_PER_TICK
import org.bukkit.Location
import org.bukkit.plugin.Plugin
import java.time.Instant

/** Chooses the point of a new drop of a type for a caller; null when there is none (the providers come in P1-09). */
internal fun interface PointSource {
    fun pick(
        type: DropType,
        caller: String,
    ): DropPoint?
}

/**
 * The runtime of one enabled plugin (ARCHITECTURE 3.2.5): the heartbeat, the drops, their storage and the schedules
 * that create them, all on one compiled [snapshot]. Main thread only, except the storage thread inside [store].
 */
@Suppress("LongParameterList")
internal class MannaCore(
    private val plugin: Plugin,
    private val snapshot: MannaSnapshot,
    handlers: Map<String, HandlerSet>,
    database: MannaDatabase,
    private val clock: Clock,
    restartAt: () -> Instant?,
    private val points: PointSource = PointSource { _, _ -> null },
    applier: IntentApplier = IntentApplier.logging(plugin.logger),
    load: LoadMeter = LoadMeter.of(plugin.server),
    carrierWorld: CarrierWorld = PaperCarrierWorld(plugin),
    rewards: RewardRunner =
        RewardRunner { drop, taker, actions ->
            plugin.logger.info("drop ${drop.id}: ${taker.name} took a reward; its actions run with P1-08: $actions")
        },
) {
    private val logger = plugin.logger
    private val config = snapshot.config
    val store = DropStore(database, logger)
    private val flushTicks = (config.storage.flush.ticks).coerceAtLeast(1)

    val carriers =
        Carriers(plugin.server, carrierWorld, clock, logger, isActive = { manager.find(DropId(it)) != null })

    private val scheduler = PaperDropScheduler(plugin)

    val containers =
        VirtualContainers(
            server = plugin.server,
            host =
                object : ContainerHost {
                    override fun drop(id: DropId): ActiveDrop? = manager.find(id)

                    override fun input(
                        id: DropId,
                        input: DropInput,
                    ): StepResult? = manager.input(id, input)

                    override fun audit(row: AuditRow) = store.audit(listOf(row))

                    override fun later(
                        location: Location,
                        ticks: Long,
                        task: () -> Unit,
                    ) {
                        scheduler.runAtLater(location, ticks, task)
                    }
                },
            clock = clock,
            rewards = rewards,
        )

    val runtime: MannaRuntime =
        MannaRuntime(
            scheduler = scheduler,
            clock = clock,
            budget = TickBudget(config.softLimit, clock, logger::warning),
            logger = logger,
            load = load,
            checkPeriodTicks =
                config.checks.period.ticks
                    .toInt()
                    .coerceAtLeast(1),
            wake = { manager.wake(it) },
            check = { checks.check(it) },
            onTick = ::periodic,
            visuals = carriers::visuals,
        )

    val manager: DropManager =
        DropManager(
            clock = clock,
            deadlines = runtime.deadlines,
            store = store,
            catalog = SnapshotCatalog(snapshot, handlers),
            applier = { drop, intents ->
                carriers.apply(drop, intents)
                containers.apply(drop, intents)
                openings.apply(drop, intents)
                applier.apply(drop, intents)
            },
            maxActive = config.maxActive,
            logger = logger,
            preparer = LootPreparer(snapshot.loot),
            checks = runtime.checks,
            hooks =
                object : DropHooks {
                    override fun ground(
                        drop: ActiveDrop,
                        items: List<LootItem>,
                    ) {
                        val world = plugin.server.getWorld(drop.point.world) ?: return
                        val at = Location(world, drop.point.x + HALF, drop.point.y + HALF, drop.point.z + HALF)
                        items.forEach { world.dropItem(at, LootItems.released(LootItems.stack(drop.id.value, it))) }
                    }

                    override fun marks(marks: List<LootMark>) {
                        store.write("loot marks") { it.markLoot(marks) }
                    }

                    override fun stats(stats: DailyStats) {
                        store.write("stats") { it.addStats(listOf(stats)) }
                    }
                },
        )

    internal val checks = DropChecks(plugin.server, manager, clock)

    internal val openings =
        Openings(
            plugin.server,
            object : OpeningHost {
                override val drops get() = manager.drops

                override fun drop(id: DropId) = manager.find(id)

                override fun input(
                    id: DropId,
                    input: DropInput,
                ) = manager.input(id, input)
            },
            clock,
        )

    private val facts = FactsCollector(plugin.server, clock, serverRandom(), load, restartAt)

    val schedules =
        ScheduleRunner(
            engine = ScheduleEngine(clock, serverRandom(), config.checks.schedulePoll.millis, ScheduleRunner.CHECKS),
            defs =
                snapshot.schedules.values.filter { it.enabled }.map {
                    it.toEngine(
                        config.checks.schedulePoll.millis,
                    )
                },
            clock = clock,
            facts = { facts.collect(manager.counts()) },
            spawn = ::spawn,
            save = { store.saveSchedules(it) },
        )

    /** Restores what the database held and starts the heartbeat (R-PERS-02, R-SCH-09). */
    fun start(
        drops: List<StoredDrop>,
        scheduleStates: Map<String, ScheduleState>,
        carried: Map<String, List<Carried>> = emptyMap(),
    ) {
        manager.restore(drops)
        manager.carry(carried)
        carriers.restore(manager.drops)
        plugin.server.pluginManager.registerEvents(carriers, plugin)
        plugin.server.pluginManager.registerEvents(containers, plugin)
        plugin.server.pluginManager.registerEvents(checks, plugin)
        plugin.server.pluginManager.registerEvents(openings, plugin)
        schedules.start(scheduleStates)
        runtime.start()
    }

    /** Stops the heartbeat, writes every drop and closes the storage within [timeoutMillis] (ARCHITECTURE 3.3). */
    fun stop(timeoutMillis: Long = STOP_TIMEOUT_MILLIS) {
        runtime.stop()
        manager.stopAll()
        containers.clear()
        openings.clear()
        carriers.clear()
        store.saveSchedules(schedules.states)
        store.close(timeoutMillis)
    }

    /** Creates a drop for a firing; without a point the firing is lost and logged. */
    fun spawn(request: SpawnRequest) {
        val type = snapshot.drops[request.typeId]
        if (type == null) {
            logger.warning("${request.caller}: type ${request.typeId} does not exist")
            return
        }
        val point = points.pick(type, request.caller)
        if (point == null) {
            logger.warning("${request.caller}: no point for ${type.id}")
            return
        }
        when (val result = manager.create(type, point, request.caller)) {
            is CreateResult.Created -> logger.info("${request.caller}: drop ${result.drop.id} of ${type.id} created")
            is CreateResult.Refused -> logger.info("${request.caller}: no drop of ${type.id}, ${result.reason}")
        }
    }

    private fun periodic(tick: Long) {
        carriers.tick(tick)
        openings.tick()
        if (tick % flushTicks == 0L) store.flush()
        if (tick % SCHEDULE_EVERY_TICKS == 0L) schedules.tick()
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
        const val HALF = 0.5

        /** Schedules are checked once a second; their moments are whole seconds at best. */
        const val SCHEDULE_EVERY_TICKS = 1_000L / MILLIS_PER_TICK
    }
}

// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.core.runtime

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.addon.MannaExtension
import dev.roxandi.manna.api.provider.ContainerProvider
import dev.roxandi.manna.api.provider.EconomyProvider
import dev.roxandi.manna.api.provider.MapMarkerProvider
import dev.roxandi.manna.api.provider.SchematicProvider
import dev.roxandi.manna.api.provider.SeasonProvider
import dev.roxandi.manna.api.provider.VisualProvider
import dev.roxandi.manna.api.registry.Containers
import dev.roxandi.manna.api.registry.ItemProviders
import dev.roxandi.manna.api.registry.LootProviders
import dev.roxandi.manna.api.registry.MobProviders
import dev.roxandi.manna.core.action.ActionRuntimeHost
import dev.roxandi.manna.core.action.Bossbars
import dev.roxandi.manna.core.action.DropActions
import dev.roxandi.manna.core.action.Lang
import dev.roxandi.manna.core.action.Schematics
import dev.roxandi.manna.core.carrier.CarrierWorld
import dev.roxandi.manna.core.carrier.Carriers
import dev.roxandi.manna.core.carrier.PaperCarrierWorld
import dev.roxandi.manna.core.compass.CompassHost
import dev.roxandi.manna.core.compass.Compasses
import dev.roxandi.manna.core.container.ContainerHost
import dev.roxandi.manna.core.container.FurnitureCrates
import dev.roxandi.manna.core.container.ItemResolver
import dev.roxandi.manna.core.container.LootFiles
import dev.roxandi.manna.core.container.LootItem
import dev.roxandi.manna.core.container.LootItems
import dev.roxandi.manna.core.container.LootPreparer
import dev.roxandi.manna.core.container.RewardRunner
import dev.roxandi.manna.core.container.VirtualContainers
import dev.roxandi.manna.core.discord.DiscordNotifier
import dev.roxandi.manna.core.discord.Summaries
import dev.roxandi.manna.core.flare.FlareHost
import dev.roxandi.manna.core.flare.Flares
import dev.roxandi.manna.core.guard.Guards
import dev.roxandi.manna.core.location.PaperTerrainView
import dev.roxandi.manna.core.location.PointService
import dev.roxandi.manna.core.map.MapMarkers
import dev.roxandi.manna.core.opening.OpeningHost
import dev.roxandi.manna.core.opening.Openings
import dev.roxandi.manna.core.placeholder.MannaPlaceholders
import dev.roxandi.manna.core.protection.Protections
import dev.roxandi.manna.core.storage.AuditRow
import dev.roxandi.manna.core.storage.Carried
import dev.roxandi.manna.core.storage.DailyStats
import dev.roxandi.manna.core.storage.DropPoint
import dev.roxandi.manna.core.storage.DropStore
import dev.roxandi.manna.core.storage.LootMark
import dev.roxandi.manna.core.storage.MannaDatabase
import dev.roxandi.manna.core.storage.StoredDrop
import dev.roxandi.manna.core.storage.StoredPoint
import dev.roxandi.manna.engine.content.MannaCategories
import dev.roxandi.manna.engine.domain.DropType
import dev.roxandi.manna.engine.domain.FlareDef
import dev.roxandi.manna.engine.domain.LocationDef
import dev.roxandi.manna.engine.domain.MannaSnapshot
import dev.roxandi.manna.engine.limit.AnomalySettings
import dev.roxandi.manna.engine.machine.DropInput
import dev.roxandi.manna.engine.machine.Intent
import dev.roxandi.manna.engine.machine.StepResult
import dev.roxandi.manna.engine.schedule.PickWeight
import dev.roxandi.manna.engine.schedule.ScheduleDef
import dev.roxandi.manna.engine.schedule.ScheduleEngine
import dev.roxandi.manna.engine.schedule.ScheduleState
import dev.roxandi.manna.engine.schedule.SpawnRequest
import dev.roxandi.manna.engine.schedule.toEngine
import dev.roxandi.quill.actions.HandlerSet
import dev.roxandi.quill.core.Clock
import dev.roxandi.quill.core.MILLIS_PER_TICK
import org.bukkit.Location
import org.bukkit.World
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin
import java.time.Instant
import java.util.concurrent.CompletableFuture
import java.util.logging.Level
import kotlin.math.floor

/**
 * Chooses the point of a new drop of a type for a caller (R-LOC-01): the search may wait for chunks, so the answer is a
 * future; null when there is none.
 */
internal fun interface PointSource {
    fun pick(
        type: DropType,
        caller: String,
    ): CompletableFuture<DropPoint?>

    /** The point of [definition] for a [caller] who stands at [from] (R-LOC-06); the type's own provider by default. */
    fun pickFrom(
        type: DropType,
        caller: String,
        definition: LocationDef,
        from: DropPoint,
    ): CompletableFuture<DropPoint?> = pick(type, caller)

    /** Tops up the stock of the `pregenerated` providers of [types] (R-LOC-08). */
    fun replenish(types: Collection<DropType>) {}
}

/**
 * The runtime of one enabled plugin (ARCHITECTURE 3.2.5): the heartbeat, the drops, their storage and the schedules
 * that create them, all on one compiled [snapshot]. Main thread only, except the storage thread inside [store].
 */
@Suppress("LongParameterList", "TooManyFunctions") // one small function per concern the runtime wires together
internal class MannaCore(
    internal val plugin: Plugin,
    val snapshot: MannaSnapshot,
    internal val handlers: Map<String, HandlerSet>,
    database: MannaDatabase,
    internal val clock: Clock,
    restartAt: () -> Instant?,
    bridge: (String, String) -> String? = { _, _ -> null },
    internal val protections: Protections = Protections(),
    economy: () -> EconomyProvider? = { null },
    private val schematicProvider: () -> SchematicProvider? = { null },
    private val itemProviders: ItemProviders = ItemProviders(),
    private val containerTypes: Containers = Containers(),
    private val lootProviders: LootProviders = LootProviders(),
    private val mobProviders: MobProviders = MobProviders(),
    private val seasons: () -> SeasonProvider? = { null },
    private val maps: List<MapMarkerProvider> = emptyList(),
    private val visuals: () -> VisualProvider? = { null },
    points: PointSource? = null,
    applier: IntentApplier = IntentApplier.logging(plugin.logger),
    load: LoadMeter = LoadMeter.of(plugin.server),
    carrierWorld: CarrierWorld? = null,
    rewards: RewardRunner? = null,
    schedulerOverride: RuntimeScheduler? = null,
    /** The addon vocabulary that supplies extra functions and mechanics. */
    private val extensions: () -> List<MannaExtension> = { emptyList() },
) {
    private val logger = plugin.logger
    private val itemResolver = ItemResolver(itemProviders) { logger.warning(it) }
    private val crates =
        FurnitureCrates(plugin.server, { containerTypes[FURNITURE] as? ContainerProvider }) { logger.warning(it) }

    /** The values of the placeholder plugins (DSL section 15). */
    internal val placeholders = MannaPlaceholders { this }
    private val config = snapshot.config
    val store = DropStore(database, logger)
    private val flushTicks = (config.storage.flush.ticks).coerceAtLeast(1)

    internal val scheduler: RuntimeScheduler = schedulerOverride ?: MannaScheduler(plugin)

    internal val players: PlayerDispatch =
        object : PlayerDispatch {
            override fun onCoordinator(task: () -> Unit) = this@MannaCore.onMain(task)

            override fun forPlayer(
                player: Player,
                task: () -> Unit,
            ) {
                scheduler.forPlayer(player, null, Runnable(task))
            }

            override fun region(
                location: Location,
                task: () -> Unit,
            ) {
                if (scheduler.isPaper) task() else scheduler.runAt(location, Runnable(task))
            }

            override fun online(): List<Player> {
                val snapshot = facts.sample
                if (snapshot != null) return snapshot.mapNotNull { plugin.server.getPlayerExact(it.name) }
                return if (scheduler.isPaper) plugin.server.onlinePlayers.toList() else emptyList()
            }

            override fun near(
                point: DropPoint,
                radius: Double,
            ): List<Player> = nearNames(point, radius).mapNotNull { plugin.server.getPlayerExact(it) }

            @Suppress("ReturnCount")
            override fun locationOf(player: Player): Location? {
                facts.sample?.firstOrNull { it.name == player.name }?.let {
                    val world = plugin.server.getWorld(it.world) ?: return null
                    return Location(world, it.x, it.y, it.z)
                }
                return if (scheduler.isPaper) player.location else null
            }
        }

    private val lang =
        Lang(snapshot.trees[MannaCategories.LANG].orEmpty(), snapshot.config.language) { logger.warning(it) }

    val carriers =
        Carriers(
            plugin.server,
            carrierWorld ?: PaperCarrierWorld(plugin, scheduler),
            clock,
            logger,
            isActive = { manager.find(DropId(it)) != null },
            text = lang::find,
            items = itemResolver,
            models = visuals,
            region = { at, action -> if (!scheduler.isPaper) scheduler.runAt(at, action) else action() },
            custom = { id -> extensions().firstNotNullOfOrNull { it.carriers[id] } },
        )

    private val paperEvents = PaperDropEvents(plugin.server)
    private val schematics = Schematics(plugin.server, scheduler, store, logger, schematicProvider)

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

                    override fun audit(row: AuditRow) {
                        if (stopped) return
                        store.audit(listOf(row))
                        if (row.action == "take" && row.player != null) placeholders.taken(row.player, 1)
                    }

                    override fun anomaly(
                        drop: DropId,
                        player: String,
                        flag: String,
                        details: String,
                    ) {
                        manager.find(drop)?.let {
                            paperEvents.anomaly(it, player, flag, details)
                            val vars = mapOf("player" to player, "flag" to flag, "details" to details)
                            actions.fire(it, Intent.FireEvent("anomaly", vars, emptyMap()))
                            config.anomalyNotify?.let { id -> actions.notify(it, id, vars) }
                        }
                    }

                    override fun later(
                        location: Location,
                        ticks: Long,
                        task: () -> Unit,
                    ) {
                        scheduler.runAtLater(location, ticks, task)
                    }

                    override fun onCoordinator(task: () -> Unit) = this@MannaCore.onMain(task)

                    override fun forPlayer(
                        player: Player,
                        retired: (() -> Unit)?,
                        task: () -> Unit,
                    ) {
                        scheduler.forPlayer(player, retired, Runnable(task))
                    }

                    override fun region(
                        location: Location,
                        task: () -> Unit,
                    ) {
                        if (scheduler.isPaper) task() else scheduler.runAt(location, Runnable(task))
                    }

                    override fun taken(drop: DropId) {
                        if (!stopped) manager.save(drop)
                    }

                    override fun playersNear(
                        point: DropPoint,
                        radius: Double,
                    ): List<String> = nearNames(point, radius)
                },
            clock = clock,
            rewards = rewards ?: RewardRunner { drop, taker, lines -> actions.reward(drop, taker, lines) },
            events = paperEvents,
            protections = protections,
            items = itemResolver,
            anomalySettings =
                config.anomaly.let {
                    AnomalySettings(it.fastCount, it.fast.toMillis(), it.deniedCount, it.rhythm.toMillis())
                },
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
            check = { if (playersReady) checks.check(it) },
            onTick = ::periodic,
            visuals = carriers::visuals,
        )

    internal val guards =
        Guards(
            plugin.server,
            mobProviders,
            { manager.find(it) },
            logger::warning,
            region = { at, task -> if (scheduler.isPaper) task() else scheduler.runAt(at, Runnable(task)) },
            onCoordinator = { task -> onMain(task) },
        )

    internal val mapMarkers = MapMarkers(maps, logger::warning)

    internal val loot =
        LootPreparer(
            snapshot.loot,
            itemResolver,
            lootProviders,
            { point -> plugin.server.getWorld(point.world)?.let { Location(it, point.x, point.y, point.z) } },
        ) { logger.warning(it) }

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
                actions.apply(drop, intents)
                applier.apply(drop, intents)
                crates.apply(drop, intents)
                guards.apply(drop, intents)
                mapMarkers.apply(drop, intents)
                if (Intent.Cleanup in intents) schematics.cleanup(drop.id.value)
            },
            maxActive = config.maxActive,
            logger = logger,
            preparer = loot,
            checks = runtime.checks,
            owner = { scheduler.isCoordinatorThread() },
            events = paperEvents,
            hooks =
                object : DropHooks {
                    override fun ground(
                        drop: ActiveDrop,
                        items: List<LootItem>,
                    ) {
                        val world = plugin.server.getWorld(drop.point.world) ?: return
                        val at = Location(world, drop.point.x + HALF, drop.point.y + HALF, drop.point.z + HALF)
                        items.forEach {
                            world.dropItem(
                                at,
                                LootItems.released(LootItems.stack(drop.id.value, it, itemResolver)),
                            )
                        }
                    }

                    override fun marks(marks: List<LootMark>) {
                        store.write("loot marks") { it.markLoot(marks) }
                    }

                    override fun condition(
                        drop: ActiveDrop,
                        text: String,
                    ) = conditions.test(ConditionKind.DROP, text, dropContext(drop))

                    override fun stats(stats: DailyStats) {
                        store.write("stats") { it.addStats(listOf(stats)) }
                    }
                },
        )

    internal val checks =
        DropChecks(
            plugin.server,
            manager,
            clock,
            sample = { facts.sample },
            global = ::onMain,
            events = paperEvents,
        ) { text, drop -> conditions.test(ConditionKind.DROP, text, dropContext(drop)) }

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

                override fun onCoordinator(task: () -> Unit) = this@MannaCore.onMain(task)

                override fun forPlayer(
                    player: Player,
                    task: () -> Unit,
                ) {
                    scheduler.forPlayer(player, null, Runnable(task))
                }
            },
            clock,
            paperEvents,
        )

    private val facts = FactsCollector(plugin.server, clock, serverRandom(), load, restartAt)
    private var sampling: java.util.concurrent.CompletableFuture<Void>? = null
    private val listeners = ArrayList<org.bukkit.event.Listener>()
    private var stopped = false

    @Volatile
    private var playersReady = scheduler.isPaper

    internal val conditions =
        Conditions(
            clock,
            warn = { logger.warning(it.message) },
            vocabulary = { scope -> extensions().forEach { it.expressions(scope) } },
            extensions = extensions,
        ).also { conditions ->
            conditions.bridge = bridge
            conditions.onMissingBridge =
                { logger.warning("MN-BRG-001: $it() needs a bridge whose plugin is not enabled") }
        }

    internal val bossbars = Bossbars(snapshot.notify, lang, players, clock)

    internal val discord =
        DiscordNotifier(
            snapshot.notify,
            snapshot.config.discord,
            clock,
            { text, context -> conditions.test(ConditionKind.DROP, text, context) },
            { rows -> store.write("discord") { it.saveDiscord(rows) } },
            logger::warning,
        )

    internal val flares =
        Flares(
            plugin.server,
            object : FlareHost {
                override val flares get() = snapshot.flares

                override fun holds(
                    flare: FlareDef,
                    point: DropPoint,
                    caller: String,
                ) = conditions.all(
                    ConditionKind.SPAWN,
                    flare.conditions,
                    ConditionContext(collect(), spawnFacts(point, caller)),
                )

                override fun pick(
                    flare: FlareDef,
                    caller: String,
                    from: DropPoint,
                ) = this@MannaCore.points.pickFrom(flare.drop, caller, flare.locations, from)

                override fun create(
                    flare: FlareDef,
                    point: DropPoint,
                    caller: String,
                    pay: () -> Boolean,
                ) = manager.create(flare.drop, point, caller, pay = pay)

                override fun used(
                    flare: FlareDef,
                    drop: ActiveDrop,
                    player: String,
                ) {
                    onMain { paperEvents.flareUsed(drop, player) }
                    val set = this@MannaCore.handlers["flare:${flare.id}"] ?: return
                    actions.fire(drop, Intent.FireEvent("flare_used", mapOf("player" to player), emptyMap()), set)
                }

                override fun onMain(task: () -> Unit) = this@MannaCore.onMain(task)

                override fun forPlayer(
                    player: Player,
                    task: () -> Unit,
                ) {
                    scheduler.forPlayer(player, null, Runnable(task))
                }

                override fun cancel(drop: ActiveDrop) {
                    manager.stop(drop.id, "flare_denied")
                }

                override fun text(key: String) = lang.find(key)
            },
            clock,
            itemResolver,
            economy,
        )

    internal val compasses =
        Compasses(
            object : CompassHost {
                override val drops get() = manager.drops

                override fun find(id: DropId) = manager.find(id)

                override fun text(key: String) = lang.find(key)
            },
            snapshot.config.compassOnEnd,
            snapshot.config.navRadius,
            players,
        )

    internal val summaries = Summaries(snapshot.notify.values, clock, store, discord)

    internal val actions =
        DropActions(
            plugin.server,
            object : ActionRuntimeHost {
                override fun handlers(drop: ActiveDrop) =
                    drop.handlers ?: handlers[drop.type.id] ?: HandlerSet(emptyList())

                override fun conditions(drop: ActiveDrop) = this@MannaCore.conditions.bridged(dropContext(drop))

                override fun end(
                    drop: ActiveDrop,
                    reason: String?,
                ) {
                    manager.stop(drop.id, reason)
                }

                override fun later(
                    drop: ActiveDrop,
                    ticks: Long,
                    task: () -> Unit,
                ) {
                    val point = drop.point
                    scheduler.runAtLater(
                        Location(plugin.server.getWorld(point.world), point.x, point.y, point.z),
                        ticks,
                        task,
                    )
                }
            },
            lang,
            bossbars,
            discord,
            clock,
            logger,
            snapshot.config.discord.mapUrl,
            protections,
            compasses,
            guards,
            mapMarkers,
            economy,
            schematics,
            players,
            extensions = extensions,
        )

    /** The points of the pools (R-LOC-04), read at start; `/manna points` changes them. */
    val poolPoints = ArrayList<StoredPoint>()

    private val points: PointSource =
        points ?: PointService(
            PaperTerrainView(plugin.server, protections = protections, scheduler = scheduler),
            clock,
            serverRandom(),
            logger,
            { manager.drops.map { it.point } },
            { poolPoints },
        )

    val schedules =
        ScheduleRunner(
            engine =
                ScheduleEngine(
                    clock,
                    serverRandom(),
                    config.checks.schedulePoll.millis,
                    ScheduleRunner.checks(conditions),
                ),
            defs =
                snapshot.schedules.values
                    .filter { it.enabled }
                    .map { it.toEngine(config.checks.schedulePoll.millis).withFormulas() },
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
        pools: List<StoredPoint> = emptyList(),
        pinned: Map<String, ActiveDrop> = emptyMap(),
    ) {
        poolPoints += pools
        refreshPlayers()
        // TODO(Q-88): only equal shares are defined by R-REV-21.
        snapshot.drops.values.filter { (it.reveal.personalShare ?: 1.0) != 1.0 }.forEach {
            logger.warning("${it.id}: only equal personal shares are supported; using equal shares")
        }
        LootFiles.undecodable(snapshot.loot).forEach {
            logger.severe("MN-LOOT-002: a bytes entry of loot/$it.yml is not an item; a barrier stands in for it")
        }
        discord.restore(store.read { it.loadDiscord() }.get())
        manager.restore(drops, pinned)
        bridgesReady()
        manager.carry(carried)
        carriers.restore(manager.drops)
        manager.drops.forEach(containers::restore)
        plugin.server.pluginManager.registerEvents(carriers, plugin)
        plugin.server.pluginManager.registerEvents(containers, plugin)
        plugin.server.pluginManager.registerEvents(checks, plugin)
        plugin.server.pluginManager.registerEvents(openings, plugin)
        plugin.server.pluginManager.registerEvents(flares, plugin)
        plugin.server.pluginManager.registerEvents(guards, plugin)
        listeners += listOf(carriers, containers, checks, openings, flares, guards)
        if (scheduler.isPaper) plugin.server.worlds.forEach { guards.adopt(it.entities) }
        schedules.start(scheduleStates)
        runtime.start()
    }

    /** Stops the heartbeat, writes every drop and closes the storage within [timeoutMillis] (ARCHITECTURE 3.3). */
    fun stop(timeoutMillis: Long = STOP_TIMEOUT_MILLIS) {
        if (stopped) return
        stopped = true
        scheduler.beginShutdown()
        schematics.stop()
        runtime.stop()
        manager.stopAll()
        containers.clear()
        openings.clear()
        bossbars.clear()
        carriers.clear()
        listeners.forEach {
            org.bukkit.event.HandlerList
                .unregisterAll(it)
        }
        listeners.clear()
        store.saveSchedules(schedules.states)
        discord.stop()
        scheduler.close()
        store.close(timeoutMillis)
    }

    /** Creates a drop for a firing; without a point the firing is lost and logged. */
    fun spawn(request: SpawnRequest) = start(request)

    /**
     * Creates a drop of a type at [at], or at a point of its provider (R-CMD-03); [force] skips the conditions of the
     * type, never `max_active`. [reply] hears the outcome.
     */
    fun start(
        request: SpawnRequest,
        at: DropPoint? = null,
        force: Boolean = false,
        now: Boolean = false,
        reply: (String) -> Unit = logger::info,
    ) {
        val type = snapshot.drops[request.typeId]
        if (type == null) {
            reply("${request.caller}: type ${request.typeId} does not exist")
            return
        }
        val search = at?.let { CompletableFuture.completedFuture<DropPoint?>(it) } ?: points.pick(type, request.caller)
        search.whenComplete { point, failure ->
            onMain {
                when {
                    failure != null -> logger.log(Level.WARNING, "${request.caller}: the point search failed", failure)
                    point == null -> reply("${request.caller}: no point for ${type.id}")
                    else -> evaluate(type, point, request.caller, force, now, reply)
                }
            }
        }
    }

    // A chunk answers on the main thread; anything else hops there before it touches the drops.
    private fun onMain(task: () -> Unit) = scheduler.onCoordinator(task)

    // R-COND-02: the spawn conditions of the point are evaluated in its region, then the coordinator creates the drop.
    private fun evaluate(
        type: DropType,
        point: DropPoint,
        caller: String,
        force: Boolean,
        now: Boolean,
        reply: (String) -> Unit,
    ) {
        val at = plugin.server.getWorld(point.world)?.let { Location(it, point.x, point.y, point.z) }
        val decide = {
            val context = ConditionContext(collect(), spawnFacts(point, caller))
            val holds = force || conditions.all(ConditionKind.SPAWN, type.conditions, context)
            onMain { create(type, point, caller, holds, now, reply) }
        }
        if (at == null) {
            decide()
        } else {
            players.region(at) { decide() }
        }
    }

    private fun create(
        type: DropType,
        point: DropPoint,
        caller: String,
        conditionsHold: Boolean,
        now: Boolean,
        reply: (String) -> Unit,
    ) {
        val result =
            if (conditionsHold) {
                manager.create(type, point, caller, now)
            } else {
                CreateResult.Refused("its conditions do not hold at $point")
            }
        when (result) {
            is CreateResult.Created -> reply("$caller: drop ${result.drop.id} of ${type.id} created")
            is CreateResult.Refused -> reply("$caller: no drop of ${type.id}, ${result.reason}")
        }
    }

    private fun collect(): ServerFacts = facts.collect(manager.counts())

    @Suppress("ReturnCount")
    private fun nearNames(
        point: DropPoint,
        radius: Double,
    ): List<String> {
        val snapshot = facts.sample
        if (snapshot != null) {
            return snapshot
                .filter { it.world == point.world }
                .filter { distance(it.x - point.x, it.y - point.y, it.z - point.z) <= radius }
                .map { it.name }
        }
        if (!scheduler.isPaper) return emptyList()
        val world = plugin.server.getWorld(point.world) ?: return emptyList()
        val center = Location(world, point.x, point.y, point.z)
        return world.players.filter { it.location.distance(center) <= radius }.map { it.name }
    }

    private fun distance(
        dx: Double,
        dy: Double,
        dz: Double,
    ): Double = Math.sqrt(dx * dx + dy * dy + dz * dz)

    // R-SCH-05: a formula weight weighs its value on the snapshot; the text keeps the `=` of the config.
    private fun ScheduleDef.withFormulas(): ScheduleDef =
        copy(
            pick =
                pick.mapValues { (_, weight) ->
                    if (weight is PickWeight.Formula) {
                        val text = weight.text.trim().removePrefix("=")
                        weight.copy(evaluate = { this@MannaCore.conditions.formula(text, ConditionContext(it)) ?: 0.0 })
                    } else {
                        weight
                    }
                },
        )

    private fun spawnFacts(
        point: DropPoint,
        caller: String,
    ): SpawnFacts {
        val world = plugin.server.getWorld(point.world)
        val dimension =
            when (world?.environment) {
                World.Environment.NORMAL -> "overworld"
                World.Environment.NETHER -> "nether"
                World.Environment.THE_END -> "end"
                else -> world?.environment?.name?.lowercase() ?: ""
            }
        val biome =
            world
                ?.getBiome(floor(point.x).toInt(), floor(point.y).toInt(), floor(point.z).toInt())
                ?.key
                ?.toString() ?: ""
        val spawn = world?.spawnLocation
        val distance = spawn?.let { Location(world, point.x, point.y, point.z).distance(it) } ?: 0.0
        val at = Location(world, point.x, point.y, point.z)
        return SpawnFacts(
            point,
            biome,
            dimension,
            distance,
            caller,
            regionFlag = { flag -> world?.let { protections.regionFlag(at, flag) } },
            inRegion = { id -> world != null && protections.inRegion(at, id) },
            claimed = { world != null && protections.claimed(at) },
            season = { world?.let { seasons()?.season(at) } },
            temperature = { world?.let { seasons()?.temperature(at) } },
        )
    }

    /** The drop context of [drop] now (R-COND-02). */
    internal fun dropContext(drop: ActiveDrop): ConditionContext =
        ConditionContext(
            collect(),
            spawnFacts(drop.point, drop.caller),
            drop,
            clock.nowMillis,
            guards.alive(drop.id),
        )

    private fun refreshPlayers() {
        if (scheduler.isPaper || sampling?.isDone == false) return
        sampling =
            facts.refresh(scheduler).whenComplete { _, failure ->
                playersReady = failure == null
                if (failure != null) logger.warning("Player snapshot failed: ${failure.message}")
            }
    }

    private fun periodic(tick: Long) {
        if (tick %
            config.checks.period.ticks
                .coerceAtLeast(1) == 0L
        ) {
            refreshPlayers()
        }
        carriers.tick(tick)
        openings.tick()
        compasses.tick(tick)
        if (tick % REFILL_EVERY_TICKS == 0L) points.replenish(snapshot.drops.values)
        if (tick % GUARD_CHECK_TICKS == 0L) {
            guards.sweep(manager.drops.toList(), clock.nowMillis) { id, input -> manager.input(id, input) }
        }
        if (tick % flushTicks == 0L) store.flush()
        if (tick % PURGE_EVERY_TICKS == 0L) {
            // R-AUD-01: the audit keeps `storage.audit_days` days.
            val before = clock.nowMillis - config.storage.auditDays * MILLIS_PER_DAY
            store.write("audit purge") { it.purgeAudit(before) }
        }
        if (tick % SCHEDULE_EVERY_TICKS == 0L) {
            schedules.tick()
            summaries.tick()
            bossbars.tick()
        }
    }

    /**
     * Hands the bridges what they need of the drops alive. The first start of the server runs before the bridges are
     * there, so the plugin calls this again once they are.
     */
    fun bridgesReady() {
        if (schematicProvider() != null) schematics.recover(manager.drops.map { it.id.value }.toSet())
        // R-DESP-05: a region left by a drop that ended while the server was down goes now.
        protections.retain(manager.drops.map { it.id }.toSet())
        (containerTypes[FURNITURE] as? ContainerProvider)?.onClick(::furnitureClicked)
        // R-CAR-04: the carriers restored before a model bridge was there are drawn again with its models.
        if (visuals() != null) {
            carriers.clear()
            carriers.restore(manager.drops)
        }
    }

    // A click on the furniture of a landed drop opens it like a click on its crate.
    private fun furnitureClicked(
        at: Location,
        player: Player,
    ) {
        val drop =
            manager.drops.firstOrNull {
                it.point.world == at.world?.name && it.point.x.toInt() == at.blockX && it.point.z.toInt() == at.blockZ
            } ?: return
        openings.click(drop.id, player)
    }

    private companion object {
        const val FURNITURE = "furniture"
        const val STOP_TIMEOUT_MILLIS = 5_000L
        const val HALF = 0.5

        /** Schedules are checked once a second; their moments are whole seconds at best. */
        const val GUARD_CHECK_TICKS = 20L
        const val REFILL_EVERY_TICKS = 100L
        const val PURGE_EVERY_TICKS = 72_000L
        const val MILLIS_PER_DAY = 86_400_000L
        const val SCHEDULE_EVERY_TICKS = 1_000L / MILLIS_PER_TICK
    }
}

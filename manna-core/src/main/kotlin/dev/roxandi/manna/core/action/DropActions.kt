// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.action

import dev.roxandi.manna.api.addon.MannaExtension
import dev.roxandi.manna.api.provider.EconomyProvider
import dev.roxandi.manna.core.compass.Compasses
import dev.roxandi.manna.core.discord.DiscordNotifier
import dev.roxandi.manna.core.guard.Guards
import dev.roxandi.manna.core.map.MapMarkers
import dev.roxandi.manna.core.protection.Protections
import dev.roxandi.manna.core.runtime.ActiveDrop
import dev.roxandi.manna.core.runtime.IntentApplier
import dev.roxandi.manna.core.runtime.PlayerDispatch
import dev.roxandi.manna.engine.actions.MannaActions
import dev.roxandi.manna.engine.content.MannaSchemas
import dev.roxandi.manna.engine.machine.DropPhase
import dev.roxandi.manna.engine.machine.Intent
import dev.roxandi.quill.actions.ActionContext
import dev.roxandi.quill.actions.ActionHost
import dev.roxandi.quill.actions.ActionRuntime
import dev.roxandi.quill.actions.Handler
import dev.roxandi.quill.actions.HandlerSet
import dev.roxandi.quill.core.Clock
import dev.roxandi.quill.core.DiagnosticSink
import dev.roxandi.quill.core.ListNode
import dev.roxandi.quill.core.MapEntry
import dev.roxandi.quill.core.MapNode
import dev.roxandi.quill.core.ScalarNode
import dev.roxandi.quill.core.ScalarType
import dev.roxandi.quill.core.SeededRandom
import dev.roxandi.quill.core.SourcePos
import dev.roxandi.quill.core.value.QDuration
import dev.roxandi.quill.expr.ExprContext
import net.kyori.adventure.bossbar.BossBar
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.MiniMessage
import net.kyori.adventure.title.Title
import org.bukkit.Location
import org.bukkit.NamespacedKey
import org.bukkit.Server
import org.bukkit.entity.Player
import org.bukkit.persistence.PersistentDataType
import java.time.Duration
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.logging.Logger
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.roundToInt

/** What the actions ask of the rest of the runtime. */
internal interface ActionRuntimeHost {
    fun handlers(drop: ActiveDrop): HandlerSet

    /** The drop context of the conditions for [drop] now. */
    fun conditions(drop: ActiveDrop): ExprContext

    /** Ends [drop] with [reason], as the `end` mechanic does. */
    fun end(
        drop: ActiveDrop,
        reason: String?,
    )

    /** Runs [task] after [ticks] ticks at the drop. */
    fun later(
        drop: ActiveDrop,
        ticks: Long,
        task: () -> Unit,
    )
}

/**
 * The `on:` handlers of the drops (DSL sections 11 to 14, Quill R-ACT-08/09): every `FireEvent` of the machine runs the
 * handlers of its event whose arguments match, with the targeters and mechanics of Manna. The mechanics that drive the
 * machine (`lock`, `unlock`, `reveal_now`, `add_loot`, `extend`, `set`) and those of the bridges and of Discord are not
 * run yet and warn once.
 */
@Suppress("TooManyFunctions") // one function for each kind of step of the handlers
internal class DropActions(
    private val server: Server,
    private val host: ActionRuntimeHost,
    private val lang: Lang,
    private val bars: Bossbars,
    private val discord: DiscordNotifier,
    private val clock: Clock,
    private val logger: Logger,
    private val mapUrl: String? = null,
    private val protections: Protections = Protections(),
    private val compasses: Compasses,
    private val guards: Guards,
    private val maps: MapMarkers,
    private val economy: () -> EconomyProvider? = { null },
    private val schematics: Schematics? = null,
    private val players: PlayerDispatch,
    /** The mechanics of addons, asked after the built-in ones. */
    private val extensions: () -> List<MannaExtension> = { emptyList() },
) : IntentApplier {
    private val runtime = ActionRuntime { logger.warning(it.message) }
    private val skipped = ConcurrentHashMap.newKeySet<String>()

    // Restored rewards carry their original lines, even when the loot table has since changed.
    fun reward(
        drop: ActiveDrop,
        taker: Player,
        lines: List<String>,
    ) {
        val pos = SourcePos("reward:${drop.id}", 1, 1)
        val key = ScalarNode("take", ScalarType.STRING, pos)
        val entry = MapEntry(key, ListNode(lines.map { key.copy(value = it) }, pos))
        val sink = DiagnosticSink()
        val set = MannaActions.compile(MapNode(mapOf("take" to entry), pos), clock, MannaSchemas.values(), sink)
        sink.diagnostics.forEach { logger.warning(it.message) }
        fire(drop, Intent.FireEvent("take", mapOf("taker" to taker.name), emptyMap()), set)
    }

    override fun apply(
        drop: ActiveDrop,
        intents: List<Intent>,
    ) {
        intents.filterIsInstance<Intent.FireEvent>().forEach { fire(drop, it) }
        if (drop.state.phase == DropPhase.ENDED) {
            bars.removeAll(drop)
            protections.removeRegion(drop.id)
        }
    }

    fun fire(
        drop: ActiveDrop,
        event: Intent.FireEvent,
        set: HandlerSet = host.handlers(drop),
    ) {
        val handlers = set.of(event.event).filter { matches(it, event.args) }
        if (handlers.isEmpty()) return
        val values = ActionValues(drop, event.vars, host.conditions(drop)) { substitutions(drop) }
        val context = ActionContext(event.event, values)
        val run = Run(drop, values)
        handlers.forEach { runtime.run(it.actions, context, run) }
    }

    /** Sends the Discord template [id] for the event of [drop] that has [vars], as `defaults.anomaly_notify` asks. */
    fun notify(
        drop: ActiveDrop,
        id: String,
        vars: Map<String, Any>,
    ) {
        val values = ActionValues(drop, vars, host.conditions(drop)) { substitutions(drop) }
        discord.send(drop, id, false, values)
    }

    // An argument of the handler, such as `{at=30s}` or `{r=16}`, must equal the one of the event.
    private fun matches(
        handler: Handler,
        args: Map<String, Any>,
    ): Boolean = handler.event.args.all { (key, value) -> same(value, args[key]) }

    private fun same(
        a: Any?,
        b: Any?,
    ): Boolean = if (a is Number && b is Number) a.toDouble() == b.toDouble() else a == b

    /** The substitutions of DSL section 12 that the machine does not give. */
    fun substitutions(drop: ActiveDrop): Map<String, Any> {
        val point = drop.point
        val left = drop.state.deadline?.let { (it - clock.nowMillis).coerceAtLeast(0) }
        return mapOf(
            "drop.name" to drop.type.name,
            "drop.color" to "#%06x".format(drop.type.color.argb and RGB),
            "drop.icon_url" to (drop.type.iconUrl ?: ""),
            "x" to point.x.toInt(),
            "y" to point.y.toInt(),
            "z" to point.z.toInt(),
            "world" to point.world,
            "area" to area(drop),
            "phase.label" to lang.label(drop.state.phase),
            "phase.text" to lang.find("phase.${drop.state.phase.key}.discord").orEmpty(),
            "takers.top3" to takers(drop),
            "discord.map_url" to DiscordNotifier.mapUrl(mapUrl, drop),
            "phase.left" to (left?.let(::clockText) ?: ""),
            "loot.total" to drop.context.lootTotal,
            "loot.left" to (drop.context.lootTotal - drop.takenBy.size).coerceAtLeast(0),
            "now" to clock.nowMillis,
        )
    }

    // The three players that took the most, as `Name 4`, one to a line.
    private fun takers(drop: ActiveDrop): String =
        drop.takenBy.values
            .groupingBy { it.player }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(TOP_TAKERS)
            .joinToString("\n") { "${it.key} ${it.value}" }

    // The middle of the announced square: moved by the seed of the drop, so a map gives away no more than `{area}`.
    private fun areaCentre(drop: ActiveDrop): Pair<Double, Double> {
        val side =
            drop.type.announce.area
                .coerceAtLeast(1)
        val random = SeededRandom(drop.seed).fork(AREA_KEY)
        val x = drop.point.x + random.nextInt(side) - side / 2.0
        return x to drop.point.z + random.nextInt(side) - side / 2.0
    }

    /**
     * `{area}` (R-NTF-02): the point itself when `announce.precise`, else the side of the world and the distance from
     * its spawn to the centre of a square of `announce.area` that holds the point, moved by the seed of the drop.
     */
    fun area(drop: ActiveDrop): String {
        val point = drop.point
        if (drop.type.announce.precise) return "${point.x.toInt()}, ${point.z.toInt()}"
        val side =
            drop.type.announce.area
                .coerceAtLeast(1)
        val (x, z) = areaCentre(drop)
        val spawn = server.getWorld(point.world)?.spawnLocation
        val dx = x - (spawn?.x ?: 0.0)
        val dz = z - (spawn?.z ?: 0.0)
        val distance = (Math.hypot(dx, dz) / ROUND).roundToInt() * ROUND.toInt()
        return "${direction(dx, dz)}, ~$distance"
    }

    // North is -z in Minecraft; eight winds of 45 degrees.
    private fun direction(
        dx: Double,
        dz: Double,
    ): String {
        if (abs(dx) < 1 && abs(dz) < 1) return "spawn"
        val degrees = (Math.toDegrees(atan2(dx, -dz)) + FULL_TURN) % FULL_TURN
        return WINDS[((degrees + HALF_WIND) / WIND).toInt() % WINDS.size]
    }

    private inner class Run(
        private val drop: ActiveDrop,
        private val values: ActionValues,
    ) : ActionHost {
        override fun resolve(
            targeter: String,
            args: Map<String, Any>,
            ctx: ActionContext,
        ): List<Any> =
            when (targeter) {
                "here" -> listOf(here())
                "caller" -> listOfNotNull(player(drop.caller.substringAfter(':')))
                "opener", "taker", "player" -> listOfNotNull((values.vars[targeter] as? String)?.let(::player))
                "viewers" -> drop.state.viewers.mapNotNull(::player)
                "players" -> near((args["r"] as? Number)?.toDouble() ?: DEFAULT_RADIUS)
                "world" -> here().world.players
                "all" -> broadcastAudience()
                else -> emptyList()
            }

        @Suppress("CyclomaticComplexMethod") // one branch per mechanic of the table
        override fun execute(
            mechanic: String,
            args: Map<String, Any>,
            targets: List<Any>,
            ctx: ActionContext,
        ) {
            when (mechanic) {
                in TEXTS -> {
                    say(mechanic, args, targets)
                }

                "bossbar" -> {
                    (args["template"] as? String)?.let { bars.show(drop, it, values) }
                }

                "bossbar_remove" -> {
                    (args["template"] as? String)?.let { bars.remove(drop, it) }
                }

                "effect" -> {
                    Effects(here()).effect(players(targets, EFFECT_RADIUS), args)
                }

                "command" -> {
                    command(args)
                }

                "paste_schematic" -> {
                    paste(args, targets)
                }

                "money" -> {
                    credit(args, targets)
                }

                "end" -> {
                    host.end(drop, args["reason"] as? String)
                }

                "wg_region" -> {
                    region(args)
                }

                "give_compass" -> {
                    giveCompass(args, targets)
                }

                "spawn_mob" -> {
                    spawnMobs(args, targets)
                }

                "map_marker" -> {
                    mark(args)
                }

                "map_marker_remove" -> {
                    maps.remove(drop.id)
                }

                "discord" -> {
                    (args["embed"] as? String)?.let { discord.send(drop, it, args["edit"] == true, values) }
                }

                in Effects.MECHANICS -> {
                    val at = here()
                    players.region(at) { Effects(at).run(mechanic, args, locations(targets)) }
                }

                else -> {
                    val handled = extensions().any { it.run(mechanic, args, targets) }
                    if (!handled && skipped.add(mechanic)) {
                        logger.warning("the mechanic $mechanic does not run in this version")
                    }
                }
            }
        }

        // `message`, `broadcast`, `actionbar` and `title` to their targets or to their default audience.
        private fun credit(
            args: Map<String, Any>,
            targets: List<Any>,
        ) {
            val amount = (args["amount"] as? Number)?.toDouble() ?: return
            val recipients =
                if (targets.isEmpty()) {
                    listOfNotNull((values.vars["taker"] as? String)?.let(::player))
                } else {
                    targets.filterIsInstance<Player>()
                }
            recipients.distinctBy { it.uniqueId }.forEach { recipient ->
                players.forPlayer(recipient) {
                    if (!amount.isFinite() || amount <= 0 || economy()?.deposit(recipient, amount) != true) {
                        logger.warning("Cannot credit $amount to ${recipient.name} for ${drop.id}")
                    }
                }
            }
        }

        private fun paste(
            args: Map<String, Any>,
            targets: List<Any>,
        ) {
            val file = requireNotNull(args["file"] as? String)
            val offset = (args["offset"] as? String ?: "0,0,0").split(',').map { it.trim().toInt().toDouble() }
            require(offset.size == AXES) { "Expected offset=x,y,z" }
            locations(targets).forEach {
                val at = it.clone().add(offset[0], offset[1], offset[2])
                schematics?.paste(drop.id.value, at, file, args["undo"] != false)
            }
        }

        private fun say(
            mechanic: String,
            args: Map<String, Any>,
            targets: List<Any>,
        ) {
            when (mechanic) {
                "message" -> {
                    players(targets, MESSAGE_RADIUS).forEach { target ->
                        players.forPlayer(target) { target.sendMessage(text(args["msg"], target)) }
                    }
                }

                "broadcast" -> {
                    players(
                        targets,
                        0.0,
                    ).ifEmpty { broadcastAudience() }.forEach { target ->
                        players.forPlayer(target) { target.sendMessage(text(args["msg"], target)) }
                    }
                }

                "actionbar" -> {
                    players(targets, MESSAGE_RADIUS).forEach { target ->
                        players.forPlayer(target) { target.sendActionBar(text(args["msg"], target)) }
                    }
                }

                else -> {
                    players(targets, TITLE_RADIUS).forEach { target ->
                        players.forPlayer(target) { target.showTitle(title(args, target)) }
                    }
                }
            }
        }

        override fun schedule(
            delay: Duration,
            task: () -> Unit,
        ) {
            host.later(drop, ceil(delay.toMillis() / MILLIS_PER_TICK).toLong().coerceAtLeast(1), task)
        }

        // R-NTF-05: `target=this` tracks this drop, `nearest` (the default) always the nearest one.
        private fun giveCompass(
            args: Map<String, Any>,
            targets: List<Any>,
        ) {
            val tracked = drop.takeIf { args["target"] == "this" }
            players(targets, MESSAGE_RADIUS).forEach { target ->
                players.forPlayer(target) { compasses.give(target, tracked) }
            }
        }

        // R-BRG-02: a temporary region around the crate; without the bridge the rule is off (MN-BRG-001).
        private fun region(args: Map<String, Any>) {
            val radius = (args["radius"] as? Number)?.toInt() ?: REGION_SIZE
            val height = (args["height"] as? Number)?.toInt() ?: REGION_SIZE
            val flags =
                (args["flags"] as? String)
                    .orEmpty()
                    .split(',', ' ')
                    .filter { '=' in it }
                    .associate { it.substringBefore('=') to it.substringAfter('=') }
            val at = here()
            players.region(at) {
                createRegion(at, radius, height, flags)
            }
        }

        private fun createRegion(
            at: Location,
            radius: Int,
            height: Int,
            flags: Map<String, String>,
        ) {
            if (!protections.createRegion(drop.id, at, radius, height, flags) && skipped.add("wg_region")) {
                logger.warning(
                    "MN-BRG-001: wg_region needs the WorldGuard bridge; the region of ${drop.id} was not made",
                )
            }
        }

        // R-BRG-06: the exact point, or a zone that holds it when the marker is not `precise`.
        private fun mark(args: Map<String, Any>) {
            val precise = args["precise"] as? Boolean ?: drop.type.announce.precise
            val at = here()
            var radius = 0
            if (!precise) {
                val (x, z) = areaCentre(drop)
                at.x = x
                at.z = z
                // Half the diagonal of the square, so the point is inside the circle wherever it lies.
                radius = (drop.type.announce.area * HALF_DIAGONAL).roundToInt().coerceAtLeast(1)
            }
            val label = values.fill(lang.text(args["label"]?.toString() ?: drop.type.name))
            maps.add(drop.id, at, args["icon"]?.toString() ?: "", label, radius)
        }

        private fun spawnMobs(
            args: Map<String, Any>,
            targets: List<Any>,
        ) {
            val count = (args["count"] as? Number)?.toInt() ?: 1
            val radius = (args["radius"] as? Number)?.toInt() ?: MOB_RADIUS
            locations(targets).forEach {
                guards.spawn(drop.id, it, args["mythic"] as? String, args["type"] as? String, count, radius)
            }
        }

        private fun here(): Location {
            val point = drop.point
            return Location(server.getWorld(point.world), point.x + HALF, point.y + HALF, point.z + HALF)
        }

        private fun near(radius: Double): List<Player> = players.near(drop.point, radius)

        // The default targeter of a mechanic is its table entry: players within its radius, or everybody for zero.
        private fun players(
            targets: List<Any>,
            radius: Double,
        ): List<Player> =
            if (targets.isEmpty()) {
                if (radius > 0) near(radius) else emptyList()
            } else {
                targets.filterIsInstance<Player>()
            }

        private fun locations(targets: List<Any>): List<Location> =
            targets
                .mapNotNull {
                    if (it is Player) {
                        players.locationOf(
                            it,
                        )
                    } else {
                        it as Location
                    }
                }.ifEmpty { listOf(here()) }

        private fun text(
            value: Any?,
            player: Player,
        ): Component =
            MiniMessage.miniMessage().deserialize(values.fill(lang.text(value?.toString() ?: "", player.locale())))

        private fun title(
            args: Map<String, Any>,
            player: Player,
        ): Title {
            fun ticks(
                key: String,
                default: Long,
            ) = Duration.ofMillis((args[key] as? QDuration)?.millis ?: default)
            return Title.title(
                text(args["title"], player),
                text(args["subtitle"], player),
                Title.Times.times(ticks("fade_in", FADE), ticks("stay", STAY), ticks("fade_out", FADE)),
            )
        }

        // `as`: the console by default; a player runs it with their own permissions.
        private fun command(args: Map<String, Any>) {
            val line = (args["cmd"] as? String)?.removePrefix("/") ?: return
            when (val who = args["as"] as? String ?: "console") {
                "console" -> {
                    server.dispatchCommand(server.consoleSender, line)
                }

                "caller" -> {
                    player(drop.caller.substringAfter(':'))?.let { target ->
                        players.forPlayer(target) { target.performCommand(line) }
                    }
                }

                else -> {
                    (values.vars[who] as? String)?.let(::player)?.let { target ->
                        players.forPlayer(target) { target.performCommand(line) }
                    }
                }
            }
        }
    }

    private fun player(name: String): Player? = server.getPlayerExact(name)

    /** Everybody online but those who turned the notifications off (R-NTF-04). */
    private fun broadcastAudience(): List<Player> = server.onlinePlayers.filterNot(::isMuted)

    private fun clockText(millis: Long): String {
        val seconds = (millis + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND
        return "%02d:%02d".format(seconds / SECONDS_PER_MINUTE, seconds % SECONDS_PER_MINUTE)
    }

    internal companion object {
        /** The flag of `/manna notify off` in the data of a player (R-NTF-04). */
        val MUTED = NamespacedKey("manna", "notify_off")

        fun isMuted(player: Player): Boolean = player.persistentDataContainer.has(MUTED, PersistentDataType.BYTE)

        fun mute(
            player: Player,
            muted: Boolean,
        ) {
            if (muted) {
                player.persistentDataContainer.set(MUTED, PersistentDataType.BYTE, 1)
            } else {
                player.persistentDataContainer.remove(MUTED)
            }
        }

        private const val AXES = 3
        private val TEXTS = setOf("message", "broadcast", "actionbar", "title")
        private const val AREA_KEY = 3L
        private const val TOP_TAKERS = 3
        private const val REGION_SIZE = 16
        private const val RGB = 0xFFFFFF
        private const val ROUND = 100.0
        private const val FULL_TURN = 360.0
        private const val WIND = 45.0
        private const val HALF_WIND = 22.5
        private val WINDS =
            listOf("north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west")
        private const val HALF = 0.5
        private const val MOB_RADIUS = 4
        const val HALF_DIAGONAL = 0.71
        private const val DEFAULT_RADIUS = 32.0
        private const val MESSAGE_RADIUS = 32.0
        private const val TITLE_RADIUS = 64.0
        private const val EFFECT_RADIUS = 8.0
        private const val MILLIS_PER_TICK = 50.0
        private const val MILLIS_PER_SECOND = 1000
        private const val SECONDS_PER_MINUTE = 60
        private const val FADE = 500L
        private const val STAY = 3_500L
    }
}

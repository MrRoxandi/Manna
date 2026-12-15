// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.command

import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.ArgumentBuilder
import com.mojang.brigadier.context.CommandContext
import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.core.command.MannaCommands.Companion.DEBUG
import dev.roxandi.manna.core.command.MannaCommands.Companion.FLARE
import dev.roxandi.manna.core.command.MannaCommands.Companion.ID
import dev.roxandi.manna.core.command.MannaCommands.Companion.LOOT
import dev.roxandi.manna.core.command.MannaCommands.Companion.POINTS
import dev.roxandi.manna.core.command.MannaCommands.Companion.RESTART
import dev.roxandi.manna.core.command.MannaCommands.Companion.SCHEDULE
import dev.roxandi.manna.core.command.MannaCommands.Companion.START
import dev.roxandi.manna.core.command.MannaCommands.Companion.STOP
import dev.roxandi.manna.core.command.MannaCommands.Companion.arg
import dev.roxandi.manna.core.command.MannaCommands.Companion.argument
import dev.roxandi.manna.core.command.MannaCommands.Companion.decimal
import dev.roxandi.manna.core.command.MannaCommands.Companion.integer
import dev.roxandi.manna.core.command.MannaCommands.Companion.literal
import dev.roxandi.manna.core.command.MannaCommands.Companion.perm
import dev.roxandi.manna.core.command.MannaCommands.Companion.reply
import dev.roxandi.manna.core.command.MannaCommands.Companion.suggest
import dev.roxandi.manna.core.command.MannaCommands.Companion.word
import dev.roxandi.manna.core.container.LootFiles
import dev.roxandi.manna.core.container.LootItem
import dev.roxandi.manna.core.runtime.MannaCore
import dev.roxandi.manna.core.storage.DropPoint
import dev.roxandi.manna.core.storage.StoredPoint
import dev.roxandi.manna.engine.schedule.ScheduleState
import dev.roxandi.manna.engine.schedule.SpawnRequest
import io.papermc.paper.command.brigadier.CommandSourceStack
import net.kyori.adventure.text.Component
import org.bukkit.Location
import org.bukkit.block.Container
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import java.time.Instant
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText

private typealias Context = CommandContext<CommandSourceStack>

/**
 * The commands that change the drops, the schedules, the pools and the server (DSL section 16). A command answers each
 * wrong argument at once, so its handlers return early by design.
 */
@Suppress("TooManyFunctions", "ReturnCount")
internal class Admin(
    private val host: CommandHost,
) {
    private val watchers = HashMap<String, MutableSet<CommandSender>>()

    private fun core(context: Context): MannaCore? =
        host.core ?: null.also { reply(context, listOf("Manna is not running")) }

    // R-CMD-03: `start <type> [here | at x y z [world] | near <player>] [--now] [--force]`.
    fun start(): ArgumentBuilder<CommandSourceStack, *> {
        val type =
            word("type").suggests(
                suggest {
                    host.core
                        ?.snapshot
                        ?.drops
                        ?.keys
                        .orEmpty()
                },
            )
        val flags = { argument("flags", StringArgumentType.greedyString()).suggests(suggest { FLAGS }) }
        return literal("start").requires(perm(START)).then(
            type
                .executes { start(it, null) }
                .then(flags().executes { start(it, null) })
                .then(
                    literal("here")
                        .executes { start(it, here(it)) }
                        .then(flags().executes { start(it, here(it)) }),
                ).then(
                    literal("at").then(
                        decimal("x").then(
                            decimal("y").then(
                                decimal("z")
                                    .executes { start(it, at(it)) }
                                    .then(flags().executes { start(it, at(it)) }),
                            ),
                        ),
                    ),
                ).then(
                    literal("near").then(
                        word("player")
                            .suggests { context, builder ->
                                val names = context.source.sender.server.onlinePlayers
                                names
                                    .map { it.name }
                                    .filter {
                                        it.startsWith(
                                            builder.remaining,
                                            ignoreCase = true,
                                        )
                                    }.forEach(builder::suggest)
                                builder.buildFuture()
                            }.executes { start(it, near(it)) }
                            .then(flags().executes { start(it, near(it)) }),
                    ),
                ),
        )
    }

    private fun start(
        context: Context,
        point: Result<DropPoint>?,
    ): Int {
        val core = core(context) ?: return 0
        val failed = point?.exceptionOrNull()
        if (failed != null) return reply(context, listOf(failed.message.orEmpty()))
        val words = optional(context, "flags")?.split(' ').orEmpty()
        val at = point?.getOrNull()?.let { it.copy(world = words.firstOrNull { w -> !w.startsWith("--") } ?: it.world) }
        val request =
            SpawnRequest(
                StringArgumentType.getString(context, "type"),
                "command:${context.source.sender.name}",
                core.clock.nowMillis,
            )
        core.start(request, at, force = "--force" in words, now = "--now" in words) {
            context.source.sender.sendMessage(Component.text(it))
        }
        return 1
    }

    private fun here(context: Context): Result<DropPoint> =
        context.source.location.let { Result.success(DropPoint(it.world.name, it.x, it.y, it.z)) }

    private fun at(context: Context): Result<DropPoint> {
        val world = context.source.location.world.name
        return Result.success(DropPoint(world, number(context, "x"), number(context, "y"), number(context, "z")))
    }

    private fun near(context: Context): Result<DropPoint> {
        val name = arg(context, "player")
        val player =
            context.source.sender.server
                .getPlayerExact(name)
                ?: return Result.failure(IllegalStateException("no player $name"))
        return Result.success(player.location.let { DropPoint(it.world.name, it.x, it.y, it.z) })
    }

    fun stop(): ArgumentBuilder<CommandSourceStack, *> =
        literal("stop").requires(perm(STOP)).then(
            word()
                .suggests(
                    suggest {
                        host.core
                            ?.manager
                            ?.drops
                            ?.map { it.id.value }
                            .orEmpty() + "all"
                    },
                ).executes { stop(it, keep = false) }
                .then(literal("--keep-loot").executes { stop(it, keep = true) }),
        )

    private fun stop(
        context: Context,
        keep: Boolean,
    ): Int {
        val core = core(context) ?: return 0
        val id = arg(context, ID)
        val ids = if (id == "all") core.manager.drops.map { it.id } else listOf(DropId(id))
        val stopped = ids.count { core.manager.stop(it, "command", keep) != null }
        return reply(context, listOf(if (stopped == 0) "no drop $id" else "stopped $stopped"))
    }

    fun teleport(context: Context): Int {
        val player = context.source.sender as? Player ?: return reply(context, listOf("only a player can teleport"))
        val drop = host.core?.manager?.find(DropId(arg(context, ID))) ?: return reply(context, listOf("no drop"))
        val point = drop.point
        val world = player.server.getWorld(point.world) ?: return reply(context, listOf("no world ${point.world}"))
        player.teleportAsync(Location(world, point.x, point.y + 1, point.z))
        return 1
    }

    // R-SCH-08: pause and resume are stored, skip skips the next moment, next tells the time, the hint and the limits.
    fun schedule(): ArgumentBuilder<CommandSourceStack, *> {
        val id = {
            word().suggests(
                suggest {
                    host.core
                        ?.schedules
                        ?.states
                        ?.keys
                        .orEmpty()
                },
            )
        }
        val change = { name: String, transform: (ScheduleState) -> ScheduleState ->
            literal(name).then(
                id().executes { context ->
                    val done = core(context)?.schedules?.change(arg(context, ID), transform) ?: false
                    reply(
                        context,
                        listOf(if (done) "${arg(context, ID)}: $name" else "no schedule ${arg(context, ID)}"),
                    )
                },
            )
        }
        return literal("schedule")
            .requires(perm(SCHEDULE))
            .then(literal("list").executes { context -> reply(context, scheduleList()) })
            .then(change("pause", ScheduleState::pause))
            .then(change("resume", ScheduleState::resume))
            .then(change("skip", ScheduleState::skip))
            .then(literal("next").then(id().executes { context -> reply(context, scheduleNext(arg(context, ID))) }))
    }

    private fun scheduleList(): List<String> =
        host.core
            ?.schedules
            ?.states
            .orEmpty()
            .map { (id, state) ->
                "$id ${if (state.paused) "paused" else "next ${state.nextAt?.let(Instant::ofEpochMilli)}"}"
            }.ifEmpty { listOf("no schedules") }

    private fun scheduleNext(id: String): List<String> {
        val core = host.core ?: return listOf("Manna is not running")
        val state = core.schedules.states[id] ?: return listOf("no schedule $id")
        val active = core.manager.size
        return listOf(
            "$id next ${state.nextAt?.let(Instant::ofEpochMilli) ?: "never"}${if (state.paused) ", paused" else ""}",
            "last picked ${state.lastPicked ?: "none"} (a hint, not a promise)",
            "active drops $active of ${core.snapshot.config.maxActive}",
        )
    }

    // R-LOC-04: the points of a pool are stored in the database and survive a restart.
    fun points(): ArgumentBuilder<CommandSourceStack, *> {
        val pool = {
            word("pool").suggests(
                suggest {
                    host.core
                        ?.poolPoints
                        ?.map { it.pool }
                        ?.toSet()
                        .orEmpty()
                },
            )
        }
        return literal("points")
            .requires(perm(POINTS))
            .then(literal("add").then(pool().then(word().executes(::addPoint))))
            .then(
                literal("remove").then(
                    pool().then(
                        word()
                            .suggests(
                                suggest {
                                    host.core
                                        ?.poolPoints
                                        ?.map { it.id }
                                        .orEmpty()
                                },
                            ).executes(::removePoint),
                    ),
                ),
            ).then(
                literal("list").executes { context ->
                    val pools =
                        host.core
                            ?.poolPoints
                            .orEmpty()
                            .groupingBy { it.pool }
                            .eachCount()
                    reply(context, pools.map { (id, count) -> "$id: $count" }.ifEmpty { listOf("no pools") })
                },
            ).then(
                literal("show").then(
                    pool().executes { context ->
                        val points =
                            host.core
                                ?.poolPoints
                                .orEmpty()
                                .filter { it.pool == arg(context, "pool") }
                        reply(
                            context,
                            points
                                .map { "${it.id} ${it.world} ${it.x.toInt()} ${it.y.toInt()} ${it.z.toInt()}" }
                                .ifEmpty { listOf("no points") },
                        )
                    },
                ),
            )
    }

    private fun addPoint(context: Context): Int {
        val core = core(context) ?: return 0
        val at = context.source.location
        val point = StoredPoint(arg(context, "pool"), arg(context, ID), at.world.name, at.x, at.y, at.z)
        core.poolPoints.removeIf { it.pool == point.pool && it.id == point.id }
        core.poolPoints += point
        core.store.write("point") { it.savePoint(point) }
        return reply(context, listOf("${point.pool}/${point.id} added"))
    }

    private fun removePoint(context: Context): Int {
        val core = core(context) ?: return 0
        val pool = arg(context, "pool")
        val id = arg(context, ID)
        if (!core.poolPoints.removeIf { it.pool == pool && it.id == id }) {
            return reply(
                context,
                listOf("no point $pool/$id"),
            )
        }
        core.store.write("point") { it.removePoint(pool, id) }
        return reply(context, listOf("$pool/$id removed"))
    }

    /** `loot roll <table> [N]`: N rolls of a table, the items summed, the drop not touched. */
    fun roll(): ArgumentBuilder<CommandSourceStack, *> {
        val table =
            word("table").suggests(
                suggest {
                    host.core
                        ?.snapshot
                        ?.loot
                        ?.keys
                        .orEmpty()
                },
            )
        return literal("roll").requires(perm(LOOT)).then(
            table
                .executes { roll(it, DEFAULT_ROLLS) }
                .then(integer("n").executes { roll(it, it.getArgument("n", Int::class.java)) }),
        )
    }

    /** `loot from-chest <table> [pool]`: the chest the player looks at becomes a pool of `bytes` entries (R-CMD-05). */
    fun fromChest(): ArgumentBuilder<CommandSourceStack, *> =
        literal("from-chest").requires(perm(LOOT)).then(
            word("table").executes { fromChest(it, null) }.then(
                word("pool").executes { fromChest(it, arg(it, "pool")) },
            ),
        )

    @Suppress("ReturnCount") // one answer per way it can fail
    private fun fromChest(
        context: Context,
        pool: String?,
    ): Int {
        val core = core(context) ?: return 0
        val table = arg(context, "table")
        val player =
            context.source.sender as? Player ?: return reply(context, listOf("only a player can look at a chest"))
        if (!TABLE_ID.matches(table)) return reply(context, listOf("not a table id: $table"))
        val stacks =
            (player.getTargetBlockExact(CHEST_REACH)?.state as? Container)
                ?.inventory
                ?.contents
                ?.filterNotNull()
                ?.filter { !it.isEmpty }
                .orEmpty()
        if (stacks.isEmpty()) return reply(context, listOf("look at a chest or a barrel with items in it"))
        val file =
            core.plugin.dataFolder
                .toPath()
                .resolve("loot")
                .resolve("$table.yml")
        val existing = if (file.exists()) file.readText() else null
        val text =
            if (existing == null) {
                LootFiles.create(pool, stacks)
            } else {
                LootFiles.append(existing, pool, stacks)
                    ?: return reply(context, listOf("$table.yml has no block list under pools:"))
            }
        file.parent.createDirectories()
        file.writeText(text)
        return reply(context, listOf("wrote ${stacks.size} items to loot/$table.yml; /manna reload applies them"))
    }

    private fun roll(
        context: Context,
        times: Int,
    ): Int {
        val core = core(context) ?: return 0
        val id = arg(context, "table")
        val base = core.clock.nowMillis
        val rolls =
            (0 until minOf(times, MAX_ROLLS)).map {
                core.loot.rollTable(id, base + it)
                    ?: return reply(context, listOf("no table $id"))
            }
        return reply(context, listOf("${rolls.size} rolls of $id") + summary(rolls))
    }

    // R-LOOT-09: the average count per roll, how often each entry fell and how the rarities were spread.
    private fun summary(rolls: List<List<LootItem>>): List<String> {
        val n = rolls.size.coerceAtLeast(1)
        val items = rolls.flatten()
        val entries = items.groupBy { it.label }.entries.sortedByDescending { it.value.size }
        return listOf(
            "average ${"%.2f".format(items.size.toDouble() / n)} entries, ${items.sumOf { it.amount } / n} items",
        ) +
            entries.map { (label, hits) ->
                "$label: ${percent(
                    hits.size,
                    n,
                )} of rolls, average x${"%.1f".format(hits.sumOf { it.amount }.toDouble() / hits.size)}"
            } +
            items.groupingBy { it.rarity }.eachCount().entries.sortedByDescending { it.value }.map { (rarity, count) ->
                "rarity $rarity: ${percent(count, items.size)}"
            }
    }

    private fun percent(
        part: Int,
        whole: Int,
    ) = "%.1f%%".format(part * PERCENT / whole.coerceAtLeast(1))

    // R-COND-04: `restart-at <HH:mm | duration | cancel>` feeds `restart_soon(d)`.
    fun restartAt(): ArgumentBuilder<CommandSourceStack, *> =
        literal("restart-at").requires(perm(RESTART)).then(
            argument("when", StringArgumentType.greedyString()).executes { context ->
                val core = core(context) ?: return@executes 0
                val text = StringArgumentType.getString(context, "when").trim()
                if (text == "cancel") {
                    host.announceRestart(null)
                    return@executes reply(context, listOf("no restart announced"))
                }
                val at = restartTime(text, core) ?: return@executes reply(context, listOf("not a time: $text"))
                host.announceRestart(at)
                reply(context, listOf("restart announced at $at"))
            },
        )

    private fun restartTime(
        text: String,
        core: MannaCore,
    ): Instant? {
        val now = Instant.ofEpochMilli(core.clock.nowMillis)
        CLOCK_TIME.matchEntire(text)?.let { match ->
            val (hour, minute) = match.destructured
            if (hour.toInt() > LAST_HOUR || minute.toInt() > LAST_MINUTE) return null
            val today = ZonedDateTime.ofInstant(now, core.clock.zone).with(LocalTime.of(hour.toInt(), minute.toInt()))
            return (if (today.toInstant().isAfter(now)) today else today.plusDays(1)).toInstant()
        }
        val parts = DURATION.findAll(text).toList()
        if (parts.isEmpty() || parts.joinToString("") { it.value } != text.replace(" ", "")) return null
        val millis = parts.sumOf { part -> part.groupValues[1].toLong() * UNITS.getValue(part.groupValues[2]) }
        return now.plusMillis(millis)
    }

    // `debug <id>` streams the steps of a drop to the sender until asked again; `debug perf` reports the last minute.
    fun debug(): ArgumentBuilder<CommandSourceStack, *> =
        literal("debug")
            .requires(perm(DEBUG))
            .then(literal("perf").executes { context -> reply(context, perf()) })
            .then(
                word()
                    .suggests(
                        suggest {
                            host.core
                                ?.manager
                                ?.drops
                                ?.map { it.id.value }
                                .orEmpty()
                        },
                    ).executes { context ->
                        val core = core(context) ?: return@executes 0
                        val id = arg(context, ID)
                        val senders = watchers.getOrPut(id) { HashSet() }
                        val on = senders.add(context.source.sender)
                        if (!on) senders.remove(context.source.sender)
                        core.manager.trace = { drop, input, result ->
                            watchers[drop.id.value]?.forEach { sender ->
                                val intents = result.intents.joinToString { it::class.simpleName.orEmpty() }
                                sender.sendMessage(
                                    Component.text("${drop.id.value} ${input::class.simpleName} -> [$intents]"),
                                )
                            }
                        }
                        reply(context, listOf(if (on) "tracing $id" else "not tracing $id"))
                    },
            )

    private fun perf(): List<String> {
        val report = host.core?.runtime?.report() ?: return listOf("Manna is not running")
        val ms = { nanos: Long -> "%.2f ms".format(nanos / NANOS_PER_MILLI) }
        return listOf(
            "${report.ticks} ticks: max ${ms(report.maxNanos)}, p99 ${ms(report.p99Nanos)}, " +
                "p95 ${ms(report.p95Nanos)}, mean ${ms(report.meanNanos)}",
        ) +
            report.byKindNanos.entries
                .sortedByDescending { it.value }
                .map { (kind, nanos) -> "  $kind ${ms(nanos)}" }
    }

    // `/manna flare give <player> <flare> [amount]` (R-FLR-01).
    fun flare(): ArgumentBuilder<CommandSourceStack, *> =
        literal("flare").requires(perm(FLARE)).then(
            literal("give").then(
                word("player")
                    .suggests(
                        suggest {
                            host.core
                                ?.plugin
                                ?.server
                                ?.onlinePlayers
                                ?.map { it.name }
                                .orEmpty()
                        },
                    ).then(
                        word("flare")
                            .suggests(
                                suggest {
                                    host.core
                                        ?.snapshot
                                        ?.flares
                                        ?.keys
                                        .orEmpty()
                                },
                            ).executes { giveFlare(it, 1) }
                            .then(
                                integer(
                                    "amount",
                                ).executes { giveFlare(it, IntegerArgumentType.getInteger(it, "amount")) },
                            ),
                    ),
            ),
        )

    private fun giveFlare(
        context: Context,
        amount: Int,
    ): Int {
        val core = core(context) ?: return 0
        val flare = core.snapshot.flares[arg(context, "flare")]
        val player = core.plugin.server.getPlayerExact(arg(context, "player"))
        return when {
            flare == null -> {
                reply(context, listOf("no flare ${arg(context, "flare")}"))
            }

            player == null -> {
                reply(context, listOf("${arg(context, "player")} is not online"))
            }

            else -> {
                core.flares.give(player, flare, amount)
                reply(context, listOf("gave $amount of ${flare.id} to ${player.name}"))
            }
        }
    }

    private fun optional(
        context: Context,
        name: String,
    ): String? = runCatching { StringArgumentType.getString(context, name) }.getOrNull()

    private fun number(
        context: Context,
        name: String,
    ): Double = context.getArgument(name, Double::class.java)

    private companion object {
        val TABLE_ID = Regex("[a-z0-9_-]+")
        const val DEFAULT_ROLLS = 1000
        const val PERCENT = 100.0
        const val CHEST_REACH = 6
        val FLAGS = listOf("--now", "--force", "--now --force")
        val CLOCK_TIME = Regex("(\\d{1,2}):(\\d{2})")
        val DURATION = Regex("(\\d+)([smhd])")
        val UNITS =
            mapOf(
                "s" to TimeUnit.SECONDS.toMillis(1),
                "m" to TimeUnit.MINUTES.toMillis(1),
                "h" to TimeUnit.HOURS.toMillis(1),
                "d" to TimeUnit.DAYS.toMillis(1),
            )
        const val LAST_HOUR = 23
        const val LAST_MINUTE = 59
        const val MAX_ROLLS = 1000
        const val NANOS_PER_MILLI = 1_000_000.0
    }
}

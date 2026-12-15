// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.command

import com.mojang.brigadier.arguments.DoubleArgumentType
import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.ArgumentBuilder
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.builder.RequiredArgumentBuilder
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.suggestion.SuggestionProvider
import com.mojang.brigadier.tree.LiteralCommandNode
import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.core.action.DropActions
import dev.roxandi.manna.core.runtime.MannaCore
import dev.roxandi.manna.core.storage.DropPoint
import dev.roxandi.manna.engine.schedule.ScheduleState
import dev.roxandi.manna.engine.schedule.SpawnRequest
import dev.roxandi.quill.core.Diagnostic
import io.papermc.paper.command.brigadier.CommandSourceStack
import net.kyori.adventure.text.Component
import org.bukkit.entity.Player
import java.time.Instant

/** What the commands ask of the plugin: the running core and the content, which a reload replaces. */
internal interface CommandHost {
    val core: MannaCore?

    /** Compiles the content without replacing the snapshot (R-CMD-04). */
    fun validate(): List<Diagnostic>

    /** Compiles the content and, without errors, restarts the core on it; with errors the old one stays (R-CMD-04). */
    fun reload(): List<Diagnostic>

    fun announceRestart(at: Instant?)
}

/**
 * The `/manna` tree of DSL section 16 on Brigadier (R-CMD-01, R-CMD-02): each branch requires its permission and
 * suggests the ids of types, drops, schedules, pools and tables. Each command answers its sender in plain text.
 */
internal class MannaCommands(
    private val host: CommandHost,
) {
    private val inspect = Inspect(host)
    private val admin = Admin(host)

    fun tree(): LiteralCommandNode<CommandSourceStack> =
        literal("manna")
            .then(admin.start())
            .then(admin.stop())
            .then(literal("list").requires(perm(LIST)).executes { reply(it, inspect.list()) })
            .then(literal("packs").requires(perm(LIST)).executes { reply(it, inspect.packs()) })
            .then(literal("info").requires(perm(LIST)).then(dropId().executes { reply(it, inspect.info(arg(it, ID))) }))
            .then(literal("tp").requires(perm(LIST)).then(dropId().executes { admin.teleport(it) }))
            .then(admin.schedule())
            .then(admin.points())
            .then(admin.flare())
            .then(literal("loot").requires(perm(LOOT)).then(admin.roll()).then(admin.fromChest()))
            .then(
                literal(
                    "validate",
                ).requires(perm(RELOAD)).executes { reply(it, diagnostics(host.validate(), "valid")) },
            ).then(
                literal("reload").requires(perm(RELOAD)).executes { reply(it, diagnostics(host.reload(), "reloaded")) },
            ).then(admin.restartAt())
            .then(
                literal("log")
                    .requires(perm(LOG))
                    .then(
                        literal("player").then(
                            word("player")
                                .executes { logPlayer(it, DEFAULT_LOG_DAYS) }
                                .then(
                                    integer(
                                        "days",
                                    ).executes { logPlayer(it, IntegerArgumentType.getInteger(it, "days")) },
                                ),
                        ),
                    ).then(dropId().executes(::log)),
            ).then(admin.debug())
            .then(literal("next").requires(perm(PLAYER)).executes { reply(it, inspect.next()) })
            .then(
                literal("notify")
                    .requires(perm(PLAYER))
                    .then(literal("on").executes { notify(it, on = true) })
                    .then(literal("off").executes { notify(it, on = false) }),
            ).build()

    // The audit is read on the storage thread; the sender may be told from there.
    private fun log(context: CommandContext<CommandSourceStack>): Int {
        inspect.log(arg(context, ID)).thenAccept { reply(context, it) }
        return 1
    }

    private fun logPlayer(
        context: CommandContext<CommandSourceStack>,
        days: Int,
    ): Int {
        inspect.player(arg(context, "player"), days).thenAccept { reply(context, it) }
        return 1
    }

    private fun notify(
        context: CommandContext<CommandSourceStack>,
        on: Boolean,
    ): Int {
        val player =
            context.source.sender as? Player ?: return reply(context, listOf("only a player has notifications"))
        DropActions.mute(player, !on)
        return reply(context, listOf(if (on) "notifications on" else "notifications off"))
    }

    private fun diagnostics(
        found: List<Diagnostic>,
        fine: String,
    ): List<String> = found.map { it.toString() }.ifEmpty { listOf(fine) }

    internal companion object {
        const val START = "manna.admin.start"
        const val STOP = "manna.admin.stop"
        const val LIST = "manna.admin.list"
        const val SCHEDULE = "manna.admin.schedule"
        const val POINTS = "manna.admin.points"
        const val LOOT = "manna.admin.loot"
        const val RELOAD = "manna.admin.reload"
        const val RESTART = "manna.admin.restart"
        const val LOG = "manna.admin.log"
        const val DEFAULT_LOG_DAYS = 7
        const val DEBUG = "manna.admin.debug"
        const val FLARE = "manna.admin.flare"
        const val PLAYER = "manna.player"
        const val ID = "id"

        fun literal(name: String): LiteralArgumentBuilder<CommandSourceStack> = LiteralArgumentBuilder.literal(name)

        fun <T> argument(
            name: String,
            type: com.mojang.brigadier.arguments.ArgumentType<T>,
        ): RequiredArgumentBuilder<CommandSourceStack, T> = RequiredArgumentBuilder.argument(name, type)

        fun perm(permission: String): (CommandSourceStack) -> Boolean = { it.sender.hasPermission(permission) }

        fun arg(
            context: CommandContext<CommandSourceStack>,
            name: String,
        ): String = StringArgumentType.getString(context, name)

        fun reply(
            context: CommandContext<CommandSourceStack>,
            lines: List<String>,
        ): Int {
            lines.forEach { context.source.sender.sendMessage(Component.text(it)) }
            return 1
        }

        fun suggest(values: () -> Collection<String>): SuggestionProvider<CommandSourceStack> =
            SuggestionProvider { _, builder ->
                val prefix = builder.remainingLowerCase.removePrefix("\"")
                values().filter { it.startsWith(prefix) }.sorted().forEach {
                    builder.suggest(StringArgumentType.escapeIfRequired(it))
                }
                builder.buildFuture()
            }

        fun word(name: String = ID): RequiredArgumentBuilder<CommandSourceStack, String> =
            argument(name, StringArgumentType.string())

        fun integer(
            name: String,
            min: Int = 1,
        ): RequiredArgumentBuilder<CommandSourceStack, Int> = argument(name, IntegerArgumentType.integer(min))

        fun decimal(name: String): RequiredArgumentBuilder<CommandSourceStack, Double> =
            argument(name, DoubleArgumentType.doubleArg())
    }

    private fun dropId() =
        word().suggests(
            suggest {
                host.core
                    ?.manager
                    ?.drops
                    ?.map { it.id.value }
                    .orEmpty()
            },
        )
}

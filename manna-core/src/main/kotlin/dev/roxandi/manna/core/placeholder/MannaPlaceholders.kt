// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.placeholder

import dev.roxandi.manna.api.placeholder.PlaceholderValues
import dev.roxandi.manna.core.runtime.ActiveDrop
import dev.roxandi.manna.core.runtime.MannaCore
import org.bukkit.entity.Player
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * The values of DSL section 15. They are read on the main thread of the server, where the plugins that ask for a
 * placeholder run. A key that needs a player and gets none, or that nothing matches, gives null.
 */
internal class MannaPlaceholders(
    private val core: () -> MannaCore?,
) : PlaceholderValues {
    private val looted = ConcurrentHashMap<String, Pair<String, Int>>()

    /** Counts [items] taken by [player] today, as `%manna_player_looted_today%` shows. */
    fun taken(
        player: String,
        items: Int,
    ) {
        val day = day()
        looted.merge(player, day to items) { old, new -> if (old.first == day) day to old.second + items else new }
    }

    override fun resolve(
        key: String,
        player: Player?,
    ): String? {
        val core = core() ?: return null
        return when {
            key == "next_in" -> nextIn(core)
            key == "next_type" -> next(core)?.value?.lastPicked.orEmpty()
            key == "active_count" -> core.manager.size.toString()
            key.startsWith("active_") -> active(core, key.removePrefix("active_"))
            player == null -> null
            else -> forPlayer(core, key, player)
        }
    }

    private fun forPlayer(
        core: MannaCore,
        key: String,
        player: Player,
    ): String? =
        when (key) {
            "player_looted_today" -> today(player.name).toString()
            "nearest_distance" -> nearest(core, player)?.second?.toInt()?.toString()
            "nearest_direction" -> nearest(core, player)?.first?.let { direction(player, it) }
            else -> null
        }

    private fun day(): String = (core()?.clock?.nowMillis ?: 0L).div(MILLIS_PER_DAY).toString()

    private fun today(name: String): Int = looted[name]?.takeIf { it.first == day() }?.second ?: 0

    private fun next(core: MannaCore) =
        core.schedules.states.entries
            .filter { !it.value.paused && it.value.nextAt != null }
            .minByOrNull { checkNotNull(it.value.nextAt) }

    private fun nextIn(core: MannaCore): String {
        val at = next(core)?.value?.nextAt ?: return ""
        val seconds = ((at - core.clock.nowMillis).coerceAtLeast(0) + MILLIS - 1) / MILLIS
        val hours = seconds / SECONDS_PER_HOUR
        val rest = seconds % SECONDS_PER_HOUR
        return if (hours > 0) {
            "%d:%02d:%02d".format(hours, rest / SECONDS_PER_MINUTE, rest % SECONDS_PER_MINUTE)
        } else {
            "%02d:%02d".format(rest / SECONDS_PER_MINUTE, rest % SECONDS_PER_MINUTE)
        }
    }

    // `active_<n>_<field>`: the n-th active drop by time of creation, counted from 1.
    private fun active(
        core: MannaCore,
        rest: String,
    ): String? {
        val index = rest.substringBefore('_').toIntOrNull()
        val drop =
            index?.let {
                core.manager.drops
                    .sortedBy { it.state.since }
                    .getOrNull(it - 1)
            }
        val field = FIELDS[rest.substringAfter('_', "")]
        return when {
            index == null || field == null -> null
            drop == null -> ""
            else -> core.actions.substitutions(drop)[field]?.toString()
        }
    }

    private fun nearest(
        core: MannaCore,
        player: Player,
    ): Pair<ActiveDrop, Double>? =
        core.manager.drops
            .filter { it.point.world == player.world.name }
            .map { it to hypot(it.point.x - player.location.x, it.point.z - player.location.z) }
            .minByOrNull { it.second }

    // The compass side of the drop from the player; north is negative z, as in the game.
    private fun direction(
        player: Player,
        drop: ActiveDrop,
    ): String {
        val angle = Math.toDegrees(atan2(drop.point.x - player.location.x, -(drop.point.z - player.location.z)))
        val sector = Math.floorMod(Math.round(angle / SECTOR).toInt(), SIDES.size)
        return SIDES[sector]
    }

    private companion object {
        const val MILLIS = 1000L
        const val MILLIS_PER_DAY = 86_400_000L
        const val SECONDS_PER_MINUTE = 60L
        const val SECONDS_PER_HOUR = 3600L
        const val SECTOR = 45.0
        val FIELDS =
            mapOf(
                "name" to "drop.name",
                "x" to "x",
                "z" to "z",
                "area" to "area",
                "phase" to "phase.label",
                "left" to "phase.left",
            )
        val SIDES = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
    }
}

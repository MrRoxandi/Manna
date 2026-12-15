// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core

import dev.roxandi.manna.core.runtime.PlayerDispatch
import dev.roxandi.manna.core.storage.DropPoint
import org.bukkit.Location
import org.bukkit.Server
import org.bukkit.entity.Player

/** A [PlayerDispatch] for the tests of MockBukkit: every task runs on the calling thread, as on Paper. */
internal class TestPlayerDispatch(
    private val server: Server,
) : PlayerDispatch {
    override fun onCoordinator(task: () -> Unit) = task()

    override fun forPlayer(
        player: Player,
        task: () -> Unit,
    ) = task()

    override fun region(
        location: Location,
        task: () -> Unit,
    ) = task()

    override fun online(): List<Player> = server.onlinePlayers.toList()

    override fun near(
        point: DropPoint,
        radius: Double,
    ): List<Player> {
        val world = server.getWorld(point.world) ?: return emptyList()
        val center = Location(world, point.x, point.y, point.z)
        return server.onlinePlayers.filter { it.world == world && it.location.distance(center) <= radius }
    }

    override fun locationOf(player: Player): Location? = player.location
}

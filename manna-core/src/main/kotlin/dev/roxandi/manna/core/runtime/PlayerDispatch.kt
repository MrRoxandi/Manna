// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.runtime

import dev.roxandi.manna.core.storage.DropPoint
import org.bukkit.Location
import org.bukkit.entity.Player

/**
 * Hands a player-facing effect to the thread that owns the player (R-NTF, P5-02f). A reader of the world snapshot
 * answers [online] and [near] without touching a live entity, so a notification never reads another region's data.
 */
internal interface PlayerDispatch {
    fun onCoordinator(task: () -> Unit)

    fun forPlayer(
        player: Player,
        task: () -> Unit,
    )

    fun region(
        location: Location,
        task: () -> Unit,
    )

    fun online(): List<Player>

    fun near(
        point: DropPoint,
        radius: Double,
    ): List<Player>

    fun locationOf(player: Player): Location?
}

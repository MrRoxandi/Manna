// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.container

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.provider.ContainerProvider
import dev.roxandi.manna.core.runtime.ActiveDrop
import dev.roxandi.manna.core.runtime.IntentApplier
import dev.roxandi.manna.engine.domain.ContainerKind
import dev.roxandi.manna.engine.machine.DropPhase
import dev.roxandi.manna.engine.machine.Intent
import org.bukkit.Location
import org.bukkit.Server

/**
 * `container.type: furniture` (DSL section 3.2): the furniture of a bridge stands at the point of a landed drop and
 * goes away with it; the loot stays in the virtual container. Without the bridge the drop keeps its display
 * (`MN-BRG-001`).
 */
internal class FurnitureCrates(
    private val server: Server,
    private val provider: () -> ContainerProvider?,
    private val warn: (String) -> Unit,
) : IntentApplier {
    private val placed = HashSet<DropId>()
    private var warned = false

    override fun apply(
        drop: ActiveDrop,
        intents: List<Intent>,
    ) {
        if (drop.type.container.type != ContainerKind.FURNITURE) return
        if (drop.state.phase == DropPhase.ENDED) {
            placed.remove(drop.id)
            provider()?.remove(at(drop))
        } else if (drop.state.phase in STANDING && placed.add(drop.id)) {
            place(drop)
        }
    }

    // A crate left by a restart is removed first, so a drop never has two.
    private fun place(drop: ActiveDrop) {
        val furniture = drop.type.container.furniture
        val bridge = provider()
        if (bridge == null || furniture == null) {
            if (!warned) warn("MN-BRG-001: container.type furniture needs a furniture bridge and container.furniture")
            warned = true
            return
        }
        bridge.remove(at(drop))
        if (!bridge.place(at(drop), furniture, drop.type.container.rows, drop.type.name)) {
            warn("the furniture $furniture of drop ${drop.id} was not placed")
        }
    }

    private fun at(drop: ActiveDrop) =
        Location(server.getWorld(drop.point.world), drop.point.x, drop.point.y, drop.point.z)

    private companion object {
        val STANDING = setOf(DropPhase.LANDED, DropPhase.OPENING, DropPhase.REVEALING, DropPhase.OPEN)
    }
}

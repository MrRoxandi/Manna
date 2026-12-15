// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.compass

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.core.runtime.ActiveDrop
import dev.roxandi.manna.core.runtime.PlayerDispatch
import dev.roxandi.manna.engine.machine.DropPhase
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

/** What the compasses ask of the rest of the runtime. */
internal interface CompassHost {
    val drops: Collection<ActiveDrop>

    fun find(id: DropId): ActiveDrop?

    /** The text of a lang key, or null. */
    fun text(key: String): String?
}

/**
 * The compass of R-NTF-05 and the navigation of R-NTF-06. `give_compass` hands out a compass with `manna:tracker` set
 * to `nearest` or to the id of one drop; every two seconds the target of each carrier is set. When the drop of a
 * compass has ended, `on_end: next` points it at the nearest one and `remove` takes the compass away. A player with a
 * compass in a hand, or within [navRadius] blocks of a drop, sees the arrow and the distance in the action bar every
 * 10 ticks.
 */
internal class Compasses(
    private val host: CompassHost,
    private val onEnd: String,
    private val navRadius: Int,
    private val players: PlayerDispatch,
) {
    private val miniMessage = MiniMessage.miniMessage()

    /** Gives a compass that tracks [drop], or the nearest drop when [drop] is null. */
    fun give(
        player: Player,
        drop: ActiveDrop?,
    ) {
        players.forPlayer(player) { giveLocal(player, drop) }
    }

    private fun giveLocal(
        player: Player,
        drop: ActiveDrop?,
    ) {
        val stack = ItemStack(Material.COMPASS)
        stack.editMeta { meta ->
            meta.displayName(miniMessage.deserialize(host.text("manna.compass_name") ?: "<gold>Drop tracker"))
            meta.setMaxStackSize(1)
            meta.persistentDataContainer.set(TRACKER, PersistentDataType.STRING, drop?.id?.value ?: NEAREST)
        }
        player.inventory
            .addItem(stack)
            .values
            .forEach { player.world.dropItemNaturally(player.location, it) }
        update(player)
    }

    /** One tick of the heartbeat. */
    fun tick(tick: Long) {
        if (tick % TARGET_EVERY_TICKS ==
            0L
        ) {
            players.online().forEach { player -> players.forPlayer(player) { update(player) } }
        }
        if (tick % NAV_EVERY_TICKS ==
            0L
        ) {
            players.online().forEach { player -> players.forPlayer(player) { navigate(player) } }
        }
    }

    // R-NTF-05: the target of every tracker of the player, and what becomes of a tracker whose drop ended.
    fun update(player: Player) {
        val inventory = player.inventory
        inventory.contents.forEachIndexed { slot, stack ->
            val target =
                stack?.persistentDataContainer?.get(TRACKER, PersistentDataType.STRING) ?: return@forEachIndexed
            val drop = alive(target)
            when {
                drop != null -> player.compassTarget = at(drop, player)
                onEnd == REMOVE -> inventory.setItem(slot, null)
                else -> nearest(player)?.let { player.compassTarget = at(it, player) }
            }
        }
    }

    // R-NTF-06: the arrow and the distance to the drop that the player tracks, or to the nearest within `nav.radius`.
    private fun navigate(player: Player) {
        val held = listOf(player.inventory.itemInMainHand, player.inventory.itemInOffHand)
        val tracker = held.firstNotNullOfOrNull { it.persistentDataContainer.get(TRACKER, PersistentDataType.STRING) }
        val drop =
            when {
                tracker != null -> alive(tracker) ?: nearest(player)
                navRadius > 0 -> nearest(player)?.takeIf { distance(it, player) <= navRadius }
                else -> null
            } ?: return
        player.sendActionBar(Component.text("${arrow(player, drop)} ${distance(drop, player).roundToInt()} m"))
    }

    private fun alive(target: String): ActiveDrop? =
        if (target == NEAREST) {
            null
        } else {
            host.find(DropId(target))?.takeIf { it.state.phase != DropPhase.ENDED }
        }

    private fun nearest(player: Player): ActiveDrop? =
        host.drops
            .filter { it.point.world == player.world.name && it.state.phase != DropPhase.ENDED }
            .minByOrNull { distance(it, player) }

    private fun at(
        drop: ActiveDrop,
        player: Player,
    ) = Location(player.world, drop.point.x, drop.point.y, drop.point.z)

    private fun distance(
        drop: ActiveDrop,
        player: Player,
    ) = hypot(drop.point.x - player.location.x, drop.point.z - player.location.z)

    // The yaw of the game is 0 to the south and grows to the west: facing south, a target in the west is on the right.
    private fun arrow(
        player: Player,
        drop: ActiveDrop,
    ): String {
        val toTarget = Math.toDegrees(atan2(-(drop.point.x - player.location.x), drop.point.z - player.location.z))
        val relative = Math.floorMod(((toTarget - player.location.yaw) / SECTOR).roundToInt(), ARROWS.size)
        return ARROWS[relative]
    }

    companion object {
        val TRACKER: NamespacedKey = NamespacedKey("manna", "tracker")
        const val NEAREST = "nearest"
        private const val REMOVE = "remove"
        private const val TARGET_EVERY_TICKS = 40L
        private const val NAV_EVERY_TICKS = 10L
        private const val SECTOR = 45.0
        private val ARROWS = listOf("↑", "↗", "→", "↘", "↓", "↙", "←", "↖")
    }
}

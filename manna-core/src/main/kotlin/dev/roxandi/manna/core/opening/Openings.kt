// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.core.opening

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.core.carrier.Carriers
import dev.roxandi.manna.core.runtime.ActiveDrop
import dev.roxandi.manna.core.runtime.IntentApplier
import dev.roxandi.manna.core.runtime.PaperDropEvents
import dev.roxandi.manna.engine.domain.OpeningMode
import dev.roxandi.manna.engine.machine.DropInput
import dev.roxandi.manna.engine.machine.DropPhase
import dev.roxandi.manna.engine.machine.Intent
import dev.roxandi.manna.engine.machine.StepResult
import dev.roxandi.quill.core.Clock
import net.kyori.adventure.bossbar.BossBar
import net.kyori.adventure.text.Component
import org.bukkit.Location
import org.bukkit.Server
import org.bukkit.entity.Interaction
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.EntityDamageEvent
import org.bukkit.event.player.PlayerInteractEntityEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.inventory.EquipmentSlot

/** What the openings ask of the rest of the runtime. */
internal interface OpeningHost {
    fun drop(id: DropId): ActiveDrop?

    val drops: Collection<ActiveDrop>

    fun input(
        id: DropId,
        input: DropInput,
    ): StepResult?

    /** Runs [task] on the coordinator, the single writer of the drops. */
    fun onCoordinator(task: () -> Unit)

    /** Runs [task] on the thread of [player]; the boss bar and the eye probe belong there. */
    fun forPlayer(
        player: Player,
        task: () -> Unit,
    )
}

/**
 * The opening of a drop (R-OPEN-01…06): a click on its `Interaction` is `ContainerOpened` for the machine, which starts
 * the hold, counts a click or opens at once. Every tick a holder who stays near, looks at the crate and sneaks (as
 * `require` asks) gains a tick of progress; the first tick a condition fails sends `HoldBroken` with its reason, and
 * the machine decides by `break_on` and `reset`. The progress of each player is their own boss bar.
 */
@Suppress("TooManyFunctions") // one handler per event, one check per condition of R-OPEN-02
internal class Openings(
    private val server: Server,
    private val host: OpeningHost,
    private val clock: Clock,
    private val events: PaperDropEvents? = null,
) : IntentApplier,
    Listener {
    private val bars = HashMap<Pair<DropId, String>, BossBar>()

    /** The holders that failed a condition, with the reason: no progress until it holds again. */
    private val broken = HashMap<Pair<DropId, String>, String>()

    override fun apply(
        drop: ActiveDrop,
        intents: List<Intent>,
    ) {
        if (drop.state.phase != DropPhase.OPENING) {
            hideAll(drop.id)
            return
        }
        intents.filterIsInstance<Intent.ShowHoldProgress>().forEach { bar(drop.id, it.player, it.percent) }
        intents.filterIsInstance<Intent.FireEvent>().filter { it.event == "open_break" }.forEach { event ->
            (event.vars["player"] as? String)?.let { hide(drop.id to it) }
        }
    }

    /** One tick of every hold; the eye and the position of a player are read on their own thread. */
    fun tick() {
        host.drops
            .filter { it.state.phase == DropPhase.OPENING && it.context.rules.opening.mode == OpeningMode.HOLD }
            .forEach { drop ->
                val opening = drop.context.rules.opening
                val crate = crate(drop)
                drop.state.holds.keys.toList().forEach { name ->
                    val player = server.getPlayerExact(name)
                    if (player == null || crate == null) {
                        host.onCoordinator { applyHold(drop.id, name, LEAVE) }
                    } else {
                        host.forPlayer(player) {
                            val failed =
                                failure(player, crate, opening.radius.toDouble(), opening.lookAngle, opening.require)
                            host.onCoordinator { applyHold(drop.id, name, failed) }
                        }
                    }
                }
            }
    }

    fun clear() {
        bars.keys
            .map { it.first }
            .distinct()
            .forEach(::hideAll)
    }

    // R-OPEN-01, R-OPEN-05: the main hand only, the event comes once per hand.
    @EventHandler(priority = EventPriority.LOWEST)
    fun onInteract(event: PlayerInteractEntityEvent) {
        val id = (event.rightClicked as? Interaction)?.let(Carriers::dropOf)?.let(::DropId) ?: return
        event.isCancelled = true
        if (event.hand != EquipmentSlot.HAND) return
        click(id, event.player)
    }

    /** A click of [player] on the crate of the drop [id], by its entity or by its furniture. */
    fun click(
        id: DropId,
        player: Player,
    ) {
        val name = player.name
        val uuid = player.uniqueId
        host.onCoordinator {
            val drop = host.drop(id) ?: return@onCoordinator
            val state = drop.state
            if (state.phase == DropPhase.LANDED && state.unlocked && events?.openAllowed(drop, uuid, name) == false) {
                return@onCoordinator
            }
            if (host.drop(id) === drop && drop.state === state) {
                host.input(id, DropInput.ContainerOpened(name, clock.nowMillis))
            }
        }
    }

    // R-OPEN-03: any damage to a holder breaks the hold, cancelled or not.
    @EventHandler(priority = EventPriority.MONITOR)
    fun onDamage(event: EntityDamageEvent) {
        val player = event.entity as? Player ?: return
        val name = player.name
        host.onCoordinator {
            holdsOf(name).forEach { host.input(it.id, DropInput.HoldBroken(name, DAMAGE, clock.nowMillis)) }
        }
    }

    @EventHandler
    fun onQuit(event: PlayerQuitEvent) {
        val name = event.player.name
        host.onCoordinator {
            holdsOf(name).forEach { host.input(it.id, DropInput.HoldBroken(name, LEAVE, clock.nowMillis)) }
            bars.keys.filter { it.second == name }.forEach { bars.remove(it) }
            broken.keys.removeIf { it.second == name }
        }
    }

    private fun applyHold(
        id: DropId,
        name: String,
        failed: String?,
    ) {
        val key = id to name
        if (failed == null) {
            broken -= key
            host.input(id, DropInput.HoldProgress(name, 1, clock.nowMillis))
        } else if (broken.put(key, failed) != failed) {
            host.input(id, DropInput.HoldBroken(name, failed, clock.nowMillis))
        }
    }

    // R-OPEN-02: the radius, then the look and the sneak if `require` names them.
    private fun failure(
        player: Player,
        crate: Location,
        radius: Double,
        lookAngle: Double,
        require: Set<String>,
    ): String? {
        if (player.world.name != crate.world.name) return LEAVE
        val eye = player.eyeLocation
        return when {
            eye.distance(crate) > radius -> LEAVE
            LOOK in require && angle(eye, crate) > lookAngle -> LOOK_AWAY
            SNEAK in require && !player.isSneaking -> STAND_UP
            else -> null
        }
    }

    private fun crate(drop: ActiveDrop): Location? {
        val point = drop.point
        val world = server.getWorld(point.world) ?: return null
        return Location(world, point.x + HALF, point.y + HALF, point.z + HALF)
    }

    private fun angle(
        eye: Location,
        crate: Location,
    ): Double {
        val to = crate.toVector().subtract(eye.toVector())
        if (to.lengthSquared() == 0.0) return 0.0
        return Math.toDegrees(eye.direction.angle(to).toDouble())
    }

    private fun holdsOf(name: String): List<ActiveDrop> =
        host.drops.filter { it.state.phase == DropPhase.OPENING && name in it.state.holds }

    private fun bar(
        id: DropId,
        name: String,
        percent: Int,
    ) {
        val player = server.getPlayerExact(name) ?: return
        val progress = (percent / PERCENT).toFloat().coerceIn(0f, 1f)
        val bar =
            bars.getOrPut(id to name) {
                BossBar
                    .bossBar(
                        Component.empty(),
                        progress,
                        BossBar.Color.YELLOW,
                        BossBar.Overlay.PROGRESS,
                    )
            }
        bar.progress(progress)
        bar.name(Component.text("$percent%"))
        host.forPlayer(player) { player.showBossBar(bar) }
    }

    private fun hideAll(id: DropId) {
        bars.keys.filter { it.first == id }.forEach(::hide)
        broken.keys.removeIf { it.first == id }
    }

    private fun hide(key: Pair<DropId, String>) {
        val bar = bars.remove(key) ?: return
        val player = server.getPlayerExact(key.second) ?: return
        host.forPlayer(player) { player.hideBossBar(bar) }
    }

    internal companion object {
        const val DAMAGE = "damage"
        const val LEAVE = "leave"
        const val LOOK_AWAY = "look_away"
        const val STAND_UP = "stand_up"
        const val LOOK = "look"
        const val SNEAK = "sneak"
        private const val HALF = 0.5
        private const val PERCENT = 100.0
    }
}

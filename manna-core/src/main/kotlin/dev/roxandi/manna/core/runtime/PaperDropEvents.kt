// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.core.runtime

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.DropTypeId
import dev.roxandi.manna.api.EndReason
import dev.roxandi.manna.api.Phase
import dev.roxandi.manna.api.Rarity
import dev.roxandi.manna.api.event.DropEventSnapshot
import dev.roxandi.manna.api.event.DropLootSnapshot
import dev.roxandi.manna.api.event.MannaDropAnomalyEvent
import dev.roxandi.manna.api.event.MannaDropCountdownEvent
import dev.roxandi.manna.api.event.MannaDropCreateEvent
import dev.roxandi.manna.api.event.MannaDropCreatedEvent
import dev.roxandi.manna.api.event.MannaDropEndEvent
import dev.roxandi.manna.api.event.MannaDropNearbyDeathEvent
import dev.roxandi.manna.api.event.MannaDropOpenAttemptEvent
import dev.roxandi.manna.api.event.MannaDropOpeningEvent
import dev.roxandi.manna.api.event.MannaDropPhaseEvent
import dev.roxandi.manna.api.event.MannaDropProximityEvent
import dev.roxandi.manna.api.event.MannaDropScheduleEvent
import dev.roxandi.manna.api.event.MannaDropSpawnEvent
import dev.roxandi.manna.api.event.MannaDropUnlockedEvent
import dev.roxandi.manna.api.event.MannaFlareUsedEvent
import dev.roxandi.manna.api.event.MannaLootDeniedEvent
import dev.roxandi.manna.api.event.MannaLootRevealEvent
import dev.roxandi.manna.api.event.MannaLootRollEvent
import dev.roxandi.manna.api.event.MannaLootTakeEvent
import dev.roxandi.manna.api.event.MannaLootTakenEvent
import dev.roxandi.manna.core.container.LootItem
import dev.roxandi.manna.engine.machine.Intent
import dev.roxandi.manna.engine.schedule.ScheduleEngine
import dev.roxandi.quill.core.value.QDuration
import org.bukkit.Location
import org.bukkit.Server
import org.bukkit.entity.Player
import org.bukkit.event.Cancellable
import org.bukkit.event.Event
import java.util.UUID

/** Bridges committed machine intents and explicit permission gates to Paper on the drop coordinator. */
@Suppress("TooManyFunctions") // one entry point per runtime boundary
internal class PaperDropEvents(
    private val server: Server,
) {
    private val nearby = HashMap<DropId, Set<String>>()

    fun createAllowed(drop: ActiveDrop): Boolean {
        if (drop.caller.startsWith(ScheduleEngine.CALLER)) {
            val scheduled = MannaDropScheduleEvent(drop.id, DropTypeId(drop.type.id), drop.caller)
            if (!allowed(scheduled)) return false
        }
        return allowed(MannaDropCreateEvent(drop.snapshot(), drop.caller))
    }

    fun created(drop: ActiveDrop) {
        fire(MannaDropCreatedEvent(drop.snapshot(), drop.caller))
        if (!drop.state.isEnded) fire(MannaDropPhaseEvent(drop.id, Phase.SCHEDULED))
    }

    fun carrierAllowed(drop: ActiveDrop): Boolean {
        val point = drop.point
        val world = server.getWorld(point.world) ?: return true
        val location = Location(world, point.x, point.y, point.z)
        return allowed(MannaDropSpawnEvent(drop.id, DropTypeId(drop.type.id), location))
    }

    fun rolled(drop: ActiveDrop) {
        fire(MannaLootRollEvent(drop.id, DropTypeId(drop.type.id), drop.context.lootTotal))
    }

    fun openAllowed(
        drop: ActiveDrop,
        player: UUID,
        name: String,
    ): Boolean = allowed(MannaDropOpenAttemptEvent(drop.snapshot(), player, name))

    fun takeAllowed(
        drop: ActiveDrop,
        player: Player,
        slot: Int,
        item: LootItem,
    ): Boolean = allowed(MannaLootTakeEvent(drop.id, player, slot, item.label, item.amount, item.apiRarity()))

    fun taken(
        drop: ActiveDrop,
        player: UUID,
        name: String,
        slot: Int,
        item: LootItem,
    ) {
        fire(
            MannaLootTakenEvent(
                drop.snapshot(),
                player,
                name,
                DropLootSnapshot(item.index, slot, item.label, item.amount, item.rarity),
            ),
        )
    }

    fun accepted(
        drop: ActiveDrop,
        intents: List<Intent>,
    ) {
        intents.forEach { intent ->
            when (intent) {
                is Intent.PhaseChanged -> {
                    fire(MannaDropPhaseEvent(drop.id, Phase.valueOf(intent.phase.name)))
                }

                is Intent.PutItem -> {
                    revealed(drop, intent)
                }

                is Intent.FireEvent -> {
                    action(drop, intent)
                }

                is Intent.End -> {
                    nearby.remove(drop.id)
                    fire(MannaDropEndEvent(drop.id, DropTypeId(drop.type.id), EndReason.of(intent.reason.key)))
                }

                else -> {}
            }
        }
    }

    fun proximity(
        drop: ActiveDrop,
        distances: Map<String, Double>,
    ) {
        if (MannaDropProximityEvent.getHandlerList().registeredListeners.isEmpty()) {
            nearby.remove(drop.id)
            return
        }
        val present = distances.filterValues { it <= NEAR_RADIUS }.keys
        val before = nearby.put(drop.id, present).orEmpty()
        (present - before).sorted().forEach { fire(MannaDropProximityEvent(drop.snapshot(), it, NEAR_RADIUS, true)) }
        (before - present).sorted().forEach { fire(MannaDropProximityEvent(drop.snapshot(), it, NEAR_RADIUS, false)) }
    }

    fun nearbyDeath(
        drop: ActiveDrop,
        player: String,
        killer: String?,
    ) {
        fire(MannaDropNearbyDeathEvent(drop.snapshot(), player, killer))
    }

    fun flareUsed(
        drop: ActiveDrop,
        player: String,
    ) {
        fire(MannaFlareUsedEvent(drop.snapshot(), player))
    }

    fun anomaly(
        drop: ActiveDrop,
        player: String,
        flag: String,
        details: String,
    ) {
        fire(MannaDropAnomalyEvent(drop.snapshot(), player, flag, details))
    }

    private fun revealed(
        drop: ActiveDrop,
        intent: Intent.PutItem,
    ) {
        val item = drop.loot?.items?.getOrNull(intent.lootIndex) ?: return
        fire(MannaLootRevealEvent(drop.id, intent.slot, item.label, item.amount, item.apiRarity()))
    }

    private fun action(
        drop: ActiveDrop,
        intent: Intent.FireEvent,
    ) {
        when (intent.event) {
            "unlock" -> {
                fire(MannaDropUnlockedEvent(drop.snapshot()))
            }

            "countdown" -> {
                countdown(drop, intent)
            }
        }
        val vars = intent.vars
        val player = (vars["player"] ?: vars["opener"]) as? String ?: return
        when (intent.event) {
            "open_start" -> {
                opening(drop, MannaDropOpeningEvent.Phase.STARTED, player)
            }

            "open_progress" -> {
                opening(drop, MannaDropOpeningEvent.Phase.PROGRESS, player, vars["progress"] as? Int)
            }

            "open_break" -> {
                opening(
                    drop,
                    MannaDropOpeningEvent.Phase.INTERRUPTED,
                    player,
                    reason = vars["reason"] as? String,
                )
            }

            "opened" -> {
                opening(drop, MannaDropOpeningEvent.Phase.OPENED, player)
            }

            "deny" -> {
                fire(MannaLootDeniedEvent(drop.snapshot(), player, (vars["reason"] as? String).orEmpty()))
            }
        }
    }

    private fun countdown(
        drop: ActiveDrop,
        intent: Intent.FireEvent,
    ) {
        val threshold = (intent.args["at"] as? QDuration)?.millis ?: return
        val left = (intent.vars["left"] as? Long) ?: return
        fire(MannaDropCountdownEvent(drop.snapshot(), threshold, left))
    }

    private fun opening(
        drop: ActiveDrop,
        phase: MannaDropOpeningEvent.Phase,
        player: String,
        percent: Int? = null,
        reason: String? = null,
    ) {
        fire(MannaDropOpeningEvent(drop.snapshot(), phase, player, percent, reason))
    }

    private fun <T> allowed(event: T): Boolean where T : Event, T : Cancellable {
        fire(event)
        return !event.isCancelled
    }

    private fun fire(event: Event) {
        if (event.handlers.registeredListeners.isNotEmpty()) server.pluginManager.callEvent(event)
    }

    internal companion object {
        const val NEAR_RADIUS = 32
    }
}

private fun ActiveDrop.snapshot(): DropEventSnapshot =
    DropEventSnapshot(id.value, type.id, type.tier, point.world, point.x, point.y, point.z)

private fun LootItem.apiRarity(): Rarity = Rarity.entries.firstOrNull { it.key == rarity } ?: Rarity.COMMON

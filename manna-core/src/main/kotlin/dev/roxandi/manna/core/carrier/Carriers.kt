// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.core.carrier

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.provider.CarrierType
import dev.roxandi.manna.api.provider.VisualProvider
import dev.roxandi.manna.core.container.ItemResolver
import dev.roxandi.manna.core.runtime.ActiveDrop
import dev.roxandi.manna.core.runtime.DropText
import dev.roxandi.manna.core.runtime.IntentApplier
import dev.roxandi.manna.engine.carrier.FallPath
import dev.roxandi.manna.engine.domain.CarrierKind
import dev.roxandi.manna.engine.machine.DropPhase
import dev.roxandi.manna.engine.machine.Intent
import dev.roxandi.quill.core.Clock
import org.bukkit.Color
import org.bukkit.Location
import org.bukkit.NamespacedKey
import org.bukkit.Particle
import org.bukkit.Registry
import org.bukkit.Server
import org.bukkit.entity.Entity
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.entity.EntityDamageEvent
import org.bukkit.event.world.EntitiesLoadEvent
import org.bukkit.persistence.PersistentDataType
import java.util.logging.Logger
import kotlin.math.floor

/**
 * The carriers of the active drops (ARCHITECTURE section 6): it spawns them on `SpawnCarrier`, moves the falling ones
 * every `carrier.update_every` ticks, lands them, keeps the beam and the hologram in step with the phase and removes
 * everything on `Cleanup`. The coordinator owns the maps; only the region touches a live view.
 */
@Suppress("TooManyFunctions") // one entry point per intent and per periodic job
internal class Carriers(
    private val server: Server,
    private val world: CarrierWorld,
    private val clock: Clock,
    private val logger: Logger,
    private val isActive: (String) -> Boolean,
    /** The short server-language name of a phase. */
    private val label: (DropPhase) -> String = { it.key },
    private val items: ItemResolver = ItemResolver(),
    private val models: () -> VisualProvider? = { null },
    private val region: (Location, () -> Unit) -> Unit = { _, work -> work() },
    /** The carriers of addons by id; a missing one falls like `sky_fall`. */
    private val custom: (String) -> CarrierType? = { null },
    private val text: (String) -> String? = { null },
) : IntentApplier,
    Listener {
    private val views = HashMap<DropId, Tracked>()
    private val tickets = HashMap<Triple<String, Int, Int>, Int>()

    val size: Int get() = views.size

    fun view(id: DropId): CarrierView? = views[id]?.view

    override fun apply(
        drop: ActiveDrop,
        intents: List<Intent>,
    ) {
        intents.forEach { intent ->
            when (intent) {
                Intent.SpawnCarrier -> spawn(drop)
                Intent.Land -> land(drop)
                Intent.Cleanup -> remove(drop.id)
                is Intent.FireEvent -> onEvent(drop, intent.event)
                else -> Unit
            }
        }
        views[drop.id]?.let { if (it.phase != drop.state.phase) refresh(it, drop) }
    }

    private fun onEvent(
        drop: ActiveDrop,
        event: String,
    ) {
        val tracked = views[drop.id] ?: return
        when (event) {
            "looted" -> tracked.edit { animate("empty") }
            "unlock" -> hologram(tracked)
        }
    }

    /** Puts back the carriers of the drops restored after a restart; a landed one appears on the ground (R-PERS-02). */
    fun restore(drops: Collection<ActiveDrop>) {
        drops.filter { it.state.phase >= DropPhase.FALLING && !it.state.isEnded }.forEach { drop ->
            spawn(drop)
            if (drop.state.phase > DropPhase.FALLING) land(drop)
            views[drop.id]?.let { refresh(it, drop) }
        }
    }

    /** Required work of a tick: the falling carriers whose update is due move (R-CAR-02). */
    fun tick(tick: Long) {
        views.values.forEach { tracked ->
            val drop = tracked.drop
            if (drop.state.phase != DropPhase.FALLING || tick % tracked.updateEvery != 0L) return@forEach
            val height = tracked.heightAt(clock.nowMillis - drop.state.since)
            tracked.edit { moveTo(height) }
        }
    }

    /** Optional work of a tick (R-PERF-04): the trail (R-CAR-07) and the hologram once a second (R-CAR-06). */
    fun visuals(tick: Long) {
        views.values.forEach { tracked ->
            if (tracked.drop.state.phase == DropPhase.FALLING) trail(tracked, tick)
            if (tick % HOLOGRAM_EVERY_TICKS == 0L) hologram(tracked)
        }
    }

    private fun trail(
        tracked: Tracked,
        tick: Long,
    ) {
        val trail = tracked.drop.type.carrier.trail ?: return
        val particle = tracked.particle ?: return
        if (tick % trail.every.ticks.coerceAtLeast(1) == 0L) {
            tracked.edit { world.particles(position(), particle, trail.count, trail.viewDistance) }
        }
    }

    /** Removes every carrier, as the server stops (ARCHITECTURE 3.3); the drops stay in the database. */
    fun clear() {
        views.keys.toList().forEach(::remove)
    }

    // R-PERS-04: the entities are not saved, but a crash may leave one behind; it goes when its chunk loads.
    @EventHandler
    fun onEntitiesLoad(event: EntitiesLoadEvent) {
        event.entities.filter { dropOf(it)?.let { id -> !isActive(id) } == true }.forEach(Entity::remove)
    }

    // R-PROT-09, R-CAR-08: nothing hurts or pushes the entities of a drop.
    @EventHandler(ignoreCancelled = true)
    fun onDamage(event: EntityDamageEvent) {
        if (dropOf(event.entity) != null) event.isCancelled = true
    }

    private fun spawn(drop: ActiveDrop) {
        if (drop.id in views) return
        val bukkitWorld = server.getWorld(drop.point.world)
        if (bukkitWorld == null) {
            logger.warning("drop ${drop.id}: world ${drop.point.world} is not loaded; it has no carrier")
            return
        }
        val ground = Location(bukkitWorld, centre(drop.point.x), drop.point.y, centre(drop.point.z))
        val carrier = drop.type.carrier
        // R-CAR-02: the start stays two blocks under the top of the world.
        val roof = (bukkitWorld.maxHeight - 2 - ground.y).coerceAtLeast(0.0)
        val path = FallPath.of(carrier, carrier.fromHeight.toDouble().coerceAtMost(roof))
        val view = CarrierView(drop.id.value, carrier, color(drop), ground, world, KEY, items, models())
        val falling = carrier.type == CarrierKind.SKY_FALL && drop.state.phase == DropPhase.FALLING
        val tracked =
            Tracked(
                drop = drop,
                view = view,
                ground = ground,
                path = path,
                updateEvery = carrier.updateEvery.ticks.coerceAtLeast(1),
                particle =
                    carrier.trail
                        ?.particle
                        ?.let {
                            NamespacedKey.fromString(
                                it.format(),
                            )
                        }?.let(Registry.PARTICLE_TYPE::get),
                chunk = Triple(bukkitWorld.name, ground.blockX shr CHUNK_SHIFT, ground.blockZ shr CHUNK_SHIFT),
                motion = carrier.motion?.let(custom),
            )
        val height = if (falling) tracked.heightAt(clock.nowMillis - drop.state.since) else 0.0
        tracked.edit { spawn(height) }
        views[drop.id] = tracked
        // R-DESP-02: `on_chunk_unload: despawn` lets the chunk go, and its unload ends the drop.
        if (tracked.held) hold(tracked, true)
    }

    private fun land(drop: ActiveDrop) {
        if (drop.id !in views) spawn(drop)
        views[drop.id]?.edit { land() }
    }

    private fun remove(id: DropId) {
        val tracked = views.remove(id) ?: return
        tracked.edit { remove() }
        if (tracked.held) hold(tracked, false)
    }

    private fun refresh(
        tracked: Tracked,
        drop: ActiveDrop,
    ) {
        val phase = drop.state.phase
        tracked.phase = phase
        val visible =
            drop.type.carrier.beam
                ?.let { phase.key in it.whilePhases } == true
        tracked.edit {
            ANIMATIONS[phase]?.let(::animate)
            beam(visible)
        }
        hologram(tracked)
    }

    private fun hologram(tracked: Tracked) {
        val drop = tracked.drop
        val config = drop.type.carrier.hologram
        val shown = config != null && drop.state.phase.key in config.whilePhases
        val rendered = if (shown) DropText.render(config.text, drop, clock.nowMillis, label, text) else null
        tracked.edit { hologram(rendered) }
    }

    private fun Tracked.edit(work: CarrierView.() -> Unit) = region(ground) { view.work() }

    private fun hold(
        tracked: Tracked,
        held: Boolean,
    ) {
        val chunk = tracked.chunk
        val previous = tickets[chunk] ?: 0
        val count = previous + if (held) 1 else -1
        if (count < 0) return
        if (previous == 0 || count == 0) {
            region(tracked.ground) {
                world.hold(tracked.ground.world, chunk.second, chunk.third, held)
            }
        }
        if (count > 0) tickets[chunk] = count else tickets -= chunk
    }

    private fun color(drop: ActiveDrop): Color = Color.fromRGB(drop.type.color.argb and RGB_MASK)

    private class Tracked(
        val drop: ActiveDrop,
        val view: CarrierView,
        val ground: Location,
        val path: FallPath,
        val updateEvery: Long,
        val particle: Particle?,
        val chunk: Triple<String, Int, Int>,
        private val motion: CarrierType?,
    ) {
        var phase: DropPhase? = null
        val held: Boolean = !drop.context.rules.chunkUnloadDespawns

        fun heightAt(elapsed: Long): Double {
            val addon = motion ?: return path.heightAt(elapsed)
            val progress = (elapsed.toDouble() / path.millis.coerceAtLeast(1)).coerceIn(0.0, 1.0)
            return addon.heightAt(progress, path.height)
        }
    }

    companion object {
        /** `manna:drop` on every entity of a drop (R-CAR-01). */
        val KEY: NamespacedKey = NamespacedKey("manna", "drop")

        /** The animation of R-CAR-04 that starts with each phase; `empty` comes with the event `looted`. */
        private val ANIMATIONS =
            mapOf(
                DropPhase.FALLING to "fall",
                DropPhase.LANDED to "land",
                DropPhase.OPENING to "open",
                DropPhase.REVEALING to "open",
                DropPhase.OPEN to "open",
            )
        private const val HOLOGRAM_EVERY_TICKS = 20L
        private const val CHUNK_SHIFT = 4
        private const val HALF_BLOCK = 0.5
        private const val RGB_MASK = 0xFFFFFF

        /** The drop of a marked entity, or null. */
        fun dropOf(entity: Entity): String? = entity.persistentDataContainer.get(KEY, PersistentDataType.STRING)

        private fun centre(coordinate: Double): Double = floor(coordinate) + HALF_BLOCK
    }
}

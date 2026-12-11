package dev.roxandi.manna.core.carrier

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.core.runtime.ActiveDrop
import dev.roxandi.manna.core.runtime.IntentApplier
import dev.roxandi.manna.engine.carrier.FallPath
import dev.roxandi.manna.engine.domain.CarrierKind
import dev.roxandi.manna.engine.machine.DropPhase
import dev.roxandi.manna.engine.machine.Intent
import dev.roxandi.quill.core.Clock
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.MiniMessage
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
 * everything on `Cleanup`. Main thread (the region of the drop) only.
 */
@Suppress("TooManyFunctions") // one entry point per intent and per periodic job
internal class Carriers(
    private val server: Server,
    private val world: CarrierWorld,
    private val clock: Clock,
    private val logger: Logger,
    private val isActive: (String) -> Boolean,
    /** The `{phase.label}` of a phase; the language files come with the in-game notifications (P1-08). */
    private val label: (DropPhase) -> String = { it.key },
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
                else -> Unit
            }
        }
        views[drop.id]?.let { if (it.phase != drop.state.phase) refresh(it, drop) }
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
            tracked.view.moveTo(tracked.path.heightAt(clock.nowMillis - drop.state.since))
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
            world.particles(tracked.view.position(), particle, trail.count, trail.viewDistance)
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
        val view = CarrierView(drop.id.value, carrier, color(drop), ground, world, KEY)
        val falling = carrier.type == CarrierKind.SKY_FALL && drop.state.phase == DropPhase.FALLING
        view.spawn(if (falling) path.heightAt(clock.nowMillis - drop.state.since) else 0.0)
        val tracked =
            Tracked(
                drop = drop,
                view = view,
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
            )
        views[drop.id] = tracked
        hold(tracked.chunk, true)
    }

    private fun land(drop: ActiveDrop) {
        if (drop.id !in views) spawn(drop)
        views[drop.id]?.view?.land()
    }

    private fun remove(id: DropId) {
        val tracked = views.remove(id) ?: return
        tracked.view.remove()
        hold(tracked.chunk, false)
    }

    private fun refresh(
        tracked: Tracked,
        drop: ActiveDrop,
    ) {
        tracked.phase = drop.state.phase
        tracked.view.beam(
            drop.type.carrier.beam
                ?.let { drop.state.phase.key in it.whilePhases } == true,
        )
        hologram(tracked)
    }

    private fun hologram(tracked: Tracked) {
        val drop = tracked.drop
        val config = drop.type.carrier.hologram
        val shown = config != null && drop.state.phase.key in config.whilePhases
        tracked.view.hologram(if (shown) text(config.text, drop) else null)
    }

    private fun text(
        template: String,
        drop: ActiveDrop,
    ): Component {
        val left = drop.state.deadline?.let { (it - clock.nowMillis).coerceAtLeast(0) }
        val values =
            mapOf(
                "drop.id" to drop.id.value,
                "drop.name" to drop.type.name,
                "drop.type" to drop.type.id,
                "drop.tier" to drop.type.tier,
                "phase" to drop.state.phase.key,
                "phase.label" to label(drop.state.phase),
                "phase.left" to (left?.let(::clockText) ?: ""),
            )
        val filled = PLACEHOLDER.replace(template) { values[it.groupValues[1]] ?: it.value }
        return MiniMessage.miniMessage().deserialize(filled)
    }

    private fun hold(
        chunk: Triple<String, Int, Int>,
        held: Boolean,
    ) {
        val count = (tickets[chunk] ?: 0) + if (held) 1 else -1
        val bukkitWorld = server.getWorld(chunk.first) ?: return
        when {
            held && count == 1 -> world.hold(bukkitWorld, chunk.second, chunk.third, true)
            !held && count == 0 -> world.hold(bukkitWorld, chunk.second, chunk.third, false)
        }
        if (count > 0) tickets[chunk] = count else tickets -= chunk
    }

    private fun color(drop: ActiveDrop): Color = Color.fromRGB(drop.type.color.argb and RGB_MASK)

    private class Tracked(
        val drop: ActiveDrop,
        val view: CarrierView,
        val path: FallPath,
        val updateEvery: Long,
        val particle: Particle?,
        val chunk: Triple<String, Int, Int>,
    ) {
        var phase: DropPhase? = null
    }

    companion object {
        /** `manna:drop` on every entity of a drop (R-CAR-01). */
        val KEY: NamespacedKey = NamespacedKey("manna", "drop")

        private val PLACEHOLDER = Regex("""\{([a-z_.]+)}""")
        private const val HOLOGRAM_EVERY_TICKS = 20L
        private const val CHUNK_SHIFT = 4
        private const val HALF_BLOCK = 0.5
        private const val RGB_MASK = 0xFFFFFF
        private const val SECONDS_PER_MINUTE = 60
        private const val MILLIS_PER_SECOND = 1000

        /** The drop of a marked entity, or null. */
        fun dropOf(entity: Entity): String? = entity.persistentDataContainer.get(KEY, PersistentDataType.STRING)

        private fun centre(coordinate: Double): Double = floor(coordinate) + HALF_BLOCK

        private fun clockText(millis: Long): String {
            val seconds = (millis + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND
            return "%02d:%02d".format(seconds / SECONDS_PER_MINUTE, seconds % SECONDS_PER_MINUTE)
        }
    }
}

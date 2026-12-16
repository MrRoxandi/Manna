// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.core.carrier

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.provider.VisualProvider
import dev.roxandi.manna.core.container.ItemResolver
import dev.roxandi.manna.engine.domain.CarrierBeam
import dev.roxandi.manna.engine.domain.DropCarrier
import dev.roxandi.manna.engine.domain.VisualKind
import net.kyori.adventure.text.Component
import org.bukkit.Color
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.entity.BlockDisplay
import org.bukkit.entity.Display
import org.bukkit.entity.Entity
import org.bukkit.entity.Interaction
import org.bukkit.entity.ItemDisplay
import org.bukkit.entity.TextDisplay
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import org.bukkit.util.Transformation
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * The entities of one drop (R-CAR-01): the crate, the parachute, the beam, the hologram and the [Interaction] that
 * takes the clicks, at most five. Every one carries `manna:drop`, is not saved with the chunk and cannot be hurt
 * (R-PROT-09). [ground] is the centre of the block the crate lands on.
 */
@Suppress("TooManyFunctions") // one small method per part of the carrier
internal class CarrierView(
    private val dropId: String,
    private val carrier: DropCarrier,
    private val color: Color,
    private val ground: Location,
    private val world: CarrierWorld,
    private val key: NamespacedKey,
    private val items: ItemResolver = ItemResolver(),
    private val models: VisualProvider? = null,
) {
    /** True when the model bridge draws the crate instead of a display (R-CAR-04). */
    private var modelled = false

    private val scale = carrier.visual.scale.toFloat()
    private val teleportTicks =
        carrier.updateEvery.ticks
            .toInt()
            .coerceIn(0, MAX_TELEPORT_TICKS)
    private var crate: Display? = null
    private var parachute: ItemDisplay? = null
    private var beam: BlockDisplay? = null
    private var hologram: TextDisplay? = null
    private var interaction: Interaction? = null
    private var height = 0.0

    val entities: List<Entity> get() = listOfNotNull(crate, parachute, beam, hologram, interaction)

    /** The crate [height] blocks above the ground, with the parachute while it falls. */
    fun spawn(height: Double) {
        this.height = height
        if (crate == null && !modelled) {
            val model = carrier.visual.model.takeIf { carrier.visual.type == VisualKind.MODEL }
            modelled = model != null && models?.spawn(DropId(dropId), at(height), model) == true
            if (!modelled) crate = spawnCrate(at(height))
        }
        if (height > 0 && parachute == null && carrier.parachute != null) parachute = spawnParachute(at(height))
    }

    /** Moves the falling parts to [height] with an interpolated teleport (R-CAR-02). */
    fun moveTo(height: Double) {
        this.height = height
        crate?.teleportTo(at(height))
        if (modelled) models?.move(DropId(dropId), at(height))
        parachute?.teleportTo(at(height).add(0.0, carrier.parachute?.offsetY ?: 0.0, 0.0))
        hologram?.teleportTo(hologramAt())
    }

    /** Puts the crate on the ground, drops the parachute and adds the [Interaction] (R-CAR-08). */
    fun land() {
        if (crate == null && !modelled) spawn(0.0)
        moveTo(0.0)
        parachute?.remove()
        parachute = null
        if (interaction == null) {
            interaction =
                world.spawn(ground.clone(), Interaction::class.java) {
                    mark(it)
                    it.interactionWidth = scale
                    it.interactionHeight = scale
                    it.isResponsive = true
                }
        }
    }

    /** Shows or hides the beam (R-CAR-05). */
    fun beam(visible: Boolean) {
        val config = carrier.beam
        if (config != null && visible) {
            if (beam == null) beam = spawnBeam(config)
        } else {
            beam?.remove()
            beam = null
        }
    }

    /** Shows [text] above the crate, or hides the hologram when it is null (R-CAR-06). */
    fun hologram(text: Component?) {
        if (text == null) {
            hologram?.remove()
            hologram = null
            return
        }
        val current = hologram
        if (current != null) {
            if (current.text() != text) current.text(text)
            return
        }
        hologram =
            world.spawn(hologramAt(), TextDisplay::class.java) {
                mark(it)
                it.text(text)
                it.billboard = Display.Billboard.CENTER
                it.isSeeThrough = false
                it.isShadowed = true
            }
    }

    /** Plays an animation of the model; nothing without one. */
    fun animate(animation: String) {
        if (modelled) models?.animate(DropId(dropId), animation)
    }

    /** Where the trail starts: the crate. */
    fun position(): Location = at(height)

    fun remove() {
        entities.forEach(Entity::remove)
        if (modelled) models?.remove(DropId(dropId))
        modelled = false
        crate = null
        parachute = null
        beam = null
        hologram = null
        interaction = null
    }

    private fun spawnCrate(location: Location): Display {
        val visual = carrier.visual
        return when (visual.type) {
            VisualKind.ITEM_DISPLAY -> {
                world.spawn(location.clone().add(0.0, scale / 2.0, 0.0), ItemDisplay::class.java) {
                    mark(it)
                    it.setItemStack(visual.item?.let { id -> items.create(id.format()) } ?: ItemStack(Material.BARREL))
                    it.transformation = transformation(scale, scale, scale, centred = false)
                    it.teleportDuration = teleportTicks
                }
            }

            // A model needs a model bridge; without it the fallback block is shown (R-CAR-04).
            VisualKind.BLOCK_DISPLAY, VisualKind.MODEL -> {
                val block = if (visual.type == VisualKind.MODEL) visual.fallback else visual.block?.format()
                world.spawn(location, BlockDisplay::class.java) {
                    mark(it)
                    it.block = material(block, Material.BARREL).createBlockData()
                    it.transformation = transformation(scale, scale, scale)
                    it.teleportDuration = teleportTicks
                }
            }
        }
    }

    private fun spawnBeam(config: CarrierBeam): BlockDisplay {
        val base = ground.clone().add(-BEAM_WIDTH / 2, scale.toDouble(), -BEAM_WIDTH / 2)
        return world.spawn(base, BlockDisplay::class.java) {
            mark(it)
            it.block = material(config.block?.format(), DEFAULT_BEAM).createBlockData()
            it.transformation = transformation(BEAM_WIDTH.toFloat(), config.height.toFloat(), BEAM_WIDTH.toFloat())
            it.isGlowing = config.glow
            if (config.glow) it.glowColorOverride = color
        }
    }

    private fun spawnParachute(location: Location): ItemDisplay {
        val config = carrier.parachute!!
        val size = config.scale.toFloat()
        return world.spawn(location.clone().add(0.0, config.offsetY, 0.0), ItemDisplay::class.java) {
            mark(it)
            it.setItemStack(ItemStack(material(config.item?.format(), Material.WHITE_BANNER)))
            it.transformation = transformation(size, size, size, centred = false)
            it.teleportDuration = teleportTicks
        }
    }

    private fun hologramAt(): Location = at(height).add(0.0, scale + (carrier.hologram?.offsetY ?: 0.0), 0.0)

    private fun at(height: Double): Location = ground.clone().add(0.0, height, 0.0)

    private fun Entity.teleportTo(location: Location) {
        teleport(location)
    }

    private fun mark(entity: Entity) {
        entity.persistentDataContainer.set(key, PersistentDataType.STRING, dropId)
        entity.isPersistent = false
        entity.isInvulnerable = true
        entity.isSilent = true
    }

    // A block display grows from its corner; the translation puts its centre over the ground point.
    private fun transformation(
        x: Float,
        y: Float,
        z: Float,
        centred: Boolean = true,
    ): Transformation =
        Transformation(
            if (centred) Vector3f(-x / 2, 0f, -z / 2) else Vector3f(),
            Quaternionf(),
            Vector3f(x, y, z),
            Quaternionf(),
        )

    private fun material(
        id: String?,
        default: Material,
    ): Material = id?.let(Material::matchMaterial) ?: default

    private companion object {
        const val MAX_TELEPORT_TICKS = 59
        const val BEAM_WIDTH = 0.5
        val DEFAULT_BEAM = Material.LIGHT_BLUE_STAINED_GLASS
    }
}

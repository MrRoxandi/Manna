// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.bettermodel

import kr.toxicity.model.api.BetterModel
import kr.toxicity.model.api.animation.AnimationModifier
import kr.toxicity.model.api.bukkit.platform.BukkitAdapter
import org.bukkit.Location
import org.bukkit.entity.Entity
import org.bukkit.entity.ItemDisplay

/** One model in the world. */
internal interface ModelHandle {
    val name: String

    /** Plays [animation] once, then [then]; false when the model has no such animation. */
    fun play(
        animation: String,
        then: (() -> Unit)?,
    ): Boolean

    fun loop(animation: String): Boolean

    fun move(location: Location)

    fun close()
}

/** The calls into BetterModel; a test gives its own, as the classes of BetterModel need its plugin to start. */
internal fun interface ModelApi {
    /** The model [name] at [location], or null when there is no such model. */
    fun create(
        location: Location,
        name: String,
    ): ModelHandle?
}

/** What a spawned model can do; the tracker of BetterModel behind three calls. */
internal class Rig(
    val once: (String, Runnable) -> Boolean,
    val loop: (String) -> Boolean,
    val close: () -> Unit,
)

/** A model rides an invisible display of its own, so BetterModel shows it to the players who see that entity. */
internal class BetterModelCalls(
    private val rig: (String, Entity) -> Rig? = ::trackerRig,
) : ModelApi {
    override fun create(
        location: Location,
        name: String,
    ): ModelHandle? {
        val anchor =
            location.world.spawn(location, ItemDisplay::class.java) {
                it.isPersistent = false
                it.teleportDuration = TELEPORT_TICKS
            }
        val built = rig(name, anchor)
        if (built == null) {
            anchor.remove()
            return null
        }
        return Handle(name, anchor, built)
    }

    private class Handle(
        override val name: String,
        private val anchor: Entity,
        private val rig: Rig,
    ) : ModelHandle {
        override fun play(
            animation: String,
            then: (() -> Unit)?,
        ): Boolean = rig.once(animation) { then?.invoke() }

        override fun loop(animation: String): Boolean = rig.loop(animation)

        override fun move(location: Location) {
            anchor.teleport(location)
        }

        override fun close() {
            rig.close()
            anchor.remove()
        }
    }

    private companion object {
        const val TELEPORT_TICKS = 2
    }
}

private fun trackerRig(
    name: String,
    anchor: Entity,
): Rig? {
    val renderer = BetterModel.modelOrNull(name) ?: return null
    val tracker = renderer.create(BukkitAdapter.adapt(anchor))
    return Rig(
        once = { animation, then -> tracker.animate(animation, AnimationModifier.DEFAULT_WITH_PLAY_ONCE, then) },
        loop = tracker::animate,
        close = tracker::close,
    )
}

// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.bettermodel

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.api.provider.VisualProvider
import org.bukkit.Location
import java.util.logging.Logger

/** The bridge to BetterModel: the crate of `visual.type: model` is a model that plays the animations of R-CAR-04. */
public class BetterModelBridge(
    private val service: MannaService,
    private val logger: Logger,
) {
    /** Registers the visual provider. */
    public fun enable() {
        service.registerVisualProvider(BetterModelVisuals(BetterModelCalls(), logger::warning))
    }
}

/**
 * The models of the live drops. `land` plays once and `idle` follows it; a model or an animation that does not exist is
 * warned once and, for a missing model, makes the core show its fallback block.
 */
internal class BetterModelVisuals(
    private val api: ModelApi,
    private val warn: (String) -> Unit,
) : VisualProvider {
    private val models = HashMap<DropId, ModelHandle>()
    private val warned = HashSet<String>()

    override fun spawn(
        dropId: DropId,
        location: Location,
        model: String,
    ): Boolean {
        remove(dropId)
        val handle = api.create(location, model)
        if (handle == null) {
            warnOnce("the model $model does not exist")
            return false
        }
        models[dropId] = handle
        return true
    }

    override fun move(
        dropId: DropId,
        location: Location,
    ) {
        models[dropId]?.move(location)
    }

    override fun animate(
        dropId: DropId,
        animation: String,
    ): Boolean {
        val handle = models[dropId] ?: return false
        val started =
            if (animation == LAND) {
                handle.play(LAND) { handle.loop(IDLE) }
            } else if (animation in LOOPS) {
                handle.loop(animation)
            } else {
                handle.play(animation, null)
            }
        if (!started) {
            warnOnce("the model ${handle.name} has no animation $animation")
            if (animation == LAND) handle.loop(IDLE)
        }
        return started
    }

    override fun remove(dropId: DropId) {
        models.remove(dropId)?.close()
    }

    private fun warnOnce(message: String) {
        if (warned.add(message)) warn(message)
    }

    private companion object {
        const val LAND = "land"
        const val IDLE = "idle"
        val LOOPS = setOf("fall", IDLE)
    }
}

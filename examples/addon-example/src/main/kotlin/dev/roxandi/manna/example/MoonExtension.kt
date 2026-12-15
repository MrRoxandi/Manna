// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.example

import dev.roxandi.manna.api.addon.MannaExtension
import dev.roxandi.manna.api.provider.CarrierType
import dev.roxandi.quill.actions.ActionRegistry
import dev.roxandi.quill.actions.MechanicDef
import dev.roxandi.quill.core.value.ValueRegistry
import dev.roxandi.quill.expr.ExprScope
import org.bukkit.Location
import org.bukkit.Particle
import org.bukkit.Server
import org.bukkit.World
import org.bukkit.entity.Player

/**
 * What this example adds: `moon_is_blue()` in conditions, `confetti{amount=…}` in actions and the `balloon` carrier.
 *
 * The moon is blue while a normal world is in its full-moon day (day 0 of the eight-day cycle). The confetti is a
 * burst of firework particles at every target of the action that is a player or a location.
 */
public class MoonExtension(
    private val server: Server,
) : MannaExtension {
    // The crate starts `from_height` blocks under the landing point and rises at an even pace.
    override val carriers: Map<String, CarrierType> =
        mapOf(BALLOON to CarrierType { progress, distance -> (progress - 1) * distance })

    override fun actions(registry: ActionRegistry) {
        registry.mechanic(MechanicDef(CONFETTI, mapOf(AMOUNT to ValueRegistry().integer)))
    }

    override fun expressions(scope: ExprScope) {
        scope.function(MOON_IS_BLUE, emptyList(), Boolean::class)
    }

    override fun value(
        name: String,
        args: List<Any>,
    ): Any? = if (name == MOON_IS_BLUE) fullMoon() else null

    override fun run(
        mechanic: String,
        args: Map<String, Any>,
        targets: List<Any>,
    ): Boolean {
        if (mechanic != CONFETTI) return false
        val count = (args[AMOUNT] as? Number)?.toInt() ?: DEFAULT_COUNT
        targets.forEach { confetti(it, count) }
        return true
    }

    private fun fullMoon(): Boolean =
        server.worlds.any { world ->
            world.environment == World.Environment.NORMAL && world.fullTime / TICKS_PER_DAY % PHASES == FULL_MOON_DAY
        }

    private fun confetti(
        target: Any,
        count: Int,
    ) {
        val at =
            when (target) {
                is Player -> target.location
                is Location -> target
                else -> return
            }
        at.world?.spawnParticle(Particle.FIREWORK, at, count, SPREAD, SPREAD, SPREAD, SPEED)
    }

    private companion object {
        const val MOON_IS_BLUE = "moon_is_blue"
        const val CONFETTI = "confetti"
        const val BALLOON = "balloon"
        const val AMOUNT = "amount"
        const val DEFAULT_COUNT = 20
        const val TICKS_PER_DAY = 24_000L
        const val PHASES = 8L
        const val FULL_MOON_DAY = 0L
        const val SPREAD = 0.5
        const val SPEED = 0.05
    }
}

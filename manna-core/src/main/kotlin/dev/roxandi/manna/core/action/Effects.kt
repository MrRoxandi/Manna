// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.action

import dev.roxandi.quill.core.value.QDuration
import io.papermc.paper.registry.RegistryAccess
import io.papermc.paper.registry.RegistryKey
import org.bukkit.Color
import org.bukkit.FireworkEffect
import org.bukkit.Location
import org.bukkit.NamespacedKey
import org.bukkit.Particle
import org.bukkit.entity.Firework
import org.bukkit.entity.Player
import org.bukkit.potion.PotionEffect

/** The mechanics of DSL section 13 that act on the world at a place (`@here` by default). */
internal class Effects(
    private val here: Location,
) {
    fun run(
        mechanic: String,
        args: Map<String, Any>,
        at: List<Location>,
    ) {
        at.forEach { location ->
            when (mechanic) {
                "sound" -> sound(location, args)
                "particles" -> particles(location, args)
                "firework" -> firework(location, args)
                "lightning" -> lightning(location, args)
                "explosion" -> explosion(location, args)
            }
        }
    }

    fun effect(
        players: List<Player>,
        args: Map<String, Any>,
    ) {
        val key = NamespacedKey.fromString((args["type"] as? String ?: return).lowercase()) ?: return
        val type =
            RegistryAccess.registryAccess().getRegistry(RegistryKey.MOB_EFFECT).get(key) ?: error("no effect $key")
        val ticks = ((args["duration"] as? QDuration)?.ticks ?: DEFAULT_EFFECT_TICKS).toInt()
        val amplifier = (args["amplifier"] as? Number)?.toInt() ?: 0
        players.forEach { it.addPotionEffect(PotionEffect(type, ticks, amplifier)) }
    }

    private fun sound(
        at: Location,
        args: Map<String, Any>,
    ) {
        val sound = args["s"] as? String ?: return
        val volume = (args["volume"] as? Number)?.toFloat() ?: 1f
        val pitch = (args["pitch"] as? Number)?.toFloat() ?: 1f
        at.world.playSound(at, sound, volume, pitch)
    }

    private fun particles(
        at: Location,
        args: Map<String, Any>,
    ) {
        val name = (args["p"] as? String ?: return).substringAfter("minecraft:").uppercase()
        val particle = Particle.valueOf(name)
        val count = (args["count"] as? Number)?.toInt() ?: DEFAULT_PARTICLES
        val spread = (args["spread"] as? Number)?.toDouble() ?: DEFAULT_SPREAD
        val speed = (args["speed"] as? Number)?.toDouble() ?: 0.0
        at.world.spawnParticle(particle, at, count, spread, spread, spread, speed)
    }

    private fun firework(
        at: Location,
        args: Map<String, Any>,
    ) {
        val color = color(args["color"] as? String)
        val shape =
            when ((args["shape"] as? String)?.lowercase()) {
                "large", "ball_large" -> FireworkEffect.Type.BALL_LARGE
                "star" -> FireworkEffect.Type.STAR
                "burst" -> FireworkEffect.Type.BURST
                "creeper" -> FireworkEffect.Type.CREEPER
                else -> FireworkEffect.Type.BALL
            }
        val power = (args["power"] as? Number)?.toInt() ?: 1
        at.world.spawn(at, Firework::class.java) { firework ->
            val meta = firework.fireworkMeta
            meta.addEffect(
                FireworkEffect
                    .builder()
                    .with(shape)
                    .withColor(color)
                    .build(),
            )
            meta.power = power.coerceIn(0, MAX_POWER)
            firework.fireworkMeta = meta
        }
    }

    private fun lightning(
        at: Location,
        args: Map<String, Any>,
    ) {
        if (args["damage"] == true) at.world.strikeLightning(at) else at.world.strikeLightningEffect(at)
    }

    // Without `damage` the blast is only seen and heard: nothing is hurt or broken.
    private fun explosion(
        at: Location,
        args: Map<String, Any>,
    ) {
        val power = (args["power"] as? Number)?.toFloat() ?: DEFAULT_POWER
        if (args["damage"] == true) {
            at.world.createExplosion(at, power, args["fire"] == true, args["break"] == true)
        } else {
            at.world.spawnParticle(Particle.EXPLOSION_EMITTER, at, 1)
            at.world.playSound(at, "entity.generic.explode", power, 1f)
        }
    }

    private fun color(text: String?): Color {
        val hex = text?.removePrefix("#")?.takeIf { it.length == HEX_LENGTH }?.toIntOrNull(HEX) ?: return Color.WHITE
        return Color.fromRGB(hex)
    }

    companion object {
        val MECHANICS = setOf("sound", "particles", "firework", "lightning", "explosion")
        private const val DEFAULT_EFFECT_TICKS = 200L
        private const val DEFAULT_PARTICLES = 10
        private const val DEFAULT_SPREAD = 0.5
        private const val DEFAULT_POWER = 2f
        private const val MAX_POWER = 127
        private const val HEX_LENGTH = 6
        private const val HEX = 16
    }
}

// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.mythicmobs

import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.api.provider.MobProvider
import io.lumine.mythic.api.exceptions.InvalidMobTypeException
import io.lumine.mythic.bukkit.BukkitAPIHelper
import io.lumine.mythic.bukkit.MythicBukkit
import org.bukkit.Location
import org.bukkit.entity.Entity

/** The bridge to MythicMobs: `spawn_mob{mythic=<id>}` spawns that mob as a guard of the drop (R-BRG-05). */
public class MythicMobsBridge(
    private val service: MannaService,
) {
    /** Registers the mob provider. */
    public fun enable() {
        service.mobProviders.register("mythicmobs", MythicMobs())
    }
}

/** The mobs of MythicMobs; an id it does not know spawns nothing. */
internal class MythicMobs(
    private val api: () -> BukkitAPIHelper = { MythicBukkit.inst().apiHelper },
) : MobProvider {
    override fun spawn(
        mobId: String,
        location: Location,
    ): Entity? =
        try {
            api().spawnMythicMob(mobId, location)
        } catch (_: InvalidMobTypeException) {
            null
        }
}

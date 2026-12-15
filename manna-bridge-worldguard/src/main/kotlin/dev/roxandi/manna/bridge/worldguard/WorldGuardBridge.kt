// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.worldguard

import com.sk89q.worldedit.bukkit.BukkitAdapter
import com.sk89q.worldedit.math.BlockVector3
import com.sk89q.worldguard.WorldGuard
import com.sk89q.worldguard.protection.flags.Flag
import com.sk89q.worldguard.protection.flags.FlagContext
import com.sk89q.worldguard.protection.flags.StateFlag
import com.sk89q.worldguard.protection.flags.registry.FlagConflictException
import com.sk89q.worldguard.protection.regions.ProtectedCuboidRegion
import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.api.provider.ProtectionProvider
import dev.roxandi.manna.api.provider.RegionService
import org.bukkit.Location

/** The flags of Manna in WorldGuard (R-BRG-02). They must be registered while WorldGuard has not enabled yet. */
public object MannaFlags {
    /** `manna-spawn`: whether a drop may come down in the region; allowed unless set to deny. */
    public val SPAWN: StateFlag = StateFlag("manna-spawn", true)

    /** `manna-open`: whether players may open a drop in the region; allowed unless set to deny. */
    public val OPEN: StateFlag = StateFlag("manna-open", true)

    /** Registers both flags; a conflict with another plugin's flag of the same name is returned as its message. */
    public fun register(): String? =
        try {
            val registry = WorldGuard.getInstance().flagRegistry
            registry.register(SPAWN)
            registry.register(OPEN)
            null
        } catch (e: FlagConflictException) {
            e.message ?: "a flag of Manna is taken"
        }
}

/**
 * The bridge to WorldGuard (R-BRG-02, R-BRG-04): `manna-spawn` and `manna-open` judge the point, `region_flag(flag)`
 * and `in_region(id)` read the regions of the point, and `wg_region` keeps a temporary region around a drop.
 */
public class WorldGuardBridge(
    private val service: MannaService,
) {
    /** Registers the provider and the region service. */
    public fun enable() {
        service.registerProtectionProvider(WorldGuardProtection())
        service.registerRegionService(WorldGuardRegions())
    }
}

/** The conversion to the types of WorldEdit; a test gives its own, as WorldEdit needs its plugin to start. */
internal class Adapt(
    val location: (Location) -> com.sk89q.worldedit.util.Location = { BukkitAdapter.adapt(it) },
    val world: (org.bukkit.World) -> com.sk89q.worldedit.world.World = { BukkitAdapter.adapt(it) },
)

internal class WorldGuardProtection(
    private val adapt: Adapt = Adapt(),
) : ProtectionProvider {
    override fun canSpawn(location: Location): Boolean = state(location, MannaFlags.SPAWN) != StateFlag.State.DENY

    override fun canOpen(location: Location): Boolean = state(location, MannaFlags.OPEN) != StateFlag.State.DENY

    override fun regionFlag(
        location: Location,
        flag: String,
    ): Boolean? {
        val found = WorldGuard.getInstance().flagRegistry.get(flag) as? StateFlag ?: return null
        return state(location, found) != StateFlag.State.DENY
    }

    override fun inRegion(
        location: Location,
        id: String,
    ): Boolean =
        query()
            .getApplicableRegions(adapt.location(location))
            .regions
            .any { it.id.equals(id, ignoreCase = true) }

    private fun state(
        location: Location,
        flag: StateFlag,
    ): StateFlag.State? = query().queryState(adapt.location(location), null, flag)

    private fun query() =
        WorldGuard
            .getInstance()
            .platform.regionContainer
            .createQuery()
}

/** The temporary regions `manna_<drop id>` of the `wg_region` action. */
internal class WorldGuardRegions(
    private val adapt: Adapt = Adapt(),
) : RegionService {
    private fun name(drop: DropId) = PREFIX + drop.value.lowercase()

    override fun create(
        dropId: DropId,
        location: Location,
        radius: Int,
    ): Boolean = create(dropId, location, radius, radius, emptyMap())

    override fun create(
        dropId: DropId,
        location: Location,
        radius: Int,
        height: Int,
        flags: Map<String, String>,
    ): Boolean {
        val manager =
            location.world?.let {
                WorldGuard
                    .getInstance()
                    .platform.regionContainer
                    .get(adapt.world(it))
            }
        if (manager == null) return false
        val centre = BlockVector3.at(location.blockX, location.blockY, location.blockZ)
        val region =
            ProtectedCuboidRegion(
                name(dropId),
                centre.subtract(radius, height, radius),
                centre.add(radius, height, radius),
            )
        region.priority = PRIORITY
        flags.forEach { (flag, value) -> apply(region, flag, value) }
        manager.addRegion(region)
        return true
    }

    // A flag that does not exist or a value that does not parse is skipped, so one typo does not lose the region.
    @Suppress("UNCHECKED_CAST") // the registry hands out untyped flags
    private fun apply(
        region: ProtectedCuboidRegion,
        name: String,
        value: String,
    ) {
        val flag = WorldGuard.getInstance().flagRegistry.get(name) as? Flag<Any> ?: return
        val context = FlagContext.create().setInput(value).build()
        val parsed = runCatching { flag.parseInput(context) }.getOrNull() ?: return
        region.setFlag(flag, parsed)
    }

    override fun remove(dropId: DropId) {
        val id = name(dropId)
        managers().forEach { it.removeRegion(id) }
    }

    override fun retain(active: Set<DropId>) {
        val alive = active.map(::name).toSet()
        managers().forEach { manager ->
            manager.regions.keys
                .filter { it.startsWith(PREFIX) && it !in alive }
                .forEach(manager::removeRegion)
        }
    }

    private fun managers() =
        WorldGuard
            .getInstance()
            .platform.regionContainer.loaded

    private companion object {
        const val PREFIX = "manna_"
        const val PRIORITY = 100
    }
}

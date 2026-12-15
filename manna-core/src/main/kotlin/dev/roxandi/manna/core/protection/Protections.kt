// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.protection

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.provider.ProtectionProvider
import dev.roxandi.manna.api.provider.RegionService
import dev.roxandi.manna.claims.ClaimProtection
import org.bukkit.Location
import java.util.concurrent.CopyOnWriteArrayList

/**
 * The protection plugins that bridges registered (R-BRG-02, R-BRG-04): every provider must allow a spawn or an opening,
 * the flags and regions of the first one that knows them are used. With no bridge everything is allowed.
 */
internal class Protections {
    private val providers = CopyOnWriteArrayList<ProtectionProvider>()

    @Volatile
    private var regions: RegionService? = null

    fun register(provider: ProtectionProvider) {
        providers += provider
    }

    fun register(service: RegionService) {
        regions = service
    }

    fun canSpawn(
        location: Location,
        avoidClaims: Boolean = true,
    ): Boolean = providers.all { (!avoidClaims && it is ClaimProtection) || it.canSpawn(location) }

    fun claimed(location: Location): Boolean = providers.any { it is ClaimProtection && !it.canSpawn(location) }

    fun canOpen(location: Location): Boolean = providers.all { it.canOpen(location) }

    /** The flag [flag] of the regions at [location]; null when no bridge knows it. */
    fun regionFlag(
        location: Location,
        flag: String,
    ): Boolean? = providers.firstNotNullOfOrNull { it.regionFlag(location, flag) }

    fun inRegion(
        location: Location,
        id: String,
    ): Boolean = providers.any { it.inRegion(location, id) }

    /** Creates the temporary region of a drop; false when there is no bridge or it refused (R-BRG-02). */
    fun createRegion(
        drop: DropId,
        location: Location,
        radius: Int,
        height: Int,
        flags: Map<String, String>,
    ): Boolean = regions?.create(drop, location, radius, height, flags) ?: false

    /** Removes the region of [drop]; removing twice is not an error (R-DESP-05). */
    fun removeRegion(drop: DropId) {
        regions?.remove(drop)
    }

    /** Removes the regions of drops that are no longer alive, as after a restart (R-DESP-05). */
    fun retain(active: Set<DropId>) {
        regions?.retain(active)
    }
}

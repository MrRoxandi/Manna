// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.lands

import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.claims.ClaimProtection
import me.angeschossen.lands.api.LandsIntegration
import org.bukkit.plugin.Plugin

/** Lands area checks for R-BRG-04. */
public class LandsBridge internal constructor(
    private val service: MannaService,
    private val lands: LandsIntegration,
) {
    public constructor(plugin: Plugin, service: MannaService) : this(service, LandsIntegration.of(plugin))

    /** Registers the claim provider. */
    public fun enable() {
        service.registerProtectionProvider(ClaimProtection { lands.getArea(it) != null })
    }
}

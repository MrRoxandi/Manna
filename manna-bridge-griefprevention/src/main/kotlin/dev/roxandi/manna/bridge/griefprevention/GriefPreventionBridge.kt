// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.griefprevention

import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.claims.ClaimProtection
import me.ryanhamshire.GriefPrevention.DataStore
import me.ryanhamshire.GriefPrevention.GriefPrevention

/** GriefPrevention claim checks for R-BRG-04. */
public class GriefPreventionBridge internal constructor(
    private val service: MannaService,
    private val store: DataStore,
) {
    public constructor(service: MannaService) : this(service, GriefPrevention.instance.dataStore)

    /** Registers the claim provider. */
    public fun enable() {
        service.registerProtectionProvider(ClaimProtection { store.getClaimAt(it, false, null) != null })
    }
}

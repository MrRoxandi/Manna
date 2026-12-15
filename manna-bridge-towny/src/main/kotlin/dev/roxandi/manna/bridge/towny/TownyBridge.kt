// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.towny

import com.palmergames.bukkit.towny.TownyAPI
import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.claims.ClaimProtection

/** Towny wilderness checks for R-BRG-04. */
public class TownyBridge internal constructor(
    private val service: MannaService,
    private val towny: TownyAPI,
) {
    public constructor(service: MannaService) : this(service, TownyAPI.getInstance())

    /** Registers the claim provider. */
    public fun enable() {
        service.registerProtectionProvider(ClaimProtection { !towny.isWilderness(it) })
    }
}

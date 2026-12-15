// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.huskclaims

import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.claims.ClaimProtection
import net.william278.huskclaims.api.BukkitHuskClaimsAPI

/** HuskClaims position checks for R-BRG-04. */
public class HuskClaimsBridge internal constructor(
    private val service: MannaService,
    private val api: BukkitHuskClaimsAPI,
) {
    public constructor(service: MannaService) : this(service, BukkitHuskClaimsAPI.getInstance())

    /** Registers the claim provider. */
    public fun enable() {
        service.registerProtectionProvider(ClaimProtection { api.getClaimAt(api.getPosition(it)).isPresent })
    }
}

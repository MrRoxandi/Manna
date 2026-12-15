// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.claims

import dev.roxandi.manna.api.provider.ProtectionProvider
import org.bukkit.Location

/** R-BRG-04 applies to candidate selection, independently of region flags and opening permissions. */
public class ClaimProtection(
    private val claimed: (Location) -> Boolean,
) : ProtectionProvider {
    override fun canSpawn(location: Location): Boolean = !claimed(location)

    override fun canOpen(location: Location): Boolean = true
}

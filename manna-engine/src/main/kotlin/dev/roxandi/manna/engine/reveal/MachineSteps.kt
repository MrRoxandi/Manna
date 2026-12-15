// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.reveal

import dev.roxandi.manna.engine.machine.RevealStep

/**
 * The steps of the machine for this plan: each item at its fixed moment after revealing starts, in its slot
 * (R-REV-01). A plan that draws its delays (R-REV-07) has no fixed moment; it is planned with fixed delays instead.
 */
public fun RevealPlan.machineSteps(): List<RevealStep> =
    items.zip(fixedMoments(0L)) { item, at ->
        RevealStep(
            at = at,
            slot = item.slot,
            itemIndex = item.lootIndex,
            itemName = item.name,
            amount = item.amount,
            rarity = item.rarity,
        )
    }

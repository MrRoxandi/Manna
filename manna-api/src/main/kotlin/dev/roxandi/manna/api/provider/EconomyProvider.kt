// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api.provider

import org.bukkit.entity.Player

/** Money behind reward actions, provided by an economy plugin through a bridge (ARCHITECTURE 10). */
public interface EconomyProvider {
    /** The balance of [player] in the currency of the providing plugin. */
    public fun balance(player: Player): Double

    /**
     * Takes [amount] from [player].
     *
     * @return true when the player could pay; false leaves the balance untouched.
     */
    public fun withdraw(
        player: Player,
        amount: Double,
    ): Boolean

    /** Credits a reward once. Withdrawal-only providers decline rewards. */
    public fun deposit(
        player: Player,
        amount: Double,
    ): Boolean = false
}

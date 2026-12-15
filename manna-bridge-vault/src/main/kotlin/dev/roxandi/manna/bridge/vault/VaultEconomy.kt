// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.vault

import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.api.provider.EconomyProvider
import net.milkbowl.vault.economy.Economy
import org.bukkit.Bukkit
import org.bukkit.entity.Player

/** Resolve the current bank per transaction so late registrations and unloads take effect. */
public class VaultBridge(
    private val service: MannaService,
) {
    public fun enable() {
        service.registerEconomyProvider(VaultEconomy { Bukkit.getServicesManager().load(Economy::class.java) })
    }
}

/** The transaction response, not an earlier balance check, determines whether payment succeeded. */
internal class VaultEconomy(
    private val economy: () -> Economy?,
) : EconomyProvider {
    override fun balance(player: Player): Double = economy()?.getBalance(player) ?: 0.0

    override fun withdraw(
        player: Player,
        amount: Double,
    ): Boolean =
        amount.isFinite() && amount > 0 && economy()?.withdrawPlayer(player, amount)?.transactionSuccess() == true

    override fun deposit(
        player: Player,
        amount: Double,
    ): Boolean =
        amount.isFinite() && amount > 0 && economy()?.depositPlayer(player, amount)?.transactionSuccess() == true
}

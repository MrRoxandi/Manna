package dev.roxandi.manna.bridge.vault

import dev.roxandi.manna.api.provider.EconomyProvider
import net.milkbowl.vault.economy.Economy
import org.bukkit.entity.Player

/** The transaction response, not an earlier balance check, determines whether payment succeeded. */
internal class VaultEconomy(
    private val economy: Economy,
) : EconomyProvider {
    override fun balance(player: Player): Double = economy.getBalance(player)

    override fun withdraw(
        player: Player,
        amount: Double,
    ): Boolean = amount.isFinite() && amount > 0 && economy.withdrawPlayer(player, amount).transactionSuccess()

    fun deposit(
        player: Player,
        amount: Double,
    ): Boolean = amount.isFinite() && amount > 0 && economy.depositPlayer(player, amount).transactionSuccess()
}

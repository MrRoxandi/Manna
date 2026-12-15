// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.vault

import io.kotest.matchers.shouldBe
import io.mockk.Called
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import net.milkbowl.vault.economy.Economy
import net.milkbowl.vault.economy.EconomyResponse
import org.bukkit.entity.Player
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Tag("R-FLR-03")
class VaultBridgeTest {
    private val player = mockk<Player>()
    private val economy = mockk<Economy>()
    private val provider = VaultEconomy { economy }

    @Test
    fun `enable registers a single economy without requiring a bank at startup`() {
        val service = mockk<dev.roxandi.manna.api.MannaService>(relaxed = true)
        VaultBridge(service).enable()
        verify(exactly = 1) { service.registerEconomyProvider(any()) }
    }

    @Test
    fun `missing bank declines both transactions`() {
        val bank = VaultEconomy { null }
        bank.balance(player) shouldBe 0.0
        bank.withdraw(player, 1.0) shouldBe false
        bank.deposit(player, 1.0) shouldBe false
    }

    @Test
    fun `the transaction result decides whether the flare was paid for`() {
        every { economy.getBalance(player) } returns 10.0
        every { economy.withdrawPlayer(player, 5.0) } returns
            EconomyResponse(0.0, 0.0, EconomyResponse.ResponseType.FAILURE, "Insufficient funds") andThen
            EconomyResponse(5.0, 5.0, EconomyResponse.ResponseType.SUCCESS, null)

        provider.balance(player) shouldBe 10.0
        provider.withdraw(player, 5.0) shouldBe false
        provider.withdraw(player, 5.0) shouldBe true
    }

    @Test
    fun `invalid payments never reach the economy`() {
        listOf(-1.0, 0.0, Double.NaN, Double.POSITIVE_INFINITY).forEach {
            provider.withdraw(player, it) shouldBe false
            provider.deposit(player, it) shouldBe false
        }
        verify { economy wasNot Called }
    }

    @Test
    fun `a reward is deposited once`() {
        every { economy.depositPlayer(player, 4.5) } returns
            EconomyResponse(4.5, 6.0, EconomyResponse.ResponseType.SUCCESS, null)
        provider.deposit(player, 4.5) shouldBe true
        verify(exactly = 1) { economy.depositPlayer(player, 4.5) }
    }
}

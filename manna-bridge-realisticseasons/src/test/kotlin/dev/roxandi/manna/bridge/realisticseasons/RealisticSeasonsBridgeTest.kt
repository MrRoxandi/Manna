// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.realisticseasons

import dev.roxandi.manna.api.MannaService
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.bukkit.Location
import org.bukkit.World
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

/** The shape of `SeasonsAPI` that the bridge relies on. */
class FakeSeasonsApi {
    enum class Season { WINTER }

    var season: Season? = Season.WINTER

    fun getSeason(world: World): Season? = season.takeIf { world.name == "world" }

    fun getAirTemperature(location: Location): Int = location.blockY - 70

    companion object {
        private val INSTANCE = FakeSeasonsApi()

        @JvmStatic
        fun getInstance(): FakeSeasonsApi = INSTANCE
    }
}

class RealisticSeasonsBridgeTest {
    private val world = mockk<World> { every { name } returns "world" }

    @Test
    fun `the season is lower case and the air temperature that of the point`() {
        val seasons = RealisticSeasons(FakeSeasonsApi::class.java)
        val at = Location(world, 0.0, 64.0, 0.0)

        seasons.season(at) shouldBe "winter"
        seasons.temperature(at) shouldBe -6.0
        FakeSeasonsApi.getInstance().season = null
        seasons.season(at) shouldBe ""
    }

    @Test
    @Tag("R-BRG-01")
    fun `enable fails without the API of the plugin, so the bridge is reported and left out`() {
        shouldThrow<ClassNotFoundException> { RealisticSeasonsBridge(mockk<MannaService>()).enable() }
    }
}

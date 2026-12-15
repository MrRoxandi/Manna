// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

class ApiValueTest {
    @Test
    @Tag("R-DROP-01")
    fun `phases follow the fixed lifecycle order`() {
        Phase.entries.map { it.key } shouldBe
            listOf("scheduled", "announced", "falling", "landed", "opening", "revealing", "open", "ended")
    }

    @Test
    @Tag("R-LOOT-07")
    fun `rarities cover the documented tiers in ascending order`() {
        Rarity.entries.map { it.key } shouldBe listOf("common", "uncommon", "rare", "epic", "legendary")
        (Rarity.COMMON < Rarity.LEGENDARY) shouldBe true
    }

    @Test
    @Tag("R-DROP-10")
    fun `end reasons cover the documented reasons and parameterised despawn rules`() {
        listOf(
            EndReason.LOOTED,
            EndReason.EXPIRED,
            EndReason.CONDITIONS_LOST,
            EndReason.CANCELLED,
            EndReason.SERVER_STOP,
            EndReason.ERROR,
        ).map { it.key } shouldBe
            listOf("looted", "expired", "conditions_lost", "cancelled", "server_stop", "error")

        EndReason.despawn("idle").key shouldBe "despawn:idle"
        EndReason.despawn("idle") shouldBe EndReason.despawn("idle")
        (EndReason.despawn("idle") == EndReason.despawn("empty_for")) shouldBe false
    }

    @Test
    fun `drop ids compare by value and reject blank input`() {
        DropId("a1") shouldBe DropId("a1")
        DropId("a1").toString() shouldBe "a1"
        DropTypeId("templates/sky_crate") shouldBe DropTypeId("templates/sky_crate")
        DropTypeId("drops/common").toString() shouldBe "drops/common"

        shouldThrow<IllegalArgumentException> { DropId(" ") }
        shouldThrow<IllegalArgumentException> { DropTypeId("") }
    }
}
